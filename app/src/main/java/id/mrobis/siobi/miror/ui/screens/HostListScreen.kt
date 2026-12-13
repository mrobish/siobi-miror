package id.mrobis.siobi.miror.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.mrobis.siobi.miror.data.HostProfile
import id.mrobis.siobi.miror.ui.NetworkScanUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostListScreen(
    hosts: List<HostProfile>,
    selectedHostId: String?,
    scanState: NetworkScanUiState,
    onSelectHost: (String) -> Unit,
    onConnectHost: (HostProfile) -> Unit,
    onSaveHost: (HostProfile, String?, Boolean) -> Unit,
    onDeleteHost: (String) -> Unit,
    onOpenGuide: () -> Unit,
    onStartNetworkScan: () -> Unit,
    onCancelNetworkScan: () -> Unit,
    onDismissNetworkScan: () -> Unit,
    onCheckUpdate: () -> Unit = {},
    hostOnline: Map<String, Boolean> = emptyMap(),
    onWakeHost: (HostProfile) -> Unit = {},
    onOpenAppLock: () -> Unit = {},
    onTogglePin: (HostProfile) -> Unit = {},
    onWakeAndConnect: (HostProfile) -> Unit = {},
    onExportHosts: () -> Unit = {},
    onImportHosts: () -> Unit = {}
) {
    var showEditor by remember { mutableStateOf(false) }
    var editingHost by remember { mutableStateOf<HostProfile?>(null) }
    var prefillAddress by remember { mutableStateOf<String?>(null) }
    var prefillPort by remember { mutableStateOf<Int?>(null) }
    var hostPendingDelete by remember { mutableStateOf<HostProfile?>(null) }

    val selectedHost = remember(hosts, selectedHostId) {
        hosts.firstOrNull { it.id == selectedHostId } ?: hosts.firstOrNull()
    }

    fun openNewHostEditor(address: String? = null, port: Int? = null) {
        editingHost = null
        prefillAddress = address
        prefillPort = port
        showEditor = true
    }

    fun openEditHostEditor(host: HostProfile) {
        editingHost = host
        prefillAddress = null
        prefillPort = null
        showEditor = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .shadow(6.dp, RoundedCornerShape(13.dp))
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            Color(0xFF14A3B8)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Monitor,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                        Text(
                            text = "siobi miror",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Klien VNC jaringan lokal & Tailscale",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onExportHosts) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = "Ekspor daftar host"
                        )
                    }
                    IconButton(onClick = onImportHosts) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = "Impor daftar host"
                        )
                    }
                    IconButton(onClick = onOpenAppLock) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Kunci aplikasi"
                        )
                    }
                    IconButton(onClick = onCheckUpdate) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Cek pembaruan"
                        )
                    }
                    TextButton(onClick = onOpenGuide) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Panduan", maxLines = 1, softWrap = false)
                    }
                }
            )
        },
        floatingActionButton = {
            if (hosts.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { openNewHostEditor() },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Tambah Host", maxLines = 1, softWrap = false) }
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideTablet = maxWidth >= 720.dp

            if (hosts.isEmpty()) {
                EmptyHostsView(
                    onAddHost = { openNewHostEditor() },
                    onScanNetwork = onStartNetworkScan,
                    onOpenGuide = onOpenGuide
                )
            } else if (isWideTablet) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { ModernHeroBanner() }
                        item {
                            ScanNetworkBannerButton(onClick = onStartNetworkScan)
                        }
                        items(hosts, key = { it.id }) { host ->
                            HostCard(
                                host = host,
                                isSelected = selectedHost?.id == host.id,
                                showQuickActions = false,
                                onClick = { onSelectHost(host.id) },
                                onConnect = { onConnectHost(host) },
                                onEdit = { openEditHostEditor(host) },
                                onDelete = { hostPendingDelete = host },
                                online = hostOnline[host.id],
                                onWake = { onWakeHost(host) },
                                onTogglePin = { onTogglePin(host) },
                                onWakeAndConnect = { onWakeAndConnect(host) }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        if (selectedHost != null) {
                            HostDetailPane(
                                host = selectedHost,
                                onConnect = { onConnectHost(selectedHost) },
                                onEdit = { openEditHostEditor(selectedHost) },
                                onDelete = { hostPendingDelete = selectedHost },
                                onOpenGuide = onOpenGuide
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { ModernHeroBanner() }
                    item {
                        ScanNetworkBannerButton(onClick = onStartNetworkScan)
                    }
                    item {
                        SecurityReminderBanner()
                    }
                    items(hosts, key = { it.id }) { host ->
                        HostCard(
                            host = host,
                            isSelected = selectedHost?.id == host.id,
                            showQuickActions = true,
                            onClick = { onSelectHost(host.id) },
                            onConnect = { onConnectHost(host) },
                            onEdit = { openEditHostEditor(host) },
                            onDelete = { hostPendingDelete = host },
                            online = hostOnline[host.id],
                            onWake = { onWakeHost(host) },
                            onTogglePin = { onTogglePin(host) },
                            onWakeAndConnect = { onWakeAndConnect(host) }
                        )
                    }
                }
            }
        }
    }

    if (scanState.isOpen) {
        NetworkScanDialog(
            state = scanState,
            onCancelScan = onCancelNetworkScan,
            onRescan = onStartNetworkScan,
            onSelectHost = { discovered ->
                onDismissNetworkScan()
                openNewHostEditor(address = discovered.ip, port = discovered.port)
            },
            onDismiss = onDismissNetworkScan
        )
    }

    if (showEditor) {
        HostEditorDialog(
            initialHost = editingHost,
            prefillAddress = prefillAddress,
            prefillPort = prefillPort,
            onDismiss = { showEditor = false },
            onSave = { profile, newPassword, clearPassword ->
                onSaveHost(profile, newPassword, clearPassword)
                showEditor = false
            }
        )
    }

    hostPendingDelete?.let { host ->
        AlertDialog(
            onDismissRequest = { hostPendingDelete = null },
            title = { Text("Hapus Host?") },
            text = {
                Text("Host \"${host.name}\" (${host.address}:${host.port}) beserta kata sandi terenkripsinya akan dihapus dari perangkat ini.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteHost(host.id)
                        hostPendingDelete = null
                    }
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { hostPendingDelete = null }) {
                    Text("Batal", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}


@Composable
private fun ModernHeroBanner() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF073B3A), Color(0xFF0E6E7E), Color(0xFF14A3B8))
                    )
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Layar laptop, dekat di tangan",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Kualitas otomatis dan sambung ulang pintar siap menjaga sesi tetap nyaman.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
            CaterpillarAnimation(
                modifier = Modifier
                    .width(132.dp)
                    .height(82.dp)
            )
        }
    }
}

