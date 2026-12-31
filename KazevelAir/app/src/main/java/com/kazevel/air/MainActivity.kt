package com.kazevel.air

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kazevel.air.data.AlarmAction
import com.kazevel.air.data.BiometricAuthHelper
import com.kazevel.air.data.ParkingTracker
import com.kazevel.air.data.PhoneNotificationListener
import com.kazevel.air.data.SppClientManager
import com.kazevel.air.ui.RemoteViewModel
import com.kazevel.air.ui.components.AmbientBackdrop
import com.kazevel.air.ui.components.KazevelNavBar
import com.kazevel.air.ui.components.NavTabItem
import com.kazevel.air.ui.screens.AppsScreen
import com.kazevel.air.ui.screens.AutoScreen
import com.kazevel.air.ui.screens.ConnectionScreen
import com.kazevel.air.ui.screens.ControlScreen
import com.kazevel.air.ui.theme.KazevelAirTheme
import com.kazevel.air.ui.theme.KazevelColors

private enum class RemoteTab(val label: String) {
    AUDIO("Audio"),
    AUTO("Auto"),
    APPS("Apps"),
    LINK("Enlace")
}

class MainActivity : ComponentActivity() {

    private companion object {
        const val HARDWARE_VOL_MIN_INTERVAL_MS = 85L
    }

    private val viewModel: RemoteViewModel by viewModels()
    private var lastHwVolumeEventMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingShareIntent(intent)

