package id.mrobis.siobi.miror.ui

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.mrobis.siobi.miror.file.FileTransferCancelledException
import id.mrobis.siobi.miror.file.FileTransferClient
import id.mrobis.siobi.miror.file.FileTransferException
import id.mrobis.siobi.miror.file.RemoteEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class TransferUiState(
    val label: String,
    val isUpload: Boolean,
    val doneBytes: Long = 0L,
    val totalBytes: Long = -1L
) {
    val fraction: Float?
        get() = if (totalBytes > 0) {
            (doneBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class PendingUpload(
    val uri: Uri,
    val name: String,
    val size: Long
)

data class FileBrowserUiState(
    val connecting: Boolean = true,
    val connected: Boolean = false,
    val fatalError: String? = null,
    val path: String = "",
    val entries: List<RemoteEntry> = emptyList(),
    val loading: Boolean = false,
    val message: String? = null,
    val transfer: TransferUiState? = null,
    val pendingOverwrite: PendingUpload? = null
) {
    val isAtRoot: Boolean get() = path.isEmpty()
    val busy: Boolean get() = transfer != null
}

/**
 * Keadaan penjelajah berkas server (port 5911, terpisah dari sesi RFB).
 * Memakai alamat host sesi aktif + kata sandi tersimpan yang sama.
 * Transfer tetap berjalan bila pengguna kembali ke layar mirror;
 * membuka Berkas lagi menampilkan kemajuannya.
 */
class FileBrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(FileBrowserUiState())
    val state: StateFlow<FileBrowserUiState> = _state.asStateFlow()

    private var client: FileTransferClient? = null
    private var targetAddress: String? = null
    private var targetPassword: String? = null
    private var connectJob: Job? = null
    private var transferJob: Job? = null

    /** Sambungkan bila belum tersambung ke host yang sama. */
    fun start(address: String, password: String?) {
        if (targetAddress == address && targetPassword == password &&
            (client?.isConnected == true || connectJob?.isActive == true)
        ) {
            return
        }
        connectInternal(address, password)
    }

    fun retry() {
        val address = targetAddress ?: return
        connectInternal(address, targetPassword)
    }

    private fun connectInternal(address: String, password: String?) {
        connectJob?.cancel()
        transferJob?.cancel()
        client?.close()
        targetAddress = address
        targetPassword = password
        val newClient = FileTransferClient(host = address, password = password)
        client = newClient
        _state.value = FileBrowserUiState(connecting = true)
        connectJob = viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    newClient.connect()
                    listSorted(newClient, "")
                }
                _state.update {
                    it.copy(
                        connecting = false, connected = true, fatalError = null,
                        path = "", entries = entries, loading = false
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connecting = false, connected = false,
                        fatalError = friendlyMessage(e), loading = false
                    )
                }
            }
        }
    }

    fun refresh() = loadPath(_state.value.path)

    fun navigate(entry: RemoteEntry) {
        if (!entry.isDir) return
        loadPath(joinPath(_state.value.path, entry.name))
    }

    /** Lompat ke jalur breadcrumb ("" = folder utama). */
    fun navigateToPath(path: String) {
        if (path == _state.value.path) return
        loadPath(path)
    }

    fun up() {
        val path = _state.value.path
        if (path.isEmpty()) return
        loadPath(path.substringBeforeLast('/', ""))
    }

    private fun loadPath(path: String) {
        val currentClient = client ?: return
        if (_state.value.busy) {
            showMessage("Tunggu transfer selesai dulu, atau batalkan transfernya.")
            return
        }
        _state.update { it.copy(loading = true, message = null) }
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) { listSorted(currentClient, path) }
                _state.update {
                    it.copy(loading = false, connected = true, path = path, entries = entries)
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        connected = currentClient.isConnected,
                        message = friendlyMessage(e)
                    )
                }
            }
        }
    }

    private fun listSorted(client: FileTransferClient, path: String): List<RemoteEntry> {
        val entries = client.list(path)
        val effective = if (path.isEmpty() && entries.isEmpty() && client.roots.isNotEmpty()) {
            client.roots.map { RemoteEntry(it.name, 0L, isDir = true, modified = 0L) }
        } else {
            entries
        }
        return effective.sortedWith(
            compareByDescending<RemoteEntry> { it.isDir }
                .thenBy { it.name.lowercase() }
        )
    }

    fun download(entry: RemoteEntry) {
        val currentClient = client ?: return
        if (entry.isDir || _state.value.busy) return
        val remotePath = joinPath(_state.value.path, entry.name)
        val safeName = sanitizeFileName(entry.name)
        _state.update {
            it.copy(
                message = null,
                transfer = TransferUiState(
                    label = "Mengunduh $safeName", isUpload = false,
                    totalBytes = entry.size
                )
            )
        }
        transferJob = viewModelScope.launch {
            var destination: DownloadDestination? = null
            try {
                val savedLabel = withContext(Dispatchers.IO) {
                    val dest = createDownloadDestination(safeName)
                    destination = dest
                    val progress = progressReporter()
                    dest.openStream().use { sink ->
                        currentClient.download(remotePath, sink, progress)
                    }
                    dest.finish()
                    dest.label
                }
                _state.update {
                    it.copy(transfer = null, message = "Tersimpan di $savedLabel")
                }
            } catch (e: FileTransferCancelledException) {
                withContext(Dispatchers.IO) { destination?.discard() }
                _state.update { it.copy(transfer = null, message = "Unduhan dibatalkan.") }
            } catch (e: Exception) {
                withContext(Dispatchers.IO) { destination?.discard() }
                _state.update {
                    it.copy(
                        transfer = null,
                        connected = currentClient.isConnected,
                        message = friendlyMessage(e)
                    )
                }
            }
        }
    }

    /** Titik masuk unggah dari pemilih berkas; konflik nama minta konfirmasi dulu. */
    fun upload(uri: Uri, name: String, size: Long) {
        if (_state.value.busy) return
        val safeName = sanitizeFileName(name)
        val pending = PendingUpload(uri, safeName, size)
        val conflict = _state.value.entries.any { it.name == safeName && !it.isDir }
        if (conflict) {
            _state.update { it.copy(pendingOverwrite = pending) }
            return
        }
        startUpload(pending, overwrite = false)
    }

    fun confirmOverwrite() {
        val pending = _state.value.pendingOverwrite ?: return
        _state.update { it.copy(pendingOverwrite = null) }
        startUpload(pending, overwrite = true)
    }

    fun dismissOverwrite() {
        _state.update { it.copy(pendingOverwrite = null) }
    }

    private fun startUpload(pending: PendingUpload, overwrite: Boolean) {
        val currentClient = client ?: return
        if (_state.value.busy || _state.value.isAtRoot) return
        val remotePath = joinPath(_state.value.path, pending.name)
        _state.update {
            it.copy(
                message = null,
                transfer = TransferUiState(
                    label = "Mengunggah ${pending.name}", isUpload = true,
                    totalBytes = pending.size
                )
            )
        }
        transferJob = viewModelScope.launch {
            var spool: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    var size = pending.size
                    val source = if (size >= 0) {
                        app.contentResolver.openInputStream(pending.uri)
                            ?: throw FileTransferException("Berkas sumber tidak bisa dibuka.")
                    } else {
                        // Ukuran tidak diketahui dari penyedia: tampung dulu ke cache
                        // agar ukuran pasti sebelum upload-start.
                        val temp = File.createTempFile("unggah-", ".tmp", app.cacheDir)
                        spool = temp
                        val input = app.contentResolver.openInputStream(pending.uri)
                            ?: throw FileTransferException("Berkas sumber tidak bisa dibuka.")
                        input.use { stream ->
                            FileOutputStream(temp).use { stream.copyTo(it) }
                        }
                        size = temp.length()
                        temp.inputStream()
                    }
                    source.use { stream ->
                        currentClient.upload(
                            remotePath, size, overwrite, stream, progressReporter()
                        )
                    }
                }
                _state.update {
                    it.copy(transfer = null, message = "${pending.name} terunggah.")
                }
                refresh()
            } catch (e: FileTransferCancelledException) {
                _state.update { it.copy(transfer = null, message = "Unggahan dibatalkan.") }
                refresh()
            } catch (e: Exception) {
                val message = friendlyMessage(e)
                // Konflik yang baru ketahuan dari server: tawarkan timpa.
                if (!overwrite && message.contains("sudah ada", ignoreCase = true)) {
                    _state.update {
                        it.copy(transfer = null, pendingOverwrite = pending)
                    }
                } else {
                    _state.update {
                        it.copy(
                            transfer = null,
                            connected = currentClient.isConnected,
                            message = message
                        )
                    }
                }
            } finally {
                spool?.delete()
            }
        }
    }

    fun mkdir(name: String) {
        val currentClient = client ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty() || _state.value.isAtRoot || _state.value.busy) return
        if (trimmed.contains('/') || trimmed.contains('\\')) {
            showMessage("Nama folder tidak boleh mengandung garis miring.")
            return
        }
        val path = joinPath(_state.value.path, trimmed)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { currentClient.mkdir(path) }
                showMessage("Folder $trimmed dibuat.")
                refresh()
            } catch (e: Exception) {
                showMessage(friendlyMessage(e))
            }
        }
    }

    fun delete(entry: RemoteEntry) {
        val currentClient = client ?: return
        if (_state.value.isAtRoot || _state.value.busy) return
        val path = joinPath(_state.value.path, entry.name)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { currentClient.delete(path) }
                showMessage("${entry.name} dihapus.")
                refresh()
            } catch (e: Exception) {
                showMessage(friendlyMessage(e))
            }
        }
    }

    fun cancelTransfer() {
        client?.cancelActiveTransfer()
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun showMessage(message: String) {
        _state.update { it.copy(message = message) }
    }

    /** Batasi pembaruan kemajuan UI paling sering tiap 100 ms. */
    private fun progressReporter(): (Long, Long) -> Unit {
        var lastUpdateMs = 0L
        return { done, total ->
            val now = System.currentTimeMillis()
            if (done >= total && total > 0 || now - lastUpdateMs >= 100) {
                lastUpdateMs = now
                _state.update { current ->
                    val transfer = current.transfer ?: return@update current
                    current.copy(
                        transfer = transfer.copy(doneBytes = done, totalBytes = total)
                    )
                }
            }
        }
    }

    private fun friendlyMessage(e: Exception): String {
        return when (e) {
            is FileTransferException -> e.message ?: "Transfer berkas gagal."
            else -> "Akses file gagal: ${e.message ?: "kesalahan tidak dikenal"}"
        }
    }

    override fun onCleared() {
        client?.cancelActiveTransfer()
        client?.close()
        super.onCleared()
    }

    // --- Tujuan unduhan: Downloads/SiobiMiror ---

    private inner class DownloadDestination(
        val label: String,
        private val uri: Uri?,
        private val file: File?
    ) {
        fun openStream(): OutputStream {
            if (file != null) return FileOutputStream(file)
            return getApplication<Application>().contentResolver.openOutputStream(uri!!)
                ?: throw FileTransferException("Tujuan unduhan tidak bisa dibuka.")
        }

        fun finish() {
            val targetUri = uri ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                runCatching {
                    getApplication<Application>().contentResolver
                        .update(targetUri, values, null, null)
                }
            }
        }

        fun discard() {
            val targetUri = uri
            if (targetUri != null) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .delete(targetUri, null, null)
                }
            }
            file?.delete()
        }
    }

    private fun createDownloadDestination(fileName: String): DownloadDestination {
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeTypeOf(fileName))
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/SiobiMiror")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = runCatching {
                app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (uri != null) {
                return DownloadDestination("Downloads/SiobiMiror/$fileName", uri, null)
            }
            // MediaStore gagal: jatuh ke penyimpanan aplikasi di bawah.
        }
        val dir = File(
            app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: app.filesDir,
            "SiobiMiror"
        )
        dir.mkdirs()
        var file = File(dir, fileName)
        if (file.exists()) {
            val base = fileName.substringBeforeLast('.', fileName)
            val ext = fileName.substringAfterLast('.', "")
            var counter = 1
            while (file.exists()) {
                file = File(dir, if (ext.isEmpty()) "$base ($counter)" else "$base ($counter).$ext")
                counter++
            }
        }
        return DownloadDestination("Downloads/SiobiMiror/${file.name}", null, file)
    }

    private fun mimeTypeOf(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    companion object {
        fun joinPath(parent: String, name: String): String =
            if (parent.isEmpty()) name else "$parent/$name"

        fun sanitizeFileName(name: String): String {
            val cleaned = name.replace('/', '_').replace('\\', '_').trim()
            return cleaned.ifEmpty { "berkas" }
        }
    }
}