@Composable
private fun ScanNetworkBannerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            Color(0xFF14A3B8)
                        )
                    )
                )
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pindai Jaringan",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Temukan laptop di Wi-Fi yang sama",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun EmptyHostsView(
    onAddHost: () -> Unit,
    onScanNetwork: () -> Unit,
    onOpenGuide: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CaterpillarAnimation(
                modifier = Modifier
                    .width(190.dp)
                    .height(118.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Belum ada host VNC tersimpan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pindai Wi-Fi lokal untuk menemukan laptop Anda secara otomatis, atau tambahkan alamat host secara manual.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onScanNetwork,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pindai Jaringan", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(10.dp))

            FilledTonalButton(
                onClick = onAddHost,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tambah Host", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenGuide,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Panduan Server", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(20.dp))
            SecurityReminderBanner()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostCard(
    host: HostProfile,
    isSelected: Boolean,
    showQuickActions: Boolean,
    onClick: () -> Unit,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    online: Boolean? = null,
    onWake: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onWakeAndConnect: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(if (isSelected) 10.dp else 3.dp, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Nama + alamat:port di kiri, ikon ubah/hapus terpisah di kanan
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    Color(0xFF14A3B8)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = host.name.trim().take(1).uppercase().ifBlank { "S" },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = host.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when (online) {
                                        true -> Color(0xFF2FBF71)
                                        false -> Color(0xFFE05252)
                                        null -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                        Text(
                            text = "${host.address}:${host.port}" + when (online) {
                                true -> "  •  siap"
                                false -> "  •  tidak terjangkau"
                                null -> ""
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (host.lastConnectedAt > 0L) {
                        Text(
                            text = "Terakhir login " + java.text.SimpleDateFormat(
                                "d MMM HH:mm", java.util.Locale("id", "ID")
                            ).format(java.util.Date(host.lastConnectedAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (showQuickActions) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        IconButton(
                            onClick = onTogglePin,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = if (host.pinned) "Lepas sematan" else "Sematkan host",
                                modifier = Modifier.size(20.dp),
                                tint = if (host.pinned) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Ubah host",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Hapus host",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Metadata: chip platform + label sandi pendek (FlowRow aman di lebar sempit)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = host.osType.shortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (host.hasSavedPassword) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (host.hasSavedPassword) "Sandi tersimpan" else "Tanpa sandi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (host.notes.isNotBlank()) {
                Text(
                    text = host.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Tombol utama Sambung lebar penuh di bagian bawah kartu (tidak pernah terjepit)
            if (showQuickActions && host.macAddress.isNotBlank()) {
                FilledTonalButton(
                    onClick = onWakeAndConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bangunkan lalu Sambung", maxLines = 1, softWrap = false)
                }
            }

            if (showQuickActions) {
                Button(
                    onClick = onConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Sambung",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HostDetailPane(
    host: HostProfile,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenGuide: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = host.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${host.address}:${host.port}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                HorizontalDivider()

                DetailRow(label = "Platform", value = host.osType.label)
                DetailRow(
                    label = "Kata Sandi",
                    value = if (host.hasSavedPassword) {
                        "Sandi tersimpan terenkripsi (Android Keystore)"
                    } else {
                        "Tanpa sandi (mode keamanan None)"
                    }
                )
                DetailRow(
                    label = "Catatan",
                    value = host.notes.ifBlank { "Tidak ada catatan tambahan." }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = onConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sambung", maxLines = 1, softWrap = false)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ubah", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hapus", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        SecurityReminderBanner()

        OutlinedButton(
            onClick = onOpenGuide,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Buka Panduan Server", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SecurityReminderBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = "Gunakan hanya di LAN lokal atau Tailscale. Jangan membuka port VNC (5900) ke internet publik.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
