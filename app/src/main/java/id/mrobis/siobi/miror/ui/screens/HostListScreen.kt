package id.mrobis.siobi.miror.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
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
    var showSettingsMenu by remember { mutableStateOf(false) }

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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Monitor,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Siobi Miror",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = onOpenGuide,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Panduan", maxLines = 1, softWrap = false)
                    }
                    Box {
                        TextButton(
                            onClick = { showSettingsMenu = true },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Pengaturan", maxLines = 1, softWrap = false)
                        }
                        DropdownMenu(
                            expanded = showSettingsMenu,
                            onDismissRequest = { showSettingsMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Kunci aplikasi") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Lock, contentDescription = null)
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    onOpenAppLock()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ekspor daftar host") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.FileUpload, contentDescription = null)
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    onExportHosts()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Impor daftar host") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null)
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    onImportHosts()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Cek pembaruan") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null)
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    onCheckUpdate()
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideTablet = maxWidth >= 720.dp
            val onlineCount = hosts.count { hostOnline[it.id] == true }
            val knownCount = hosts.count { hostOnline.containsKey(it.id) }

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
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            NetworkSummaryCard(
                                hostCount = hosts.size,
                                onlineCount = onlineCount,
                                knownCount = knownCount,
                                onScanNetwork = onStartNetworkScan,
                                onAddHost = { openNewHostEditor() }
                            )
                        }
                        items(hosts, key = { it.id }) { host ->
                            HostCard(
                                host = host,
                                isSelected = selectedHost?.id == host.id,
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
                        item { SecurityReminderNote() }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        if (selectedHost != null) {
                            HostDetailPane(
                                host = selectedHost,
                                online = hostOnline[selectedHost.id],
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
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        NetworkSummaryCard(
                            hostCount = hosts.size,
                            onlineCount = onlineCount,
                            knownCount = knownCount,
                            onScanNetwork = onStartNetworkScan,
                            onAddHost = { openNewHostEditor() }
                        )
                    }
                    items(hosts, key = { it.id }) { host ->
                        HostCard(
                            host = host,
                            isSelected = selectedHost?.id == host.id,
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
                    item { SecurityReminderNote() }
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
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Hapus host?") },
            text = {
                Text(
                    "Host \"${host.name}\" (${host.address}:${host.port}) beserta kata " +
                        "sandi terenkripsinya akan dihapus dari perangkat ini."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHost(host.id)
                        hostPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Hapus", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { hostPendingDelete = null },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Batal", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

/** Ringkasan kecil status jaringan + aksi utama pindai (pengganti hero lama). */
@Composable
private fun NetworkSummaryCard(
    hostCount: Int,
    onlineCount: Int,
    knownCount: Int,
    onScanNetwork: () -> Unit,
    onAddHost: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Jaringan lokal",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (knownCount == 0) {
                        "Memeriksa status $hostCount host…"
                    } else {
                        "$onlineCount dari $hostCount host online"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Sambung lewat LAN atau Tailscale. Status diperbarui otomatis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onScanNetwork,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Wifi,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text("Pindai Jaringan", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onAddHost,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Tambah Host", maxLines = 1, softWrap = false)
                }
            }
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
            EmptyHostsIllustration()
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Belum ada host",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pindai jaringan untuk menemukan laptop di Wi-Fi yang sama, " +
                    "atau tambahkan host secara manual.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onScanNetwork,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    Icons.Outlined.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pindai Jaringan", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onAddHost,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tambah Host", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(onClick = onOpenGuide) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Panduan Server", maxLines = 1, softWrap = false)
            }

            Spacer(modifier = Modifier.height(16.dp))
            SecurityReminderNote()
        }
    }
}

/** Ilustrasi garis sederhana: monitor + titik status, tanpa gradien. */
@Composable
private fun EmptyHostsIllustration() {
    val lineColor = MaterialTheme.colorScheme.outline
    val accentColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = Modifier
            .width(132.dp)
            .height(92.dp)
    ) {
        val stroke = 2.dp.toPx()
        val screenWidth = size.width * 0.82f
        val screenHeight = size.height * 0.62f
        val left = (size.width - screenWidth) / 2f
        val top = size.height * 0.06f
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(left, top),
            size = Size(screenWidth, screenHeight),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            style = Stroke(width = stroke)
        )
        // Garis bawah layar
        drawLine(
            color = lineColor,
            start = Offset(left, top + screenHeight * 0.78f),
            end = Offset(left + screenWidth, top + screenHeight * 0.78f),
            strokeWidth = stroke
        )
        // Titik status
        drawCircle(
            color = accentColor,
            radius = 4.dp.toPx(),
            center = Offset(size.width / 2f, top + screenHeight * 0.89f)
        )
        // Leher + alas monitor
        drawLine(
            color = lineColor,
            start = Offset(size.width / 2f, top + screenHeight),
            end = Offset(size.width / 2f, size.height * 0.86f),
            strokeWidth = stroke
        )
        drawLine(
            color = lineColor,
            start = Offset(size.width * 0.34f, size.height * 0.90f),
            end = Offset(size.width * 0.66f, size.height * 0.90f),
            strokeWidth = stroke
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostCard(
    host: HostProfile,
    isSelected: Boolean,
    onClick: () -> Unit,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    online: Boolean? = null,
    onWake: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onWakeAndConnect: () -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Computer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = host.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${host.address}:${host.port}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Menu host ${host.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        if (host.macAddress.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Bangunkan lalu sambung") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.PowerSettingsNew,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onWakeAndConnect()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Bangunkan saja (WoL)") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.PowerSettingsNew,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onWake()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(if (host.pinned) "Lepas sematan" else "Sematkan")
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.PushPin, contentDescription = null)
                            },
                            onClick = {
                                showMenu = false
                                onTogglePin()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Edit, contentDescription = null)
                            },
                            onClick = {
                                showMenu = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Hapus",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when (online) {
                                    true -> Color(0xFF1F9D55)
                                    false -> Color(0xFFD64545)
                                    null -> MaterialTheme.colorScheme.outline
                                }
                            )
                    )
                    Text(
                        text = when (online) {
                            true -> "Online"
                            false -> "Offline"
                            null -> "Memeriksa…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Surface(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = host.osType.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                if (host.pinned) {
                    Surface(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PushPin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Disematkan",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (host.hasSavedPassword) {
                            Icons.Outlined.Lock
                        } else {
                            Icons.Outlined.LockOpen
                        },
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (host.lastConnectedAt > 0L) {
                    Text(
                        text = "Terakhir tersambung " + java.text.SimpleDateFormat(
                            "d MMM HH:mm", java.util.Locale("id", "ID")
                        ).format(java.util.Date(host.lastConnectedAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = onConnect,
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp)
                ) {
                    Text(
                        text = "Sambung",
                        style = MaterialTheme.typography.labelLarge,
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
    online: Boolean?,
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
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = host.name,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${host.address}:${host.port}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when (online) {
                                        true -> Color(0xFF1F9D55)
                                        false -> Color(0xFFD64545)
                                        null -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                        Text(
                            text = when (online) {
                                true -> "Online"
                                false -> "Offline"
                                null -> "Memeriksa…"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                DetailRow(label = "Platform", value = host.osType.label)
                DetailRow(
                    label = "Kata sandi",
                    value = if (host.hasSavedPassword) {
                        "Tersimpan terenkripsi (Android Keystore)"
                    } else {
                        "Tanpa sandi (mode keamanan None)"
                    }
                )
                if (host.macAddress.isNotBlank()) {
                    DetailRow(label = "Alamat MAC (Wake-on-LAN)", value = host.macAddress)
                }
                DetailRow(
                    label = "Catatan",
                    value = host.notes.ifBlank { "Tidak ada catatan tambahan." }
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onConnect,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 26.dp)
                    ) {
                        Text("Sambung", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hapus", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onOpenGuide,
            modifier = Modifier.height(48.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text("Buka Panduan Server", maxLines = 1, softWrap = false)
        }

        SecurityReminderNote()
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
private fun SecurityReminderNote(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Gunakan hanya di LAN lokal atau Tailscale. " +
                "Jangan membuka port VNC (5900) ke internet publik.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
