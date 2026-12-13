package id.mrobis.siobi.miror.ui.screens

import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.mrobis.siobi.miror.file.RemoteEntry
import id.mrobis.siobi.miror.ui.FileBrowserViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Penjelajah berkas server: jelajah folder, unduh ke Downloads/SiobiMiror,
 * unggah dari perangkat, buat folder, hapus. Label Bahasa Indonesia.
 */
@Composable
fun FileBrowserScreen(
    hostName: String,
    address: String,
    password: String?,
    onClose: () -> Unit,
    viewModel: FileBrowserViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(address, password) {
        viewModel.start(address, password)
    }

    BackHandler {
        if (!state.isAtRoot && !state.busy) viewModel.up() else onClose()
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "berkas"
            var size = -1L
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) {
                            cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }
                                ?.let { name = it }
                        }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            size = cursor.getLong(sizeIndex)
                        }
                    }
                }
            }
            viewModel.upload(uri, name, size)
        }
    }

    var showMkdirDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<RemoteEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Bilah atas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali ke layar mirror"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Berkas — $hostName",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.isAtRoot) "Folder utama" else state.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { viewModel.refresh() },
                enabled = state.connected && !state.loading && !state.busy
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang daftar berkas"
                )
            }
        }
        HorizontalDivider()
        BreadcrumbRow(
            path = state.path,
            enabled = state.connected && !state.busy && !state.loading,
            onNavigate = { viewModel.navigateToPath(it) }
        )

        when {
            state.connecting -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Menyambung akses file...")
                    }
                }
            }

            state.fatalError != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.fatalError!!,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.retry() }) { Text("Coba lagi") }
                            OutlinedButton(onClick = onClose) { Text("Kembali") }
                        }
                    }
                }
            }

            else -> {
                // Baris aksi
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.up() },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Ke atas")
                    }
                    Button(
                        onClick = { uploadLauncher.launch(arrayOf("*/*")) },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Unggah")
                    }
                    OutlinedButton(
                        onClick = { showMkdirDialog = true },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Folder baru")
                    }
                }
                if (state.isAtRoot) {
                    Text(
                        text = "Pilih folder utama dulu untuk unggah atau buat folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                if (state.message != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.message!!,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.clearMessage() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup pesan"
                                )
                            }
                        }
                    }
                }

                if (state.loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (state.entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Folder kosong.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(state.entries, key = { it.name }) { entry ->
                            FileEntryRow(
                                entry = entry,
                                showDelete = !state.isAtRoot,
                                enabled = !state.busy,
                                onClick = {
                                    if (entry.isDir) viewModel.navigate(entry)
                                },
                                onDownload = { viewModel.download(entry) },
                                onDelete = { deleteTarget = entry }
                            )
                            HorizontalDivider()
                        }
                    }
                }

                // Kartu kemajuan transfer
                val transfer = state.transfer
                if (transfer != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = transfer.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val fraction = transfer.fraction
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = progressLabel(transfer.doneBytes, transfer.totalBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.cancelTransfer() }) {
                                    Text("Batal")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMkdirDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            title = { Text("Folder baru") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Nama folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = folderName.isNotBlank(),
                    onClick = {
                        showMkdirDialog = false
                        viewModel.mkdir(folderName)
                    }
                ) { Text("Buat") }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text("Batal") }
            }
        )
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(if (target.isDir) "Hapus folder?" else "Hapus berkas?") },
            text = {
                Text(
                    if (target.isDir) {
                        "Folder \"${target.name}\" akan dihapus dari server dan tidak bisa dibatalkan. Hanya folder kosong yang bisa dihapus."
                    } else {
                        "Berkas \"${target.name}\" akan dihapus dari server dan tidak bisa dibatalkan."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    viewModel.delete(target)
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Batal") }
            }
        )
    }

    val pending = state.pendingOverwrite
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissOverwrite() },
            title = { Text("Berkas sudah ada") },
            text = {
                Text(
                    "\"${pending.name}\" sudah ada di folder ini. " +
                        "Timpa berkas di server dengan berkas dari perangkat ini?"
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmOverwrite() }) { Text("Timpa") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissOverwrite() }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun BreadcrumbRow(
    path: String,
    enabled: Boolean,
    onNavigate: (String) -> Unit
) {
    val segments = path.split('/').filter { it.isNotEmpty() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = { onNavigate("") },
            enabled = enabled && segments.isNotEmpty(),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(
                text = "Folder utama",
                fontWeight = if (segments.isEmpty()) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, softWrap = false
            )
        }
        segments.forEachIndexed { index, segment ->
            Text(text = "›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val targetPath = segments.take(index + 1).joinToString("/")
            TextButton(
                onClick = { onNavigate(targetPath) },
                enabled = enabled && index < segments.lastIndex,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = segment,
                    fontWeight = if (index == segments.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, softWrap = false
                )
            }
        }
    }
}

@Composable
private fun FileEntryRow(
    entry: RemoteEntry,
    showDelete: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled && entry.isDir, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (entry.isDir) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
            contentDescription = if (entry.isDir) "Folder" else "Berkas",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entrySubtitle(entry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (!entry.isDir) {
            IconButton(onClick = onDownload, enabled = enabled) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Unduh ${entry.name}"
                )
            }
        }
        if (showDelete) {
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Hapus ${entry.name}"
                )
            }
        }
    }
}

private fun entrySubtitle(entry: RemoteEntry): String {
    val date = if (entry.modified > 0) {
        SimpleDateFormat("d MMM yyyy HH:mm", Locale("id", "ID"))
            .format(Date(entry.modified))
    } else {
        ""
    }
    return if (entry.isDir) {
        if (date.isEmpty()) "Folder" else "Folder • $date"
    } else {
        if (date.isEmpty()) formatBytes(entry.size) else "${formatBytes(entry.size)} • $date"
    }
}

private fun progressLabel(done: Long, total: Long): String {
    return if (total > 0) {
        val percent = (done * 100 / total).coerceIn(0, 100)
        "${formatBytes(done)} dari ${formatBytes(total)} ($percent%)"
    } else {
        formatBytes(done)
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    return if (value >= 100) {
        "%.0f %s".format(Locale.US, value, units[unitIndex])
    } else {
        "%.1f %s".format(Locale.US, value, units[unitIndex])
    }
}
