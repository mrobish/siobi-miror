package id.mrobis.siobi.miror

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.mrobis.siobi.miror.rfb.RfbConnectionState
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import id.mrobis.siobi.miror.ui.AppLockScreen
import id.mrobis.siobi.miror.ui.AppLockSettingsDialog
import id.mrobis.siobi.miror.ui.AppLockStore
import id.mrobis.siobi.miror.ui.AppScreen
import id.mrobis.siobi.miror.ui.MainViewModel
import id.mrobis.siobi.miror.ui.screens.FileBrowserScreen
import id.mrobis.siobi.miror.ui.screens.HostListScreen
import id.mrobis.siobi.miror.ui.screens.MirrorScreen
import id.mrobis.siobi.miror.ui.screens.ServerGuideScreen
import id.mrobis.siobi.miror.ui.theme.SiobiMirorTheme
import id.mrobis.siobi.miror.update.AppUpdateChecker
import id.mrobis.siobi.miror.update.AppUpdater
import id.mrobis.siobi.miror.update.UpdateEvaluation

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_CONNECT_HOST_ID = "connect_host_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SiobiMirorTheme {
                SiobiMirorApp(connectHostId = intent?.getStringExtra(EXTRA_CONNECT_HOST_ID))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun KeepScreenOnEffect(keepScreenOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepScreenOn) {
        val window = view.context.findActivity()?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

@Composable
private fun SiobiMirorApp(
    viewModel: MainViewModel = viewModel(),
    connectHostId: String? = null
) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val hosts by viewModel.hosts.collectAsStateWithLifecycle()
    val selectedHostId by viewModel.selectedHostId.collectAsStateWithLifecycle()
    val activeHost by viewModel.activeHost.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val frameState by viewModel.frameState.collectAsStateWithLifecycle()
    val cursorState by viewModel.cursorState.collectAsStateWithLifecycle()
    val pointerState by viewModel.pointerState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val showMirrorIntro by viewModel.showMirrorIntro.collectAsStateWithLifecycle()
    val ctrlActive by viewModel.ctrlActive.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hostOnline by viewModel.hostOnline.collectAsStateWithLifecycle()
    val viewOnly by viewModel.viewOnly.collectAsStateWithLifecycle()
    val remoteClipboard by viewModel.remoteClipboard.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val qualityMode by viewModel.qualityMode.collectAsStateWithLifecycle()
    val statsFps by viewModel.statsFps.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportHostsJson().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "Daftar host diekspor", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Ekspor gagal", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                viewModel.importHostsJson(text)
            } catch (e: Exception) {
                Toast.makeText(context, "Impor gagal", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(connectHostId, hosts) {
        if (connectHostId != null) {
            val target = hosts.firstOrNull { it.id == connectHostId }
            if (target != null && screen == AppScreen.HOST_LIST) {
                viewModel.connectToHost(target)
            }
        }
    }
    var showAppLockSettings by remember { mutableStateOf(false) }
    var unlocked by remember {
        mutableStateOf(!AppLockStore.isPinSet(context))
    }
    val altActive by viewModel.altActive.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var updateEvaluation by remember { mutableStateOf<UpdateEvaluation?>(null) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    fun runUpdateCheck(manual: Boolean) {
        scope.launch {
            val result = AppUpdater.checkForUpdate(context)
            when (result) {
                is UpdateEvaluation.UpdateAvailable -> updateEvaluation = result
                is UpdateEvaluation.UpToDate -> if (manual) {
                    updateMessage =
                        "siobi miror ${AppUpdater.currentVersionName(context)} sudah versi terbaru.\n\nHak Cipta \u00A9 2026 mrobis Studio"
                }
                is UpdateEvaluation.NoApkAsset -> if (manual) {
                    updateMessage = "Ada rilis baru, tetapi berkas APK-nya belum tersedia."
                }
                is UpdateEvaluation.Error -> if (manual) {
                    updateMessage = result.reason
                }
            }
        }
    }

    // Cek pembaruan otomatis paling sering sekali sehari; gagal diam saja
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("update_check", Context.MODE_PRIVATE)
        val lastCheck = prefs.getLong("last_check_ms", 0L)
        val now = System.currentTimeMillis()
        if (AppUpdateChecker.shouldRunAutoCheck(lastCheck, now)) {
            prefs.edit().putLong("last_check_ms", now).apply()
            runUpdateCheck(manual = false)
        }
    }

    LaunchedEffect(remoteClipboard) {
        val text = remoteClipboard
        if (!text.isNullOrEmpty()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("siobi miror", text))
            viewModel.clearRemoteClipboard()
        }
    }

    LaunchedEffect(notice) {
        val message = notice
        if (!message.isNullOrEmpty()) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            viewModel.clearNotice()
        }
    }

    if (!unlocked) {
        AppLockScreen(onUnlocked = { unlocked = true })
        return
    }

    if (showAppLockSettings) {
        AppLockSettingsDialog(onDismiss = { showAppLockSettings = false })
    }

    // Jaga layar tetap menyala HANYA saat layar mirror tampil dan status terhubung
    val keepScreenOn = (screen == AppScreen.MIRROR || screen == AppScreen.FILES) &&
        connectionState is RfbConnectionState.Connected
    KeepScreenOnEffect(keepScreenOn = keepScreenOn)

    when (screen) {
        AppScreen.HOST_LIST -> {
            HostListScreen(
                hosts = hosts,
                selectedHostId = selectedHostId,
                scanState = scanState,
                onSelectHost = viewModel::selectHost,
                onConnectHost = viewModel::connectToHost,
                onSaveHost = viewModel::saveHost,
                onDeleteHost = viewModel::deleteHost,
                onOpenGuide = viewModel::openGuide,
                onStartNetworkScan = viewModel::startNetworkScan,
                onCancelNetworkScan = viewModel::cancelNetworkScan,
                onDismissNetworkScan = viewModel::dismissNetworkScan,
                onCheckUpdate = { runUpdateCheck(manual = true) },
                hostOnline = hostOnline,
                onWakeHost = viewModel::wakeHost,
                onOpenAppLock = { showAppLockSettings = true },
                onTogglePin = viewModel::togglePin,
                onWakeAndConnect = viewModel::wakeAndConnect,
                onExportHosts = { exportLauncher.launch("siobi-miror-hosts.json") },
                onImportHosts = { importLauncher.launch(arrayOf("application/json", "text/plain")) }
            )
        }

        AppScreen.GUIDE -> {
            BackHandler { viewModel.closeGuide() }
            ServerGuideScreen(onBack = viewModel::closeGuide)
        }

        AppScreen.MIRROR -> {
            BackHandler { viewModel.disconnectAndExitMirror() }
            MirrorScreen(
                host = activeHost,
                connectionState = connectionState,
                frameState = frameState,
                cursorState = cursorState,
                pointerState = pointerState,
                showFirstTimeHint = showMirrorIntro,
                ctrlActive = ctrlActive,
                altActive = altActive,
                onDismissFirstTimeHint = viewModel::dismissMirrorIntro,
                onDisconnect = viewModel::disconnectSession,
                onReconnect = viewModel::reconnectActiveHost,
                onExit = viewModel::disconnectAndExitMirror,
                onPointerMove = viewModel::sendPointerMove,
                onLeftClick = viewModel::sendLeftClick,
                onRightClick = viewModel::sendRightClick,
                onLeftDragStart = viewModel::sendLeftDragStart,
                onLeftDragMove = viewModel::sendLeftDragMove,
                onLeftDragEnd = viewModel::sendLeftDragEnd,
                onScrollWheel = viewModel::sendScrollWheel,
                onToggleCtrl = viewModel::toggleCtrl,
                onToggleAlt = viewModel::toggleAlt,
                onSpecialKey = viewModel::sendSpecialKey,
                onTypedText = viewModel::sendTypedText,
                viewOnly = viewOnly,
                onToggleViewOnly = viewModel::toggleViewOnly,
                onSendClipboard = {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val text = clipboard.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    viewModel.sendClipboardText(text)
                },
                onShortcut = viewModel::sendShortcut,
                onScreenshot = {
                    val bitmap = viewModel.currentFrameBitmap()
                    if (bitmap == null) {
                        Toast.makeText(context, "Belum ada gambar layar", Toast.LENGTH_SHORT).show()
                    } else {
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val name = "siobi-miror-${System.currentTimeMillis()}.png"
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    put(
                                        MediaStore.Images.Media.RELATIVE_PATH,
                                        "Pictures/siobi miror"
                                    )
                                }
                            }
                            val uri = context.contentResolver.insert(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                            )
                            val saved = uri != null && try {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                                } == true
                            } catch (e: Exception) {
                                false
                            }
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                Toast.makeText(
                                    context,
                                    if (saved) "Tangkapan layar tersimpan di Pictures/siobi miror"
                                    else "Tangkapan layar gagal disimpan",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                },
                qualityMode = qualityMode,
                onCycleQuality = viewModel::cycleQualityMode,
                isRecording = isRecording,
                onToggleRecording = viewModel::toggleRecording,
                statsFps = statsFps,
                onOpenFiles = viewModel::openFiles
            )
        }

        AppScreen.FILES -> {
            val target = remember(activeHost?.id) { viewModel.fileTransferTarget() }
            val filesHost = activeHost
            if (target != null && filesHost != null) {
                FileBrowserScreen(
                    hostName = filesHost.name,
                    address = target.first,
                    password = target.second,
                    onClose = viewModel::closeFiles
                )
            } else {
                LaunchedEffect(Unit) { viewModel.closeFiles() }
            }
        }
    }

    val available = updateEvaluation as? UpdateEvaluation.UpdateAvailable
    if (available != null) {
        AlertDialog(
            onDismissRequest = { if (!downloading) updateEvaluation = null },
            title = { Text("Pembaruan tersedia") },
            text = {
                Text(
                    "siobi miror ${available.release.version.format()} tersedia " +
                        "(${AppUpdateChecker.formatByteSize(available.apkAsset.sizeBytes)}).\n\n" +
                        available.notesSummary +
                        "\n\nHak Cipta \u00A9 2026 mrobis Studio"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !downloading,
                    onClick = {
                        if (!AppUpdater.canInstallPackages(context)) {
                            updateMessage =
                                "Izinkan siobi miror memasang aplikasi dari sumber ini, lalu tekan Unduh & Pasang lagi."
                            AppUpdater.openInstallPermissionSettings(context)
                        } else {
                            downloading = true
                            downloadProgress = 0f
                            scope.launch {
                                when (val result = AppUpdater.downloadApk(context, available) { progress ->
                                    downloadProgress = progress
                                }) {
                                    is AppUpdater.DownloadResult.Success -> {
                                        downloading = false
                                        updateEvaluation = null
                                        AppUpdater.installApk(context, result.file)
                                    }
                                    is AppUpdater.DownloadResult.Failure -> {
                                        downloading = false
                                        updateMessage = result.message
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text(if (downloading) "Mengunduh..." else "Unduh & Pasang")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !downloading,
                    onClick = { updateEvaluation = null }
                ) { Text("Nanti") }
            }
        )
        if (downloading) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Mengunduh pembaruan") },
                text = { LinearProgressIndicator(progress = { downloadProgress }) },
                confirmButton = {}
            )
        }
    }

    if (updateMessage != null) {
        AlertDialog(
            onDismissRequest = { updateMessage = null },
            title = { Text("Pembaruan siobi miror") },
            text = { Text(updateMessage!!) },
            confirmButton = {
                TextButton(onClick = { updateMessage = null }) { Text("Tutup") }
            }
        )
    }
}
