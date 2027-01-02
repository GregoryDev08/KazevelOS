package com.kazevel.air.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object SppClientManager {

    private const val TAG = "KazevelSppClient"
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    const val SERVICE_NAME = "KazevelAir"

    private const val HEARTBEAT_CHECK_MS = 2_000L
    private const val HEARTBEAT_IDLE_MS = 8_000L
    private const val APPS_TIMEOUT_MS = 8_000L
    private const val MAX_LOGS = 150
    private val BACKOFF_SECONDS = intArrayOf(2, 4, 8, 16, 30)

    private lateinit var appContext: Context
    private var prefsRepoRef: PreferencesRepository? = null
    private val initialized = AtomicBoolean(false)
    private var phoneStateJob: Job? = null
    private var wasConnectedThisSession = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _status = MutableStateFlow(RadioStatus())
    val status: StateFlow<RadioStatus> = _status.asStateFlow()

    private val _apps = MutableStateFlow<List<RadioApp>>(emptyList())
    val apps: StateFlow<List<RadioApp>> = _apps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _logs = MutableStateFlow<List<SppLogEntry>>(emptyList())
    val logs: StateFlow<List<SppLogEntry>> = _logs.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<PairedDeviceInfo>>(emptyList())
    val pairedDevices: StateFlow<List<PairedDeviceInfo>> = _pairedDevices.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _hasBtPermissions = MutableStateFlow(false)
    val hasBtPermissions: StateFlow<Boolean> = _hasBtPermissions.asStateFlow()

    private val _errorEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val errorEvents: SharedFlow<String> = _errorEvents.asSharedFlow()

    private val logIdCounter = AtomicLong(1L)
    private val connectionToken = AtomicLong(0L)
    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    @Volatile
    private var currentSocket: BluetoothSocket? = null

    @Volatile
    private var outgoingChannel: Channel<String>? = null

    @Volatile
    private var connectionJob: Job? = null

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var appsTimeoutJob: Job? = null

    @Volatile
    private var activeAddress: String? = null

    @Volatile
    private var activeName: String = ""

    @Volatile
    private var manualDisconnect: Boolean = false

    @Volatile
    private var lastTrafficMs: Long = 0L

    @Volatile
    private var lastParkingSaveMs: Long = 0L

    @Volatile
    private var lastRadioLat: Double = Double.NaN

    @Volatile
    private var lastRadioLon: Double = Double.NaN

    @Volatile
    private var reconnectAttempt: Int = 0

    @Volatile
    private var prefs: UserPreferences = UserPreferences()

    private var a2dpProxy: BluetoothA2dp? = null

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching {
                when (intent.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                        val enabled = state == BluetoothAdapter.STATE_ON
                        _isBluetoothEnabled.value = enabled
                        if (!enabled && (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF)) {
                            appendLog(LogDirection.SYS, "Bluetooth del teléfono apagado")
                            cancelReconnect()
                            closeActiveSession()
                            cancelAppsTimeout()
                            _isLoadingApps.value = false
                            _connectionState.value = ConnectionState.Disconnected
                        } else if (enabled) {
                            appendLog(LogDirection.SYS, "Bluetooth del teléfono encendido")
                            refreshPairedDevices()
                            maybeAutoConnect("Bluetooth encendido")
                        }
                    }

                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                        val device = extractBluetoothDevice(intent) ?: return
                        if (state == BluetoothProfile.STATE_CONNECTED) {
                            onExternalDeviceConnected(device, "A2DP")
                        }
                    }

                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        val device = extractBluetoothDevice(intent) ?: return
                        onExternalDeviceConnected(device, "ACL")
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "Error en BroadcastReceiver BT", e)
            }
        }
    }

    fun init(context: Context, prefsRepository: PreferencesRepository) {
        if (!initialized.compareAndSet(false, true)) return
        appContext = context.applicationContext
        prefsRepoRef = prefsRepository

        updateBluetoothEnvironment()

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(btReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(btReceiver, filter)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar BroadcastReceiver BT", e)
        }

        scope.launch {
            prefsRepository.ensureAlarmAuthCode(AlarmIdentity.generateForDevice(appContext))
        }

        scope.launch {
            prefsRepository.preferencesFlow.collect { updated ->
                val oldFav = prefs.favoriteAddress
                prefs = updated
                PhoneNotificationListener.prefsSnapshot = updated
                AlarmAutomationState.syncService(appContext, updated)
                publishAlarmReady()
                refreshPairedDevices()
                if (updated.autoReconnect && updated.favoriteAddress.isNotBlank() &&
                    updated.favoriteAddress != oldFav && !isConnectedOrConnecting() && !manualDisconnect
                ) {
                    maybeAutoConnect("Auto favorito actualizado")
                }
            }
        }

        bindA2dpProxyIfPermitted()
    }

    fun hasRequiredBluetoothPermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        if (!initialized.get()) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun updateBluetoothEnvironment() {
        if (!initialized.get()) return
        val hasPerms = hasRequiredBluetoothPermissions(appContext)
        _hasBtPermissions.value = hasPerms
        val adapter = getBluetoothAdapter()
        _isBluetoothEnabled.value = try {
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
        refreshPairedDevices()
        publishAlarmReady()
        if (hasPerms) {
            bindA2dpProxyIfPermitted()
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        if (!initialized.get()) return
        val adapter = getBluetoothAdapter()
        if (adapter == null || !hasConnectPermission()) {
            _pairedDevices.value = emptyList()
            return
        }
        val favAddr = prefs.favoriteAddress
        val list = try {
            adapter.bondedDevices
                ?.map { dev ->
                    val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: dev.address
                    PairedDeviceInfo(
                        name = name,
                        address = dev.address,
                        isFavorite = dev.address.equals(favAddr, ignoreCase = true)
                    )
                }
                ?.sortedWith(compareByDescending<PairedDeviceInfo> { it.isFavorite }.thenBy { it.name.lowercase(Locale.ROOT) })
                .orEmpty()
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException leyendo dispositivos emparejados", se)
            emptyList()
        }
        _pairedDevices.value = list
    }

    fun onExternalDeviceConnected(device: BluetoothDevice, source: String) {
        if (!initialized.get()) return
        val fav = prefs.favoriteAddress
        if (fav.isBlank() || !prefs.autoReconnect) return
        val address = runCatching { device.address }.getOrNull() ?: return
        if (!address.equals(fav, ignoreCase = true)) return
        if (isConnected()) return

        val name = if (hasConnectPermission()) {
            runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: prefs.favoriteName.ifBlank { address }
        } else {
            prefs.favoriteName.ifBlank { address }
        }

        appendLog(LogDirection.SYS, "Detectado $name por $source · iniciando SPP")
        manualDisconnect = false
        connect(address, name, resetBackoff = true)
    }

    fun onExternalDeviceDisconnected(context: Context, device: BluetoothDevice, source: String) {
        if (!initialized.get()) return
        val fav = prefs.favoriteAddress
        if (fav.isBlank()) return
        val address = runCatching { device.address }.getOrNull() ?: return
        if (!address.equals(fav, ignoreCase = true)) return
        appendLog(LogDirection.SYS, "Desconexión BT ($source) detectada · guardando estacionamiento")
        wasConnectedThisSession = true
        maybeRecordParkingOnDisconnect(context.applicationContext)
    }

    fun maybeAutoConnect(reason: String = "Inicio") {
        if (!initialized.get()) return
        if (!prefs.autoReconnect || manualDisconnect) return
        val favAddr = prefs.favoriteAddress
        if (favAddr.isBlank()) return
        if (isConnectedOrConnecting()) return
        if (!hasConnectPermission() || !_isBluetoothEnabled.value) return

        val name = prefs.favoriteName.ifBlank { favAddr }
        appendLog(LogDirection.SYS, "Auto-conexión ($reason) → $name")
        connect(favAddr, name, resetBackoff = true)
    }

    fun connect(address: String, displayName: String, resetBackoff: Boolean = true) {
        if (!initialized.get()) return
        if (address.isBlank()) return
        if (!hasConnectPermission()) {
            _connectionState.value = ConnectionState.Error("Falta permiso de Bluetooth")
            appendLog(LogDirection.SYS, "No se puede conectar: falta permiso BLUETOOTH_CONNECT")
            return
        }
        val adapter = getBluetoothAdapter()
        if (adapter == null) {
            _connectionState.value = ConnectionState.Error("Este dispositivo no tiene Bluetooth")
            return
        }
        if (!adapter.isEnabled) {
            _isBluetoothEnabled.value = false
            _connectionState.value = ConnectionState.Error("Bluetooth apagado")
            appendLog(LogDirection.SYS, "No se puede conectar: Bluetooth apagado")
            return
        }

        manualDisconnect = false
        if (resetBackoff) {
            reconnectAttempt = 0
            cancelReconnect()
        }
        closeActiveSession()

        activeAddress = address
        activeName = displayName.ifBlank { address }
        _connectionState.value = ConnectionState.Connecting(activeName)
        val token = connectionToken.incrementAndGet()

        connectionJob = scope.launch {
            runConnectionLoop(token, adapter, address, activeName)
        }
    }

    fun disconnect() {
        manualDisconnect = true
        connectionToken.incrementAndGet()
        cancelReconnect()
        cancelAppsTimeout()
        closeActiveSession()
        _isLoadingApps.value = false
        _connectionState.value = ConnectionState.Disconnected
        appendLog(LogDirection.SYS, "Desconectado por el usuario")
    }

    fun alarmUnavailableReason(forRemote: Boolean = false): String? {
        if (!initialized.get()) return "Servicio no inicializado"
        if (!prefs.btAlarmEnabled) return "Alarma Bluetooth desactivada"
        if (forRemote && !prefs.alarmFromRadio) return "Control desde radio desactivado"
        if (!prefs.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) return "Falta código de autorización"
        return AlarmBleAdvertiser.unavailableReason(appContext)
    }

    fun alarmReady(): Boolean = alarmUnavailableReason(forRemote = true) == null

    private fun publishAlarmReady() {
        if (isConnected()) {
            val reason = alarmUnavailableReason(forRemote = true)
            sendJson(AlarmReadyEvent(reason == null, reason.orEmpty()).toJson())
        }
    }

    /** Envía cualquier payload JSON del puente Celular -> Radio (notificaciones, estado, ubicación). */
    fun sendBridgeJson(obj: JSONObject): Boolean {
        if (!isConnected()) return false
        return sendJson(obj)
    }

    fun sendPhoneStateNow() {
        if (!isConnected() || !initialized.get()) return
        sendJson(PhoneStateMonitor.buildPhoneStateJson(appContext))
    }

    fun sendSharedPlace(place: ParkingTracker.SharedPlace): Boolean {
        val json = JSONObject()
            .put("type", "share_location")
            .put("label", place.label)
        if (place.lat != null && place.lon != null) {
            json.put("lat", place.lat).put("lon", place.lon)
        }
        return sendBridgeJson(json)
    }

    fun sendVehicleUpdate(odoKm: Long?, fuelLiters: Float?): Boolean {
        return sendBridgeJson(PhoneUtilitiesHelper.buildVehicleUpdateJson(odoKm, fuelLiters))
    }

    fun requestBackup(): Boolean {
        return sendBridgeJson(JSONObject().put("type", "request_backup"))
    }

    fun restoreBackup(backupJson: String): Boolean {
        return runCatching {
            val obj = JSONObject(backupJson).put("type", "restore_backup")
            sendBridgeJson(obj)
        }.getOrDefault(false)
    }

    fun sendFavorites(contactsJson: String): Boolean {
        return runCatching {
            val arr = org.json.JSONArray(contactsJson)
            sendBridgeJson(JSONObject().put("type", "favorites").put("items", arr))
        }.getOrDefault(false)
    }

    fun sendCallState(state: String, number: String, name: String): Boolean {
        return sendBridgeJson(
            JSONObject()
                .put("type", "call_state")
                .put("state", state)
                .put("number", number)
                .put("name", name)
        )
    }

    fun sendClipboard(text: String, speak: Boolean): Boolean {
        if (text.isBlank()) return false
        return sendBridgeJson(
            JSONObject()
                .put("type", "clipboard")
                .put("text", text.trim())
                .put("speak", speak)
        )
    }

    fun setRadioTheme(style: String): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "set_theme").put("val", style))

    fun setRadioThemeMode(mode: String): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "set_theme_mode").put("val", mode))

    fun setRadioGarageCar(carId: String): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "set_garage_car").put("val", carId.trim()))

    fun setRadioScreenDim(dimPct: Int, brightPct: Int = -1): Boolean =
        sendBridgeJson(
            JSONObject()
                .put("cmd", "set_screen_dim")
                .put("dim", dimPct.coerceIn(0, 65))
                .put("bright", if (brightPct < 0) -1 else brightPct.coerceIn(10, 100))
        )

    fun sendRadioHome(): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "home"))

    fun sendRadioRecents(): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "radio_recents"))

    fun openUrlOnRadio(url: String): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "open_url").put("url", url.trim()))

    fun navigateInKazevelMap(queryOrLabel: String, lat: Double? = null, lon: Double? = null): Boolean {
        val obj = JSONObject().put("cmd", "nav_kazevel")
        if (lat != null && lon != null) {
            obj.put("lat", lat).put("lon", lon).put("label", queryOrLabel.trim())
        } else {
            obj.put("query", queryOrLabel.trim())
        }
        return sendBridgeJson(obj)
    }

    fun stopRadioNavigation(): Boolean =
        sendBridgeJson(JSONObject().put("cmd", "nav_stop"))

    fun savePlaceToRadio(name: String, lat: Double, lon: Double): Boolean =
        sendBridgeJson(
            JSONObject()
                .put("cmd", "nav_save_place")
                .put("name", name.trim())
                .put("lat", lat)
                .put("lon", lon)
        )

    fun sendFuelFill(usd: Float, liters: Float, odoKm: Int, fullTank: Boolean): Boolean =
        sendBridgeJson(
            JSONObject()
                .put("type", "fuel_fill")
                .put("usd", usd.toDouble())
                .put("liters", liters.toDouble())
                .put("odoKm", odoKm)
                .put("fullTank", fullTank)
        )

    private fun startPhoneStateLoop(token: Long) {
        phoneStateJob?.cancel()
        phoneStateJob = scope.launch {
            while (isActive && connectionToken.get() == token && isConnected()) {
                sendPhoneStateNow()
                delay(45_000L)
            }
        }
    }

    private fun maybeRecordParkingOnDisconnect(ctxOverride: Context? = null) {
        if (!initialized.get() && ctxOverride == null) return
        val ctx = ctxOverride ?: appContext
        val now = System.currentTimeMillis()
        if (now - lastParkingSaveMs < 15_000L) return
        if (!wasConnectedThisSession && ctxOverride == null) return
        wasConnectedThisSession = false
        AlarmAutomationState.resetDrivingState()
        AlarmLockReminder.onRadioDisconnected(ctx, prefs)
        if (!prefs.bridgeAutoPark) return
        val repo = prefsRepoRef ?: return
        lastParkingSaveMs = now
        scope.launch {
            val loc = ParkingTracker.fetchFreshOrBestLocation(ctx, 5_000L)
            val lat = loc?.latitude ?: lastRadioLat
            val lon = loc?.longitude ?: lastRadioLon
            if (!lat.isNaN() && !lon.isNaN()) {
                repo.saveParkedLocation(lat, lon, System.currentTimeMillis())
                val src = if (loc != null) "GPS celular" else "GPS radio"
                repo.appendVehicleEvent("park", "Auto estacionado", "Ubicación guardada ($src)")
                com.kazevel.air.widget.MyCarWidget.requestRefresh(ctx)
                LocalAlertNotifier.show(ctx, "Auto estacionado", "Ubicación guardada ($src).", 4104)
                appendLog(LogDirection.SYS, "Estacionamiento guardado ($src)")
            } else {
                appendLog(LogDirection.SYS, "No se pudo obtener ubicación al desconectar")
            }
        }
    }

    fun sendAlarm(action: AlarmAction, fromRadio: Boolean = false) {
        val current = prefs
        fun complete(ok: Boolean, reason: String) {
            if (fromRadio) {
                sendJson(AlarmAck(action.wire, ok, reason, alarmReady()).toJson())
            } else if (!ok) {
                _errorEvents.tryEmit(reason)
            }
        }
        if (!current.btAlarmEnabled) {
            complete(false, "Alarma Bluetooth desactivada")
            return
        }
        if (fromRadio && !action.isRemoteAllowed) {
            complete(false, "Código de estudio solo desde el teléfono")
            return
        }
        if (fromRadio && !current.alarmFromRadio) {
            complete(false, "Control desde radio desactivado")
            return
        }
        if (!current.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) {
            complete(false, "Configura el código de autorización")
            return
        }
        val command = current.alarmCommands[action.wire] ?: action.defaultByte
        if (action == AlarmAction.LOCK) {
            AlarmAutomationState.onLockCommandSent()
            AlarmLockReminder.cancel(appContext)
        }
        AlarmBleAdvertiser.send(appContext, current.alarmAuthCodeHex, command, current.alarmBurstMs, action.label, silent = false, done = ::complete)
    }

    fun startAlarmStudyHold() {
        val current = prefs
        if (!current.btAlarmEnabled) {
            _errorEvents.tryEmit("Activa la alarma Bluetooth en Ajustes")
            return
        }
        if (!current.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) {
            _errorEvents.tryEmit("Configura el código de autorización")
            return
        }
        val command = current.alarmCommands[AlarmAction.STUDY.wire] ?: AlarmAction.STUDY.defaultByte
        AlarmBleAdvertiser.startHold(
            context = appContext,
            auth = current.alarmAuthCodeHex,
            command = command,
            minDurationMs = current.alarmBurstMs,
            label = AlarmAction.STUDY.label
        ) { ok, reason ->
            if (!ok) _errorEvents.tryEmit(reason)
        }
    }

    fun stopAlarmStudyHold() {
        if (initialized.get()) AlarmBleAdvertiser.stopHold(appContext)
    }

    fun isConnected(): Boolean = _connectionState.value is ConnectionState.Connected

    fun isConnectedOrConnecting(): Boolean {
        val st = _connectionState.value
        return st is ConnectionState.Connected || st is ConnectionState.Connecting
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    // --- Comandos SPP exactos ---

    fun volumeUp(step: Int = prefs.volumeStep): Boolean {
        val safeStep = step.coerceIn(1, 10)
        return sendJson(JSONObject().put("cmd", "vol_up").put("step", safeStep))
    }

    fun volumeDown(step: Int = prefs.volumeStep): Boolean {
        val safeStep = step.coerceIn(1, 10)
        return sendJson(JSONObject().put("cmd", "vol_down").put("step", safeStep))
    }

    fun setVolume(value: Int): Boolean {
        val max = _status.value.maxVol.coerceAtLeast(1)
        val clamped = value.coerceIn(0, max)
        return sendJson(JSONObject().put("cmd", "vol_set").put("val", clamped))
    }

    fun mute(): Boolean = sendJson(JSONObject().put("cmd", "mute"))

    fun unmute(): Boolean = sendJson(JSONObject().put("cmd", "unmute"))

    fun toggleMute(): Boolean {
        return if (_status.value.muted) unmute() else mute()
    }

    fun setAmp(on: Boolean): Boolean {
        return sendJson(JSONObject().put("cmd", if (on) "amp_on" else "amp_off"))
    }

    fun toggleAmp(): Boolean {
        val next = !_status.value.ampOn
        val ok = sendJson(JSONObject().put("cmd", "amp").put("val", next))
        if (ok) {
            _status.value = _status.value.copy(ampOn = next)
        }
        return ok
    }

    fun triggerLoudness(): Boolean = sendJson(JSONObject().put("cmd", "loudness"))

    fun openEqualizer(): Boolean = sendJson(JSONObject().put("cmd", "open_eq"))

    fun playPause(): Boolean = sendJson(JSONObject().put("cmd", "play_pause"))

    fun next(): Boolean = sendJson(JSONObject().put("cmd", "next"))

    fun prev(): Boolean = sendJson(JSONObject().put("cmd", "prev"))

    fun setSource(source: String): Boolean {
        return sendJson(JSONObject().put("cmd", "source").put("val", source))
    }

    fun switchSource(): Boolean = sendJson(JSONObject().put("cmd", "switch_source"))

    fun radioStep(dir: Int): Boolean {
        val safeDir = if (dir >= 0) 1 else -1
        return sendJson(JSONObject().put("cmd", "radio_step").put("dir", safeDir))
    }

    fun radioSeek(dir: Int): Boolean {
        val safeDir = if (dir >= 0) 1 else -1
        return sendJson(JSONObject().put("cmd", "radio_seek").put("dir", safeDir))
    }

    fun radioSetFreq(khz: Int): Boolean {
        if (khz <= 0) return false
        return sendJson(JSONObject().put("cmd", "radio_freq").put("khz", khz))
    }

    fun launchSlot(slot: String): Boolean {
        return sendJson(JSONObject().put("cmd", "launch").put("slot", slot))
    }

    fun launchPackage(pkg: String): Boolean {
        return sendJson(JSONObject().put("cmd", "launch").put("pkg", pkg))
    }

    fun home(): Boolean = sendJson(JSONObject().put("cmd", "home"))

    fun requestApps(): Boolean {
        val ok = sendJson(JSONObject().put("cmd", "apps"))
        if (ok) {
            _isLoadingApps.value = true
            startAppsTimeout()
        } else {
            cancelAppsTimeout()
            _isLoadingApps.value = false
        }
        return ok
    }

    private fun startAppsTimeout() {
        cancelAppsTimeout()
        appsTimeoutJob = scope.launch {
            delay(APPS_TIMEOUT_MS)
            if (isActive && _isLoadingApps.value) {
                _isLoadingApps.value = false
                appendLog(LogDirection.SYS, "Tiempo de espera agotado al pedir lista de apps (8s)")
                _errorEvents.tryEmit("La radio tardó demasiado en responder la lista de apps")
            }
        }
    }

    private fun cancelAppsTimeout() {
        appsTimeoutJob?.cancel()
        appsTimeoutJob = null
    }

    fun requestStatus(): Boolean = sendJson(JSONObject().put("cmd", "status"))

    fun sendRaw(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return false
        return enqueueLine(trimmed)
    }

    private fun sendJson(obj: JSONObject): Boolean = enqueueLine(obj.toString())

    private fun enqueueLine(line: String): Boolean {
        val channel = outgoingChannel
        val sock = currentSocket
        if (channel == null || sock == null || !sock.isConnected || !isConnected()) {
            appendLog(LogDirection.SYS, "TX omitido (sin conexión): $line")
            return false
        }
        val sent = runCatching { channel.trySend(line).isSuccess }.getOrDefault(false)
        if (!sent) {
            appendLog(LogDirection.SYS, "No se pudo encolar comando (socket cerrado): $line")
            notifyCommandFailure(line, "El socket SPP se cerró antes de enviar el comando")
        }
        return sent
    }

    private fun notifyCommandFailure(line: String, reason: String) {
        when {
            line.contains("\"apps\"") -> {
                cancelAppsTimeout()
                _isLoadingApps.value = false
                _errorEvents.tryEmit("No se pudo obtener apps: $reason")
            }
            line.contains("\"vol_") || line.contains("\"mute\"") || line.contains("\"unmute\"") -> {
                _errorEvents.tryEmit("No se pudo ajustar volumen: $reason")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runConnectionLoop(
        token: Long,
        adapter: BluetoothAdapter,
        address: String,
        displayName: String
    ) {
        var socket: BluetoothSocket? = null
        val txChannel = Channel<String>(capacity = Channel.UNLIMITED)
        var writerJob: Job? = null
        var heartbeatJob: Job? = null

        try {
            val device = try {
                adapter.getRemoteDevice(address)
            } catch (e: IllegalArgumentException) {
                throw IOException("Dirección Bluetooth inválida: $address", e)
            }

            val resolvedName = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: displayName
            if (connectionToken.get() != token) return
            activeName = resolvedName
            _connectionState.value = ConnectionState.Connecting(resolvedName)

            try {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            } catch (_: SecurityException) {
            }

            socket = openRfcommSocketWithFallback(device)
            if (connectionToken.get() != token) {
                runCatching { socket.close() }
                return
            }

            currentSocket = socket
            outgoingChannel = txChannel
            reconnectAttempt = 0
            lastTrafficMs = SystemClock.elapsedRealtime()

            _connectionState.value = ConnectionState.Connected(resolvedName, address)
            wasConnectedThisSession = true
            AlarmLockReminder.cancel(appContext)
            appendLog(LogDirection.SYS, "Conectado por SPP a $resolvedName ($address)")
            publishAlarmReady()
            startPhoneStateLoop(token)

            val out: OutputStream = socket.outputStream
            writerJob = scope.launch {
                try {
                    for (line in txChannel) {
                        val bytes = (line + "\n").toByteArray(StandardCharsets.UTF_8)
                        try {
                            out.write(bytes)
                            out.flush()
                            lastTrafficMs = SystemClock.elapsedRealtime()
                            appendLog(LogDirection.TX, line)
                        } catch (io: IOException) {
                            if (connectionToken.get() == token && isActive) {
                                appendLog(LogDirection.SYS, "Error TX: ${io.message ?: "canal cerrado"}")
                                notifyCommandFailure(line, "conexión cerrada con el radio")
                                runCatching { socket.close() }
                            }
                            break
                        }
                    }
                } catch (_: CancellationException) {
                    // Cierre normal de sesión
                } catch (e: Exception) {
                    if (connectionToken.get() == token && isActive) {
                        appendLog(LogDirection.SYS, "Error TX: ${e.message ?: "canal cerrado"}")
                        runCatching { socket.close() }
                    }
                }
            }

            heartbeatJob = scope.launch {
                try {
                    while (isActive && connectionToken.get() == token) {
                        delay(HEARTBEAT_CHECK_MS)
                        val idle = SystemClock.elapsedRealtime() - lastTrafficMs
                        if (idle >= HEARTBEAT_IDLE_MS && isConnected()) {
                            runCatching { txChannel.trySend(JSONObject().put("cmd", "status").toString()) }
                        }
                    }
                } catch (_: CancellationException) {
                    // Cierre normal de sesión
                }
            }

            publishAlarmReady()

            // Solicita estado inicial, respaldo y sincroniza favoritos tras conectar
            runCatching { txChannel.trySend(JSONObject().put("cmd", "status").toString()) }
            runCatching {
                val favs = org.json.JSONArray(prefs.favoriteContactsJson)
                if (favs.length() > 0) {
                    txChannel.trySend(JSONObject().put("type", "favorites").put("items", favs).toString())
                }
            }
            runCatching { txChannel.trySend(JSONObject().put("type", "request_backup").toString()) }

            val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.UTF_8))
            while (coroutineContextIsActive(token)) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    lastTrafficMs = SystemClock.elapsedRealtime()
                    appendLog(LogDirection.RX, trimmed)
                    parseIncomingLine(trimmed)
                }
            }
            if (!manualDisconnect && connectionToken.get() == token) {
                appendLog(LogDirection.SYS, "El radio cerró el socket SPP")
            }
        } catch (_: CancellationException) {
            // Cancelado intencionalmente al desconectar o reconectar
        } catch (se: SecurityException) {
            if (connectionToken.get() == token) {
                appendLog(LogDirection.SYS, "Permiso Bluetooth denegado: ${se.message}")
                _connectionState.value = ConnectionState.Error("Permiso Bluetooth denegado")
                manualDisconnect = true
            }
        } catch (e: Exception) {
            if (!manualDisconnect && connectionToken.get() == token) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "No se pudo conectar por SPP"
                appendLog(LogDirection.SYS, "Fallo conexión SPP: $msg")
                _connectionState.value = ConnectionState.Error(msg)
            }
        } finally {
            heartbeatJob?.cancel()
            writerJob?.cancel()
            txChannel.close()
            if (outgoingChannel === txChannel) outgoingChannel = null
            runCatching { socket?.close() }
            if (currentSocket === socket) currentSocket = null

            // Solo actualizar estado global si seguimos siendo la sesión activa
            if (connectionToken.get() == token) {
                phoneStateJob?.cancel()
                phoneStateJob = null
                maybeRecordParkingOnDisconnect()
                cancelAppsTimeout()
                _isLoadingApps.value = false

                if (!manualDisconnect && prefs.autoReconnect &&
                    address.equals(prefs.favoriteAddress, ignoreCase = true) &&
                    _isBluetoothEnabled.value && hasConnectPermission()
                ) {
                    scheduleReconnect(address, activeName.ifBlank { displayName })
                } else if (manualDisconnect || _connectionState.value is ConnectionState.Connected) {
                    _connectionState.value = ConnectionState.Disconnected
                }
            }
        }
    }

    private fun coroutineContextIsActive(token: Long): Boolean {
        return connectionToken.get() == token && scope.isActive
    }

    @SuppressLint("MissingPermission")
    private fun openRfcommSocketWithFallback(device: BluetoothDevice): BluetoothSocket {
        // 1) Intento estándar SDP UUID
        var standardSocket: BluetoothSocket? = null
        try {
            appendLog(LogDirection.SYS, "Conectando vía RFCOMM UUID ($SERVICE_NAME)…")
            standardSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            standardSocket.connect()
            return standardSocket
        } catch (primary: IOException) {
            runCatching { standardSocket?.close() }
            appendLog(
                LogDirection.SYS,
                "SDP falló (${primary.message ?: "IOException"}) · probando fallback canal 1…"
            )
        }

        // 2) Fallback por reflexión (radios chinas donde SDP falla o no anuncia 0x1101)
        var fallbackSocket: BluetoothSocket? = null
        try {
            val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            fallbackSocket = method.invoke(device, 1) as? BluetoothSocket
                ?: throw IOException("createRfcommSocket(1) devolvió null")
            fallbackSocket.connect()
            appendLog(LogDirection.SYS, "Conectado mediante fallback RFCOMM canal 1")
            return fallbackSocket
        } catch (fallback: Exception) {
            runCatching { fallbackSocket?.close() }
            throw IOException("Error conectando por SDP y canal 1: ${fallback.message}", fallback)
        }
    }

    private fun scheduleReconnect(address: String, displayName: String) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            if (!isActive || manualDisconnect || !prefs.autoReconnect ||
                !address.equals(prefs.favoriteAddress, ignoreCase = true)
            ) {
                return@launch
            }
            if (!_isBluetoothEnabled.value || !hasConnectPermission()) {
                _connectionState.value = ConnectionState.Disconnected
                return@launch
            }
            val delaySec = BACKOFF_SECONDS[reconnectAttempt.coerceAtMost(BACKOFF_SECONDS.lastIndex)]
            reconnectAttempt++
            _connectionState.value = ConnectionState.Reconnecting(displayName, reconnectAttempt, delaySec)
            appendLog(LogDirection.SYS, "Reintento #$reconnectAttempt en ${delaySec}s → $displayName")
            delay(delaySec * 1_000L)
            if (!isActive || manualDisconnect || isConnectedOrConnecting()) return@launch
            connect(address, displayName, resetBackoff = false)
        }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun closeActiveSession() {
        cancelAppsTimeout()
        val job = connectionJob
        connectionJob = null
        val channel = outgoingChannel
        outgoingChannel = null
        channel?.close()
        val sock = currentSocket
        currentSocket = null
        runCatching { sock?.close() }
        job?.cancel()
    }

    private fun parseIncomingLine(raw: String) {
        if (!raw.startsWith("{")) return
        try {
            val obj = JSONObject(raw)
            if (obj.optString("cmd").lowercase(Locale.ROOT) == "alarm") {
                val wire = obj.optString("action").lowercase(Locale.ROOT)
                val action = AlarmAction.fromWire(wire)
                if (action == null) {
                    sendJson(AlarmAck(wire, false, "Acción inválida", alarmReady()).toJson())
                } else sendAlarm(action, fromRadio = true)
                return
            }
            when (obj.optString("cmd").lowercase(Locale.ROOT)) {
                "find_phone" -> {
                    val action = obj.optString("action", "start").lowercase(Locale.ROOT)
                    if (action == "stop") {
                        FindPhoneHelper.stop(appContext)
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "find_phone").put("ok", true).put("reason", "Silenciado"))
                    } else if (!prefs.bridgeAllowFindPhone) {
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "find_phone").put("ok", false).put("reason", "Desactivado en Kazevel Air"))
                    } else {
                        val (ok, msg) = FindPhoneHelper.start(appContext)
                        FindPhoneHelper.onStoppedByUser = { reason ->
                            sendJson(JSONObject().put("type", "phone_ack").put("action", "find_phone").put("ok", true).put("reason", reason))
                        }
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "find_phone").put("ok", ok).put("reason", msg))
                    }
                    return
                }
                "reply_notif" -> {
                    val key = obj.optString("id", "")
                    val text = obj.optString("text", "").trim()
                    if (key.isEmpty() || text.isEmpty()) {
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "reply_notif").put("ok", false).put("reason", "Respuesta vacía"))
                    } else {
                        val (ok, msg) = PhoneNotificationListener.sendQuickReply(appContext, key, text)
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "reply_notif").put("ok", ok).put("reason", msg))
                    }
                    return
                }
                "dismiss_notif" -> {
                    val key = obj.optString("id", "")
                    if (key.isNotEmpty()) PhoneNotificationListener.dismissNotification(key)
                    return
                }
                "torch_toggle" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.toggleTorch(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "torch_toggle").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "dnd_toggle" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.toggleDnd(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "dnd_toggle").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "ringer_cycle" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.cycleRingerMode(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "ringer_cycle").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "media_vol_step" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.stepMediaVolume(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "media_vol_step").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "brightness_step" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.stepBrightness(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "brightness_step").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "auto_rotate_toggle" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.toggleAutoRotate(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "auto_rotate_toggle").put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "camera_quick" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.openCameraQuick(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "camera_quick").put("ok", ok).put("reason", msg))
                    return
                }
                "send_location" -> {
                    val loc = ParkingTracker.getBestLastLocation(appContext)
                    if (loc != null) {
                        sendSharedPlace(ParkingTracker.SharedPlace(loc.latitude, loc.longitude, "Ubicación del celular"))
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "send_location").put("ok", true).put("reason", "Ubicación enviada al radio"))
                    } else {
                        sendJson(JSONObject().put("type", "phone_ack").put("action", "send_location").put("ok", false).put("reason", "Sin señal GPS en el celular"))
                    }
                    return
                }
                "wifi_panel", "internet_panel", "hotspot_settings", "airplane_settings",
                "bt_settings", "nfc_settings", "location_settings", "sync_settings",
                "battery_saver_settings", "display_settings", "screen_lock" -> {
                    val cmdName = obj.optString("cmd").lowercase(Locale.ROOT)
                    val (ok, msg) = PhoneUtilitiesHelper.handleRestrictedCommand(appContext, cmdName)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", cmdName).put("ok", ok).put("reason", msg))
                    sendPhoneStateNow()
                    return
                }
                "call_answer" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.answerCall(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "call_answer").put("ok", ok).put("reason", msg))
                    return
                }
                "call_end" -> {
                    val (ok, msg) = PhoneUtilitiesHelper.endCall(appContext)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "call_end").put("ok", ok).put("reason", msg))
                    return
                }
                "call_dial" -> {
                    val number = obj.optString("val", "").trim()
                    val (ok, msg) = PhoneUtilitiesHelper.dialNumber(appContext, number)
                    sendJson(JSONObject().put("type", "phone_ack").put("action", "call_dial").put("ok", ok).put("reason", msg))
                    return
                }
            }
            when (obj.optString("type", "").lowercase(Locale.ROOT)) {
                "backup_data" -> {
                    val repo = prefsRepoRef
                    val rawJson = obj.toString()
                    val tripsArr = obj.optJSONArray("trips")
                    val fuelArr = obj.optJSONArray("fuelLog")
                    if (repo != null) {
                        scope.launch {
                            repo.saveBackupData(rawJson, System.currentTimeMillis())
                            if (tripsArr != null && tripsArr.length() > 0) {
                                repo.saveRecentTripsArray(tripsArr.toString())
                            }
                            if (fuelArr != null && fuelArr.length() > 0) {
                                repo.saveFuelLogJson(fuelArr.toString())
                            }
                            com.kazevel.air.widget.MyCarWidget.requestRefresh(appContext)
                        }
                    }
                    appendLog(LogDirection.SYS, "Respaldo del vehículo sincronizado")
                    _errorEvents.tryEmit("Respaldo sincronizado desde el radio")
                    return
                }
                "obd_alert" -> {
                    val title = obj.optString("title", "Alerta OBD-II")
                    val msg = obj.optString("message", "Revisa el estado del motor")
                    LocalAlertNotifier.show(appContext, title, msg, 4105)
                    _errorEvents.tryEmit("$title: $msg")
                    prefsRepoRef?.let { repo -> scope.launch { repo.appendVehicleEvent("obd", title, msg) } }
                    return
                }
                "drag_run" -> {
                    val t60 = obj.optDouble("t60", 0.0)
                    val t100 = obj.optDouble("t100", 0.0)
                    val t402 = obj.optDouble("t402", 0.0)
                    val maxKmh = obj.optInt("maxKmh", 0)
                    val summary = buildString {
                        if (t100 > 0) append(String.format(Locale.US, "0–100: %.2fs ", t100))
                        if (t60 > 0) append(String.format(Locale.US, "0–60: %.2fs ", t60))
                        if (t402 > 0) append(String.format(Locale.US, "¼M: %.2fs ", t402))
                        append("Máx $maxKmh km/h")
                    }.trim()
                    LocalAlertNotifier.show(appContext, "Tiempo registrado", summary, 4106)
                    _errorEvents.tryEmit("Cronómetro: $summary")
                    prefsRepoRef?.let { repo ->
                        scope.launch {
                            repo.appendDragRun(obj)
                            repo.appendVehicleEvent("drag", "Carrera 0–100 / ¼M", summary)
                        }
                    }
                    return
                }
                "maintenance_alert" -> {
                    val title = obj.optString("title", "Mantenimiento pendiente")
                    val msg = obj.optString("message", obj.optString("text", "Revisa el mantenimiento de tu vehículo"))
                    LocalAlertNotifier.show(appContext, title, msg, 4101)
                    _errorEvents.tryEmit("$title: $msg")
                    prefsRepoRef?.let { repo -> scope.launch { repo.appendVehicleEvent("maint", title, msg) } }
                    return
                }
                "valet_alert" -> {
                    val title = obj.optString("title", "Alerta Modo Valet")
                    val msg = obj.optString("message", obj.optString("text", "Se superó un límite del modo valet"))
                    LocalAlertNotifier.show(appContext, title, msg, 4102)
                    _errorEvents.tryEmit("$title: $msg")
                    prefsRepoRef?.let { repo -> scope.launch { repo.appendVehicleEvent("valet", title, msg) } }
                    return
                }
                "trip_summary" -> {
                    val tripObj = obj.optJSONObject("trip")
                    val dist = if (obj.has("distanceKm")) obj.optDouble("distanceKm", 0.0)
                        else tripObj?.optDouble("km", 0.0) ?: 0.0
                    val mins = if (obj.has("durationMin")) obj.optInt("durationMin", 0)
                        else if (tripObj != null) (((tripObj.optLong("e") - tripObj.optLong("s")) / 60_000L).coerceAtLeast(1L)).toInt()
                        else 0
                    val maxKmh = if (obj.has("maxSpeedKmh")) obj.optInt("maxSpeedKmh", 0)
                        else tripObj?.optInt("max", 0) ?: 0
                    val msg = String.format(Locale.US, "Distancia: %.2f km · %d min · Máx %d km/h", dist, mins, maxKmh)
                    LocalAlertNotifier.show(appContext, "Viaje registrado", msg, 4103)
                    appendLog(LogDirection.SYS, "Resumen de viaje: $msg")
                    val repo = prefsRepoRef
                    if (repo != null && dist >= 0.05) {
                        scope.launch {
                            if (tripObj != null) repo.appendRecentTrip(tripObj)
                            repo.appendVehicleEvent("trip", "Viaje finalizado", msg)
                        }
                    }
                    return
                }
                "status" -> {
                    val prev = _status.value
                    val maxVol = obj.optInt("maxVol", prev.maxVol.coerceAtLeast(1)).coerceAtLeast(1)
                    val vol = obj.optInt("vol", prev.vol).coerceIn(0, maxVol)
                    val fuel = if (obj.has("fuelLiters") && !obj.isNull("fuelLiters")) {
                        obj.optDouble("fuelLiters", prev.fuelLiters.toDouble()).toFloat()
                    } else {
                        prev.fuelLiters
                    }
                    val tankCap = if (obj.has("tankCapacity") && !obj.isNull("tankCapacity")) {
                        obj.optDouble("tankCapacity", prev.tankCapacity.toDouble()).toFloat().coerceAtLeast(10f)
                    } else {
                        prev.tankCapacity
                    }
                    val tripKm = if (obj.has("tripKm") && !obj.isNull("tripKm")) {
                        obj.optDouble("tripKm", prev.tripKm.toDouble()).toFloat().coerceAtLeast(0f)
                    } else {
                        prev.tripKm
                    }
                    val rLat = if (obj.has("lat") && !obj.isNull("lat")) obj.optDouble("lat", Double.NaN) else lastRadioLat
                    val rLon = if (obj.has("lon") && !obj.isNull("lon")) obj.optDouble("lon", Double.NaN) else lastRadioLon
                    if (!rLat.isNaN() && !rLon.isNaN()) {
                        lastRadioLat = rLat
                        lastRadioLon = rLon
                    }
                    val speedKmh = obj.optInt("speedKmh", prev.speedKmh).coerceAtLeast(0)
                    AlarmAutomationState.onSpeedUpdate(speedKmh)
                    _status.value = RadioStatus(
                        vol = vol,
                        maxVol = maxVol,
                        muted = obj.optBoolean("muted", prev.muted),
                        mcu = obj.optBoolean("mcu", prev.mcu),
                        ampOn = obj.optBoolean("amp", prev.ampOn),
                        source = obj.optString("source", prev.source).lowercase(Locale.ROOT),
                        sourceLabel = obj.optString("sourceLabel", prev.sourceLabel),
                        playing = obj.optBoolean("playing", prev.playing),
                        title = obj.optString("title", ""),
                        artist = obj.optString("artist", ""),
                        radio = obj.optString("radio", ""),
                        vehicle = obj.optString("vehicle", prev.vehicle),
                        garageCarId = obj.optString("garageCarId", prev.garageCarId),
                        odoKm = obj.optLong("odoKm", prev.odoKm),
                        fuelLiters = fuel,
                        tankCapacity = tankCap,
                        tripKm = tripKm,
                        rangeKm = obj.optInt("rangeKm", prev.rangeKm),
                        fuelKmPerL = obj.optDouble("fuelKmPerL", prev.fuelKmPerL.toDouble()).toFloat(),
                        fuelConfidence = obj.optInt("fuelConfidence", prev.fuelConfidence),
                        fuelTrend = obj.optString("fuelTrend", prev.fuelTrend),
                        obdConnected = obj.optBoolean("obdConnected", false),
                        obdRpm = obj.optInt("obdRpm", 0),
                        obdCoolantC = obj.optInt("obdCoolantC", -999),
                        obdVoltageV = obj.optDouble("obdVoltageV", -1.0).toFloat(),
                        obdLoadPct = obj.optInt("obdLoadPct", -1),
                        obdDtcCount = obj.optInt("obdDtcCount", 0),
                        themeStyle = obj.optString("themeStyle", prev.themeStyle),
                        themeMode = obj.optString("themeMode", prev.themeMode),
                        radioDeviceId = obj.optString("deviceId", prev.radioDeviceId),
                        radioLat = rLat,
                        radioLon = rLon,
                        navActive = obj.optBoolean("navActive", false),
                        navDest = obj.optString("navDest", ""),
                        navStep = obj.optString("navStep", ""),
                        navEta = obj.optString("navEta", ""),
                        navSummary = obj.optString("navSummary", ""),
                        navDestLat = obj.optDouble("navDestLat", Double.NaN),
                        navDestLon = obj.optDouble("navDestLon", Double.NaN),
                        version = obj.optString("version", prev.version),
                        speedKmh = speedKmh,
                        hasReceivedStatus = true
                    )
                }

                "apps" -> {
                    cancelAppsTimeout()
                    val arr = obj.optJSONArray("apps")
                    val rawList = mutableListOf<RadioApp>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val pkg = item.optString("pkg", "").trim()
                            val label = item.optString("label", pkg).trim()
                            if (pkg.isNotEmpty()) {
                                rawList.add(RadioApp(pkg = pkg, label = label.ifEmpty { pkg }))
                            }
                        }
                    }
                    // Deduplicar por pkg (insensible a mayúsculas), conservando el label más corto
                    val deduped = rawList
                        .groupBy { it.pkg.lowercase(Locale.ROOT) }
                        .values
                        .map { candidates ->
                            candidates.minByOrNull { it.label.length } ?: candidates.first()
                        }
                        .sortedBy { it.label.lowercase(Locale.ROOT) }

                    val dupCount = rawList.size - deduped.size
                    if (dupCount > 0) {
                        appendLog(
                            LogDirection.SYS,
                            "Apps cargadas: ${deduped.size} (${dupCount} duplicados omitidos)"
                        )
                    }
                    _apps.value = deduped
                    _isLoadingApps.value = false
                }
            }
        } catch (e: Exception) {
            appendLog(LogDirection.SYS, "JSON recibido inválido: ${e.message}")
        }
    }

    private fun appendLog(direction: LogDirection, text: String) {
        val ts = synchronized(timeFormatter) { timeFormatter.format(Date()) }
        val entry = SppLogEntry(
            id = logIdCounter.getAndIncrement(),
            timestamp = ts,
            direction = direction,
            text = text
        )
        _logs.update { current ->
            val next = current + entry
            if (next.size > MAX_LOGS) next.drop(next.size - MAX_LOGS) else next
        }
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        val mgr = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    @SuppressLint("MissingPermission")
    private fun bindA2dpProxyIfPermitted() {
        if (a2dpProxy != null || !hasConnectPermission()) return
        val adapter = getBluetoothAdapter() ?: return
        runCatching {
            adapter.getProfileProxy(appContext, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile == BluetoothProfile.A2DP && proxy is BluetoothA2dp) {
                        a2dpProxy = proxy
                        checkAlreadyConnectedA2dp(proxy)
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                    if (profile == BluetoothProfile.A2DP) a2dpProxy = null
                }
            }, BluetoothProfile.A2DP)
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkAlreadyConnectedA2dp(proxy: BluetoothA2dp) {
        if (!hasConnectPermission() || !prefs.autoReconnect || prefs.favoriteAddress.isBlank()) return
        if (isConnectedOrConnecting() || manualDisconnect) return
        val connected = runCatching { proxy.connectedDevices }.getOrNull().orEmpty()
        val match = connected.firstOrNull { it.address.equals(prefs.favoriteAddress, ignoreCase = true) }
        if (match != null) {
            onExternalDeviceConnected(match, "A2DP activo")
        }
    }

    @Suppress("DEPRECATION")
    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }
}
