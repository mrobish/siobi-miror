package id.mrobis.siobi.miror.ui.screens

import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.mrobis.siobi.miror.file.RemoteEntry
import id.mrobis.siobi.miror.ui.FileBrowserViewModel
import id.mrobis.siobi.miror.ui.TransferUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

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
        // Bilah atas: kembali, judul + host, muat ulang
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali ke layar mirror"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Berkas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = hostName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { viewModel.refresh() },
                enabled = state.connected && !state.loading && !state.busy,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang daftar berkas"
                )
            }
        }

        BreadcrumbRow(
            path = state.path,
            enabled = state.connected && !state.busy && !state.loading,
            onNavigate = { viewModel.navigateToPath(it) }
        )
        HorizontalDivider()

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
                // Aksi utama: ke atas, Unggah, Folder Baru
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.up() },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier.size(52.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "Ke folder atas",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Button(
                        onClick = { uploadLauncher.launch(arrayOf("*/*")) },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unggah", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { showMkdirDialog = true },
                        enabled = !state.isAtRoot && !state.busy && !state.loading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Folder Baru", maxLines = 1, softWrap = false)
                    }
                }
                if (state.isAtRoot) {
                    Text(
                        text = "Pilih folder utama dulu untuk unggah atau buat folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                if (state.message != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.message!!,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearMessage() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup pesan"
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        state.loading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        state.entries.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(44.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            .copy(alpha = 0.55f)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Folder kosong.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 76.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                            .copy(alpha = 0.55f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Kartu kecil progres transfer di bawah
                val transfer = state.transfer
                if (transfer != null) {
                    TransferProgressCard(
                        transfer = transfer,
                        onCancel = { viewModel.cancelTransfer() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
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

/** Breadcrumb ringkas: pil folder utama › … › folder aktif, bisa digeser. */
@Composable
private fun BreadcrumbRow(
    path: String,
    enabled: Boolean,
    onNavigate: (String) -> Unit
) {
    val segments = path.split('/').filter { it.isNotEmpty() }
    val scrollState = rememberScrollState()
    LaunchedEffect(path) {
        if (scrollState.maxValue != Int.MAX_VALUE) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BreadcrumbChip(
            label = "Folder utama",
            current = segments.isEmpty(),
            enabled = enabled && segments.isNotEmpty(),
            onClick = { onNavigate("") }
        )
        segments.forEachIndexed { index, segment ->
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            val targetPath = segments.take(index + 1).joinToString("/")
            BreadcrumbChip(
                label = segment,
                current = index == segments.lastIndex,
                enabled = enabled && index < segments.lastIndex,
                onClick = { onNavigate(targetPath) }
            )
        }
    }
}

@Composable
private fun BreadcrumbChip(
    label: String,
    current: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (current) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            Color.Transparent
        },
        contentColor = if (current) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 10.dp, vertical = 14.dp)
        )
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
    var menuOpen by remember { mutableStateOf(false) }
    val (icon, tint) = entryIconAndTint(entry)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled && entry.isDir, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (entry.isDir) "Folder" else "Berkas",
                tint = tint,
                modifier = Modifier.size(23.dp)
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = entrySubtitle(entry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                enabled = enabled,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Menu ${entry.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                if (entry.isDir) {
                    DropdownMenuItem(
                        text = { Text("Buka") },
                        leadingIcon = {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        },
                        onClick = {
                            menuOpen = false
                            onClick()
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Unduh") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                        },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        }
                    )
                }
                if (showDelete) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Hapus",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/** Ikon + warna lembut menurut jenis berkas (ekstensi). */
private fun entryIconAndTint(entry: RemoteEntry): Pair<ImageVector, Color> {
    if (entry.isDir) return Icons.Rounded.Folder to Color(0xFFC98A1B)
    return when (entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "avif" ->
            Icons.Rounded.Image to Color(0xFF2E8B6E)
        "mp4", "mkv", "mov", "avi", "webm", "3gp" ->
            Icons.Rounded.Movie to Color(0xFF7A5FA8)
        "mp3", "wav", "ogg", "flac", "m4a", "aac" ->
            Icons.Rounded.AudioFile to Color(0xFFB85C7A)
        "pdf" -> Icons.Rounded.PictureAsPdf to Color(0xFFC0453E)
        "zip", "rar", "7z", "tar", "gz", "xz", "bz2", "apk" ->
            Icons.Rounded.Archive to Color(0xFF8A6D3B)
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "go", "rs",
        "c", "h", "cpp", "sh", "html", "css", "json", "xml", "yml", "yaml" ->
            Icons.Rounded.Code to Color(0xFF3E6FA8)
        "txt", "md", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods",
        "ppt", "pptx", "csv" ->
            Icons.Rounded.Description to Color(0xFF5B7A8C)
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile to Color(0xFF7A858D)
    }
}

/**
 * Kartu progres kecil: persen, kecepatan (byte/waktu, dihaluskan),
 * ukuran terkirim/total, perkiraan sisa waktu, dan Batal.
 */
@Composable
private fun TransferProgressCard(
    transfer: TransferUiState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var lastBytes by remember(transfer.label, transfer.isUpload) {
        mutableLongStateOf(transfer.doneBytes)
    }
    var lastTimeMs by remember(transfer.label, transfer.isUpload) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    var speedBps by remember(transfer.label, transfer.isUpload) {
        mutableDoubleStateOf(0.0)
    }
    LaunchedEffect(transfer.doneBytes) {
        val now = System.currentTimeMillis()
        val dtMs = now - lastTimeMs
        val dBytes = transfer.doneBytes - lastBytes
        if (dtMs >= 250 && dBytes >= 0) {
            val instant = dBytes * 1000.0 / dtMs
            speedBps = if (speedBps <= 0.0) instant else speedBps * 0.65 + instant * 0.35
            lastBytes = transfer.doneBytes
            lastTimeMs = now
        }
    }

    val percent = if (transfer.totalBytes > 0) {
        (transfer.doneBytes * 100 / transfer.totalBytes).coerceIn(0, 100)
    } else {
        null
    }
    val detail = buildString {
        append(progressLabel(transfer.doneBytes, transfer.totalBytes))
        if (speedBps > 0) {
            append(" • ")
            append(formatBytes(speedBps.roundToLong()))
            append("/dtk")
            if (transfer.totalBytes > transfer.doneBytes) {
                val etaSec = ((transfer.totalBytes - transfer.doneBytes) / speedBps)
                    .roundToLong()
                if (etaSec in 1..3599) append(" • ±$etaSec dtk lagi")
            }
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (transfer.isUpload) {
                        Icons.Rounded.Upload
                    } else {
                        Icons.Rounded.Download
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = transfer.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (percent != null) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                val fraction = transfer.fraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal", maxLines = 1, softWrap = false)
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
        "${formatBytes(done)} dari ${formatBytes(total)}"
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