        setContent {
            KazevelAirTheme {
                KazevelAirRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val pendingAlarm = intent?.getStringExtra("pending_alarm_action")
        if (!pendingAlarm.isNullOrBlank()) {
            intent.removeExtra("pending_alarm_action")
            val action = AlarmAction.fromWire(pendingAlarm)
            if (action != null) {
                val prefs = viewModel.preferences.value
                if (prefs.alarmBiometricLock &&
                    (action == AlarmAction.UNLOCK || action == AlarmAction.TRUNK)
                ) {
                    BiometricAuthHelper.authenticate(
                        activity = this,
                        title = "${action.label} vehículo",
                        subtitle = "Confirma tu identidad para ejecutar esta acción.",
                        onSuccess = { viewModel.sendAlarm(action) },
                        onFailure = { msg -> viewModel.emitMessage(msg) }
                    )
                } else {
                    viewModel.sendAlarm(action)
                }
            }
        }
        val place = ParkingTracker.parseSharedIntent(intent) ?: return
        viewModel.sendSharedPlaceToRadio(place)
    }

    override fun onResume() {
        super.onResume()
        PhoneNotificationListener.rebindIfNeeded(this)
        viewModel.onResumeCheck()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val interceptEnabled = viewModel.preferences.value.interceptHardwareVolume
        if (interceptEnabled && SppClientManager.isConnected()) {
            val isVolUp = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
            val isVolDown = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
            if (isVolUp || isVolDown) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val now = SystemClock.elapsedRealtime()
                    if (event.repeatCount == 0 || now - lastHwVolumeEventMs >= HARDWARE_VOL_MIN_INTERVAL_MS) {
                        lastHwVolumeEventMs = now
                        window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (isVolUp) viewModel.volumeUp() else viewModel.volumeDown()
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun KazevelAirRoot(viewModel: RemoteViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val status by viewModel.radioStatus.collectAsStateWithLifecycle()
    val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val hasBtPermissions by viewModel.hasBtPermissions.collectAsStateWithLifecycle()
    val isBtEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val alarmTxState by viewModel.alarmTxState.collectAsStateWithLifecycle()
    val isFindPhoneRinging by viewModel.isFindPhoneRinging.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshEnvironment()
        viewModel.onResumeCheck()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshEnvironment()
        viewModel.onResumeCheck()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshEnvironment()
    }

    val requestLocationPermission: () -> Unit = {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    val requestPermissions = {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
        permissionLauncher.launch(perms)
    }

    val enableBluetooth: () -> Unit = {
        if (!hasBtPermissions) {
            requestPermissions()
        } else {
            runCatching {
                enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            Unit
        }
    }

    val triggerAlarm: (AlarmAction) -> Unit = { action ->
        val act = context as? android.app.Activity
        val needsBio = preferences.alarmBiometricLock &&
            (action == AlarmAction.UNLOCK || action == AlarmAction.TRUNK)
        if (needsBio && act != null) {
            BiometricAuthHelper.authenticate(
                activity = act,
                title = "${action.label} vehículo",
                subtitle = "Confirma tu identidad para continuar.",
                onSuccess = { viewModel.sendAlarm(action) },
                onFailure = { msg -> viewModel.emitMessage(msg) }
            )
        } else {
            viewModel.sendAlarm(action)
        }
    }

    val navItems = remember {
        listOf(
            NavTabItem("Audio", Icons.Rounded.MusicNote),
            NavTabItem("Auto", Icons.Rounded.DirectionsCar),
            NavTabItem("Apps", Icons.Rounded.Apps),
            NavTabItem("Enlace", Icons.Rounded.Link)
        )
    }

    AmbientBackdrop(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            containerColor = Color.Transparent,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 86.dp)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = KazevelColors.CardHighlight,
                        contentColor = KazevelColors.TextPrimary,
                        actionColor = KazevelColors.Cyan
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
            ) {
                when (RemoteTab.entries[selectedTabIndex]) {
                    RemoteTab.AUDIO -> ControlScreen(
                        connectionState = connectionState,
                        status = status,
                        preferences = preferences,
                        hasBtPermissions = hasBtPermissions,
                        isBtEnabled = isBtEnabled,
                        onRequestPermissions = requestPermissions,
                        onEnableBluetooth = enableBluetooth,
                        onOpenConnectionTab = { selectedTabIndex = RemoteTab.LINK.ordinal },
                        onToggleConnection = viewModel::toggleConnection,
                        isFindPhoneRinging = isFindPhoneRinging,
                        onStopFindPhone = viewModel::stopFindPhone,
                        onVolumeUp = viewModel::volumeUp,
                        onVolumeDown = viewModel::volumeDown,
                        onVolumeSet = viewModel::setVolume,
                        onToggleMute = viewModel::toggleMute,
                        onToggleAmp = viewModel::toggleAmp,
                        onLoudness = viewModel::triggerLoudness,
                        onOpenEq = viewModel::openEqualizer,
                        onPlayPause = viewModel::playPause,
                        onNext = viewModel::nextTrack,
                        onPrev = viewModel::prevTrack,
                        onSelectSource = viewModel::selectSource,
                        onSwitchSourceAB = viewModel::switchSourceAB,
                        onRadioStep = viewModel::radioStep,
                        onRadioSeek = viewModel::radioSeek,
                        onTuneRadioFreq = viewModel::tuneRadioInput,
                        modifier = Modifier.fillMaxSize()
                    )

                    RemoteTab.AUTO -> AutoScreen(
                        connectionState = connectionState,
                        status = status,
                        preferences = preferences,
                        hasBtPermissions = hasBtPermissions,
                        isBtEnabled = isBtEnabled,
                        alarmTxState = alarmTxState,
                        onAlarm = triggerAlarm,
                        onOpenSettings = { selectedTabIndex = RemoteTab.LINK.ordinal },
                        onSaveParkedHere = viewModel::saveParkedHereNow,
                        onOpenParked = viewModel::openParkedLocation,
                        onUpdateVehicle = viewModel::updateVehicleFromPhone,
                        onRecordFuelFill = viewModel::recordFuelFill,
                        onSelectGarageCar = { viewModel.selectGarageCar(it, syncRadio = true) },
                        onImportCustomCarPhoto = viewModel::importCustomCarPhoto,
                        onSetTrackAlertsEnabled = viewModel::setTrackAlertsEnabled,
                        onTrackEventSeen = viewModel::onTrackEventSeen,
                        onClearEvents = viewModel::clearVehicleEvents,
                        onStopRadioNav = viewModel::stopRadioNavigation,
                        onSaveTrackingCredentials = viewModel::saveTrackingCredentials,
                        onShowMessage = viewModel::emitMessage,
                        modifier = Modifier.fillMaxSize()
                    )

                    RemoteTab.APPS -> AppsScreen(
                        connectionState = connectionState,
                        apps = filteredApps,
                        searchQuery = searchQuery,
                        isLoadingApps = isLoadingApps,
                        onSearchChange = viewModel::updateSearchQuery,
                        onRefreshApps = viewModel::requestApps,
                        onGoHome = viewModel::goHome,
                        onLaunchSlot = viewModel::launchSlot,
                        onLaunchApp = viewModel::launchApp,
                        onSendLinkOrPlace = viewModel::sendLinkOrAddressToRadio,
                        onNavigateKazevel = { viewModel.navigateInKazevelMap(it) },
                        modifier = Modifier.fillMaxSize()
                    )

                    RemoteTab.LINK -> ConnectionScreen(
                        connectionState = connectionState,
                        pairedDevices = pairedDevices,
                        preferences = preferences,
                        logs = logs,
                        hasBtPermissions = hasBtPermissions,
                        isBtEnabled = isBtEnabled,
                        onRequestPermissions = requestPermissions,
                        onEnableBluetooth = enableBluetooth,
                        onRefreshDevices = viewModel::refreshEnvironment,
                        onSetFavorite = viewModel::setFavoriteDevice,
                        onConnectDevice = viewModel::connectTo,
                        onToggleConnection = viewModel::toggleConnection,
                        onSetAutoReconnect = viewModel::setAutoReconnect,
                        onSetInterceptHwVolume = viewModel::setInterceptHardwareVolume,
                        onSetVolumeStep = viewModel::setVolumeStep,
                        onSendManualCommand = viewModel::sendManualCommand,
                        onClearLogs = viewModel::clearLogs,
                        onToggleBtAlarm = viewModel::setBtAlarmEnabled,
                        onSaveAlarm = viewModel::saveAlarm,
                        onSaveAlarmAutomation = viewModel::saveAlarmAutomation,
                        alarmTxState = alarmTxState,
                        onStartStudyHold = viewModel::startAlarmStudyHold,
                        onStopStudyHold = viewModel::stopAlarmStudyHold,
                        onGetAutoAuthCode = viewModel::generatedAlarmAuthCode,
                        onToggleBridgeNotifications = viewModel::setBridgeNotifications,
                        onToggleBridgePrivacy = viewModel::setBridgePrivacyMode,
                        onToggleBridgeFindPhone = viewModel::setBridgeAllowFindPhone,
                        onToggleBridgeAutoPark = viewModel::setBridgeAutoPark,
                        onSaveBridgeAllowedApps = viewModel::setBridgeAllowedApps,
                        onRequestLocationPermission = requestLocationPermission,
                        onRequestBackup = viewModel::requestBackupFromRadio,
                        onRestoreBackup = viewModel::restoreBackupToRadio,
                        onSendClipboard = viewModel::sendClipboardToRadio,
                        onSaveFavoritesJson = viewModel::saveFavoriteContactsJson,
                        onSetNavBarStyle = viewModel::setNavBarStyle,
                        onSetRadialActions = viewModel::setRadialActionsCsv,
                        onSetRadioTheme = viewModel::setRadioTheme,
                        onSetRadioThemeMode = viewModel::setRadioThemeMode,
                        onSetRadioScreenDim = viewModel::setRadioScreenDim,
                        onSendRadioRecents = viewModel::sendRadioRecents,
                        onSaveTrackingCredentials = viewModel::saveTrackingCredentials,
                        radioDeviceId = status.radioDeviceId,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Banner OTA flotante encima de la barra
                availableUpdate?.let { update ->
                    androidx.compose.material3.Surface(
                        modifier = Modifier
                            .padding(start = 14.dp, end = 14.dp, bottom = 92.dp)
                            .align(Alignment.BottomCenter),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        color = KazevelColors.CardSurfaceSolid,
                        border = androidx.compose.foundation.BorderStroke(1.dp, KazevelColors.Cyan)
                    ) {
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nueva versión v${update.versionName}",
                                    color = KazevelColors.Cyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = update.notes.ifBlank { "Actualización disponible en GitHub Releases" },
                                    color = KazevelColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    runCatching {
                                        val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.apkUrl))
                                        context.startActivity(i)
                                    }
                                    viewModel.dismissUpdateBanner()
                                }
                            ) {
                                Text("Descargar", color = KazevelColors.Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            androidx.compose.material3.TextButton(onClick = viewModel::dismissUpdateBanner) {
                                Text("Luego", color = KazevelColors.TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Nueva barra flotante "Isla con luz + Botón central radial"
                KazevelNavBar(
                    tabs = navItems,
                    selectedIndex = selectedTabIndex,
                    style = preferences.navBarStyle,
                    alarmEnabled = preferences.btAlarmEnabled,
                    ampOn = status.ampOn,
                    muted = status.muted,
                    radialActions = preferences.radialActionsCsv.split(",").filter { it.isNotBlank() },
                    onSelect = { selectedTabIndex = it },
                    onQuickAmp = viewModel::toggleAmp,
                    onQuickMute = viewModel::toggleMute,
                    onQuickPark = { selectedTabIndex = RemoteTab.AUTO.ordinal; viewModel.saveParkedHereNow() },
                    onQuickLock = { triggerAlarm(AlarmAction.LOCK) },
                    onQuickUnlock = { triggerAlarm(AlarmAction.UNLOCK) },
                    onQuickWaze = { viewModel.launchSlot("nav", "Mapa") },
                    onQuickNight = { viewModel.setRadioThemeMode("night") },
                    onQuickRecents = viewModel::sendRadioRecents,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
