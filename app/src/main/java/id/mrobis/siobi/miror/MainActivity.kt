package id.mrobis.siobi.miror

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.mrobis.siobi.miror.rfb.RfbConnectionState
import id.mrobis.siobi.miror.ui.AppScreen
import id.mrobis.siobi.miror.ui.MainViewModel
import id.mrobis.siobi.miror.ui.screens.HostListScreen
import id.mrobis.siobi.miror.ui.screens.MirrorScreen
import id.mrobis.siobi.miror.ui.screens.ServerGuideScreen
import id.mrobis.siobi.miror.ui.theme.SiobiMirorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SiobiMirorTheme {
                SiobiMirorApp()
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
    viewModel: MainViewModel = viewModel()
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
    val altActive by viewModel.altActive.collectAsStateWithLifecycle()

    // Jaga layar tetap menyala HANYA saat layar mirror tampil dan status terhubung
    val keepScreenOn = screen == AppScreen.MIRROR && connectionState is RfbConnectionState.Connected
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
                onDismissNetworkScan = viewModel::dismissNetworkScan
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
                onTypedText = viewModel::sendTypedText
            )
        }
    }
}
