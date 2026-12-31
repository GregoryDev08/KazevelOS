package com.kazevel.air.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kazevel.air.KazevelAirApp
import com.kazevel.air.data.ConnectionState
import com.kazevel.air.data.PairedDeviceInfo
import com.kazevel.air.data.RadioApp
import com.kazevel.air.data.RadioStatus
import com.kazevel.air.data.SppClientManager
import com.kazevel.air.data.SppLogEntry
import com.kazevel.air.data.UserPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = (application as KazevelAirApp).preferencesRepository

    val connectionState: StateFlow<ConnectionState> = SppClientManager.connectionState
    val radioStatus: StateFlow<RadioStatus> = SppClientManager.status
    val apps: StateFlow<List<RadioApp>> = SppClientManager.apps
    val isLoadingApps: StateFlow<Boolean> = SppClientManager.isLoadingApps
    val logs: StateFlow<List<SppLogEntry>> = SppClientManager.logs
    val pairedDevices: StateFlow<List<PairedDeviceInfo>> = SppClientManager.pairedDevices
    val isBluetoothEnabled: StateFlow<Boolean> = SppClientManager.isBluetoothEnabled
    val hasBtPermissions: StateFlow<Boolean> = SppClientManager.hasBtPermissions

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences()
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredApps: StateFlow<List<RadioApp>> = combine(apps, _searchQuery) { list, query ->
        val q = query.trim().lowercase()
        if (q.isEmpty()) list
        else list.filter {
            it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _availableUpdate = MutableStateFlow<com.kazevel.air.data.RemoteUpdateInfo?>(null)
    val availableUpdate: StateFlow<com.kazevel.air.data.RemoteUpdateInfo?> = _availableUpdate.asStateFlow()

    init {
        viewModelScope.launch {
            SppClientManager.errorEvents.collect { msg ->
                _snackbarEvents.tryEmit(msg)
            }
        }
        viewModelScope.launch {
            _availableUpdate.value = com.kazevel.air.data.RemoteUpdateChecker.checkForUpdate(application)
        }
    }

    fun dismissUpdateBanner() {
        _availableUpdate.value = null
    }

    fun setBtAlarmEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBtAlarmEnabled(enabled)
            _snackbarEvents.tryEmit(
                if (enabled) "Alarma Bluetooth activada" else "Alarma Bluetooth desactivada"
            )
        }
    }

    fun setNavBarStyle(style: String) {
        viewModelScope.launch {
            prefsRepo.setNavBarStyle(style)
        }
    }

    fun setRadialActionsCsv(csv: String) {
        viewModelScope.launch {
            prefsRepo.setRadialActionsCsv(csv)
        }
    }

    fun setTrackAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setTrackAlertsEnabled(enabled)
            val p = preferences.value
            val shouldRun = enabled && p.trackingDeviceId.isNotBlank() && p.trackingPin.isNotBlank()
            com.kazevel.air.data.TrackingMonitor.syncSchedule(getApplication(), shouldRun)
        }
    }

    fun selectGarageCar(carId: String, syncRadio: Boolean = true) {
        viewModelScope.launch {
            prefsRepo.setSelectedGarageCar(carId)
            if (syncRadio && carId != com.kazevel.air.data.GarageRepository.CUSTOM_CAR_ID && SppClientManager.isConnected()) {
                SppClientManager.setRadioGarageCar(carId)
                _snackbarEvents.tryEmit("Vehículo actualizado en el garaje y en el radio")
            } else {
                _snackbarEvents.tryEmit("Vehículo activo actualizado en tu garaje")
            }
        }
    }

    fun importCustomCarPhoto(uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = com.kazevel.air.data.GarageRepository.saveCustomCarPhoto(getApplication(), uri)
            if (ok) {
                prefsRepo.bumpCustomCarPhotoVersion()
                prefsRepo.setSelectedGarageCar(com.kazevel.air.data.GarageRepository.CUSTOM_CAR_ID)
                _snackbarEvents.tryEmit("Foto de tu auto guardada en Mi Garaje")
            } else {
                _snackbarEvents.tryEmit("No se pudo cargar la imagen seleccionada")
            }
        }
    }

    fun setRadioScreenDim(dimPct: Int, brightPct: Int = -1) {
        if (SppClientManager.setRadioScreenDim(dimPct, brightPct)) {
            _snackbarEvents.tryEmit(if (dimPct == 0) "Filtro nocturno desactivado" else "Filtro nocturno al $dimPct%")
        } else {
            emitNotConnected()
        }
    }

    fun onTrackEventSeen(eventName: String, eventTs: String) {
        if (eventName.isBlank() || eventTs.isBlank()) return
        val prefs = preferences.value
        if (eventTs == prefs.lastTrackEventTs) return
        viewModelScope.launch {
            prefsRepo.setLastTrackEventTs(eventTs)
            val pretty = when {
                eventName.startsWith("GEOFENCE_MOVED:") ->
                    "Vehículo movido (${eventName.substringAfter(":")})"
                eventName == "IGNITION" -> "Radio / vehículo encendido"
                else -> eventName
            }
            prefsRepo.appendVehicleEvent("track", "Alerta de rastreo", "$pretty · $eventTs")
            if (prefs.trackAlertsEnabled) {
                com.kazevel.air.data.LocalAlertNotifier.show(getApplication(), "Alerta del vehículo", pretty, 4107)
            }
        }
    }

    fun recordFuelFill(usd: Float, liters: Float, odoKm: Int, fullTank: Boolean) {
        if (liters <= 0f) {
            _snackbarEvents.tryEmit("Ingresa una cantidad válida")
            return
        }
        val entry = com.kazevel.air.data.FuelFillEntry(
            fecha = com.kazevel.air.data.FuelIntelligence.currentDateKey(),
            mes = com.kazevel.air.data.FuelIntelligence.currentMonthKey(),
            dollars = usd.coerceAtLeast(0f),
            liters = liters,
            km = odoKm.coerceAtLeast(0),
            fullTank = fullTank,
            ts = System.currentTimeMillis()
        )
        viewModelScope.launch {
            prefsRepo.appendFuelFill(entry)
            val gal = liters / com.kazevel.air.data.FuelIntelligence.LITERS_PER_GALLON
            prefsRepo.appendVehicleEvent(
                "fuel",
                if (fullTank) "Tanque lleno registrado" else "Carga parcial registrada",
                String.format(java.util.Locale.US, "$%.2f · %.2f gal · %,d km", usd, gal, odoKm)
            )
        }
        if (SppClientManager.isConnected()) {
            SppClientManager.sendFuelFill(usd, liters, odoKm, fullTank)
            _snackbarEvents.tryEmit("Tanqueada guardada y enviada al radio")
        } else {
            _snackbarEvents.tryEmit("Tanqueada guardada localmente")
        }
        com.kazevel.air.widget.MyCarWidget.requestRefresh(getApplication())
    }

    fun clearVehicleEvents() {
        viewModelScope.launch { prefsRepo.clearVehicleEvents() }
    }

    fun sendLinkOrAddressToRadio(raw: String) {
        val clean = raw.trim()
        if (clean.isBlank()) return
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true) || clean.startsWith("geo:", true)) {
            openUrlOnRadio(clean)
        } else {
            sendSharedPlaceToRadio(com.kazevel.air.data.ParkingTracker.SharedPlace(null, null, clean))
        }
    }

    fun navigateInKazevelMap(queryOrLabel: String, lat: Double? = null, lon: Double? = null) {
        val clean = queryOrLabel.trim()
        if (clean.isBlank()) return
        if (SppClientManager.navigateInKazevelMap(clean, lat, lon)) {
            _snackbarEvents.tryEmit("Ruta enviada a Kazevel Navegador: $clean")
        } else emitNotConnected()
    }

    fun stopRadioNavigation() {
        if (SppClientManager.stopRadioNavigation()) {
            _snackbarEvents.tryEmit("Navegación detenida en el radio")
        } else emitNotConnected()
    }

    fun saveTrackingCredentials(deviceId: String, pin: String) {
        viewModelScope.launch {
            prefsRepo.setTrackingCredentials(deviceId, pin)
            val shouldRun = preferences.value.trackAlertsEnabled && deviceId.isNotBlank() && pin.isNotBlank()
            com.kazevel.air.data.TrackingMonitor.syncSchedule(getApplication(), shouldRun)
            _snackbarEvents.tryEmit("Credenciales de rastreo guardadas")
        }
    }

    fun setRadioTheme(style: String) {
        if (SppClientManager.setRadioTheme(style)) {
            _snackbarEvents.tryEmit("Tema cambiado en el radio")
        } else emitNotConnected()
    }

    fun setRadioThemeMode(mode: String) {
        if (SppClientManager.setRadioThemeMode(mode)) {
            _snackbarEvents.tryEmit("Modo día/noche actualizado")
        } else emitNotConnected()
    }

    fun sendRadioRecents() {
        if (!SppClientManager.sendRadioRecents()) emitNotConnected()
    }

    fun openUrlOnRadio(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        if (SppClientManager.openUrlOnRadio(clean)) {
            _snackbarEvents.tryEmit("Enlace enviado al radio")
        } else emitNotConnected()
    }

    fun updateVehicleFromPhone(odoKm: Long?, fuelLiters: Float?) {
        if (SppClientManager.sendVehicleUpdate(odoKm, fuelLiters)) {
            _snackbarEvents.tryEmit("Datos del vehículo enviados al radio")
        } else {
            emitNotConnected()
        }
    }

    fun requestBackupFromRadio() {
        if (SppClientManager.requestBackup()) {
            _snackbarEvents.tryEmit("Solicitando respaldo al radio…")
        } else {
            emitNotConnected()
        }
    }

    fun restoreBackupToRadio() {
        val json = preferences.value.backupJson
        if (json.isBlank()) {
            _snackbarEvents.tryEmit("No hay respaldo guardado aún")
            return
        }
        if (SppClientManager.restoreBackup(json)) {
            _snackbarEvents.tryEmit("Respaldo enviado al radio")
        } else {
            emitNotConnected()
        }
    }

    fun saveFavoriteContactsJson(json: String) {
        viewModelScope.launch {
            prefsRepo.setFavoriteContactsJson(json)
            if (SppClientManager.isConnected()) {
                SppClientManager.sendFavorites(json)
            }
            _snackbarEvents.tryEmit("Favoritos actualizados")
        }
    }

    fun sendClipboardToRadio(text: String, speak: Boolean) {
        if (text.isBlank()) return
        if (SppClientManager.sendClipboard(text, speak)) {
            _snackbarEvents.tryEmit(if (speak) "Enviado y leído en el radio" else "Texto enviado al radio")
        } else {
            emitNotConnected()
        }
    }

    val alarmTxState: StateFlow<com.kazevel.air.data.AlarmTxState> =
        com.kazevel.air.data.AlarmBleAdvertiser.txState

    val isFindPhoneRinging: StateFlow<Boolean> =
        com.kazevel.air.data.FindPhoneHelper.isRinging

    fun stopFindPhone() = com.kazevel.air.data.FindPhoneHelper.stop(getApplication())

    fun setBridgeNotifications(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBridgeNotifications(enabled) }
    }

    fun setBridgePrivacyMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBridgePrivacyMode(enabled) }
    }

    fun setBridgeAllowFindPhone(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBridgeAllowFindPhone(enabled) }
    }

    fun setBridgeAutoPark(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBridgeAutoPark(enabled) }
    }

    fun setBridgeAllowedApps(pkgs: Set<String>) {
        viewModelScope.launch { prefsRepo.setBridgeAllowedApps(pkgs) }
    }

    fun saveParkedHereNow() {
        val loc = com.kazevel.air.data.ParkingTracker.getBestLastLocation(getApplication())
        if (loc == null) {
            _snackbarEvents.tryEmit("Sin señal GPS o permiso de ubicación")
            return
        }
        viewModelScope.launch {
            prefsRepo.saveParkedLocation(loc.latitude, loc.longitude)
            _snackbarEvents.tryEmit("Ubicación del carro guardada")
        }
    }

    fun openParkedLocation() {
        val p = preferences.value
        if (!p.hasParkedLocation) {
            _snackbarEvents.tryEmit("No hay ubicación guardada")
            return
        }
        com.kazevel.air.data.ParkingTracker.openInMaps(getApplication(), p.parkedLat, p.parkedLon)
    }

    fun sendSharedPlaceToRadio(place: com.kazevel.air.data.ParkingTracker.SharedPlace) {
        val isRawUrl = place.lat == null && place.lon == null &&
            (place.label.startsWith("http://", true) || place.label.startsWith("https://", true))
        val ok = if (isRawUrl) SppClientManager.openUrlOnRadio(place.label)
        else SppClientManager.sendSharedPlace(place)
        if (ok) {
            _snackbarEvents.tryEmit(if (isRawUrl) "Enlace enviado al radio" else "Destino enviado al radio: ${place.label}")
        } else {
            _snackbarEvents.tryEmit("Conéctate al radio Bluetooth para enviar el destino")
        }
    }

    fun sendAlarm(action: com.kazevel.air.data.AlarmAction) = SppClientManager.sendAlarm(action)

    fun saveAlarmAutomation(
        proximityEnabled: Boolean? = null,
        proximityIntervalSec: Int? = null,
        shakeEnabled: Boolean? = null,
        shakeSensitivity: Int? = null,
        shakeCooldownSec: Int? = null,
        shakeScreenOnOnly: Boolean? = null,
        disconnectReminder: Boolean? = null,
        disconnectDelaySec: Int? = null,
        pauseWhileDriving: Boolean? = null,
        biometricLock: Boolean? = null
    ) {
        viewModelScope.launch {
            prefsRepo.setAlarmAutomation(
                proximityEnabled = proximityEnabled,
                proximityIntervalSec = proximityIntervalSec,
                shakeEnabled = shakeEnabled,
                shakeSensitivity = shakeSensitivity,
                shakeCooldownSec = shakeCooldownSec,
                shakeScreenOnOnly = shakeScreenOnOnly,
                disconnectReminder = disconnectReminder,
                disconnectDelaySec = disconnectDelaySec,
                pauseWhileDriving = pauseWhileDriving,
                biometricLock = biometricLock
            )
        }
    }

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun startAlarmStudyHold() = SppClientManager.startAlarmStudyHold()

    fun stopAlarmStudyHold() = SppClientManager.stopAlarmStudyHold()

    fun generatedAlarmAuthCode(): String =
        com.kazevel.air.data.AlarmIdentity.generateForDevice(getApplication())

    fun saveAlarm(auth: String, burst: Int, commands: Map<String, Int>, remote: Boolean) {
        viewModelScope.launch { prefsRepo.setAlarmSettings(auth, burst, commands, remote) }
    }

    fun onResumeCheck() {
        SppClientManager.updateBluetoothEnvironment()
        SppClientManager.maybeAutoConnect("App en primer plano")
        viewModelScope.launch {
            com.kazevel.air.data.TrackingMonitor.checkOnce(getApplication())
        }
    }

    fun refreshEnvironment() {
        SppClientManager.updateBluetoothEnvironment()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFavoriteDevice(device: PairedDeviceInfo) {
        viewModelScope.launch {
            prefsRepo.setFavoriteDevice(device.address, device.name)
            SppClientManager.refreshPairedDevices()
            _snackbarEvents.tryEmit("${device.name} guardado como Mi Auto")
        }
    }

    fun clearFavoriteDevice() {
        viewModelScope.launch {
            prefsRepo.clearFavoriteDevice()
            SppClientManager.refreshPairedDevices()
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoReconnect(enabled)
            if (enabled) SppClientManager.maybeAutoConnect("Auto-reconexión activada")
        }
    }

    fun setInterceptHardwareVolume(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setInterceptHardwareVolume(enabled)
        }
    }

    fun setVolumeStep(step: Int) {
        viewModelScope.launch {
            prefsRepo.setVolumeStep(step)
        }
    }

    fun connectFavoriteOrFirst() {
        val pref = preferences.value
        if (pref.favoriteAddress.isNotBlank()) {
            SppClientManager.connect(
                address = pref.favoriteAddress,
                displayName = pref.favoriteName.ifBlank { pref.favoriteAddress }
            )
            return
        }
        val first = pairedDevices.value.firstOrNull()
        if (first != null) {
            setFavoriteDevice(first)
            SppClientManager.connect(first.address, first.name)
        } else {
            _snackbarEvents.tryEmit("Selecciona un dispositivo emparejado en Conexión")
        }
    }

    fun connectTo(device: PairedDeviceInfo) {
        viewModelScope.launch {
            prefsRepo.setFavoriteDevice(device.address, device.name)
            SppClientManager.connect(device.address, device.name)
        }
    }

    fun disconnect() {
        SppClientManager.disconnect()
    }

    fun toggleConnection() {
        if (SppClientManager.isConnectedOrConnecting() || connectionState.value is ConnectionState.Reconnecting) {
            disconnect()
        } else {
            connectFavoriteOrFirst()
        }
    }

    // --- Comandos con feedback ---

    fun volumeUp() {
        if (!SppClientManager.volumeUp(preferences.value.volumeStep)) {
            emitNotConnected()
        }
    }

    fun volumeDown() {
        if (!SppClientManager.volumeDown(preferences.value.volumeStep)) {
            emitNotConnected()
        }
    }

    fun setVolume(value: Int) {
        if (!SppClientManager.setVolume(value)) {
            emitNotConnected()
        }
    }

    fun toggleMute() {
        if (!SppClientManager.toggleMute()) {
            emitNotConnected()
        }
    }

    fun toggleAmp() {
        if (!SppClientManager.toggleAmp()) {
            emitNotConnected()
        }
    }

    fun triggerLoudness() {
        if (SppClientManager.triggerLoudness()) {
            emitMessage("Loudness activado en DSP")
        } else {
            emitNotConnected()
        }
    }

    fun openEqualizer() {
        if (!SppClientManager.openEqualizer()) {
            emitNotConnected()
        }
    }

    fun playPause() {
        if (!SppClientManager.playPause()) emitNotConnected()
    }

    fun nextTrack() {
        if (!SppClientManager.next()) emitNotConnected()
    }

    fun prevTrack() {
        if (!SppClientManager.prev()) emitNotConnected()
    }

    fun selectSource(source: String) {
        if (!SppClientManager.setSource(source)) emitNotConnected()
    }

    fun switchSourceAB() {
        if (!SppClientManager.switchSource()) emitNotConnected()
    }

    fun radioStep(dir: Int) {
        if (!SppClientManager.radioStep(dir)) emitNotConnected()
    }

    fun radioSeek(dir: Int) {
        if (!SppClientManager.radioSeek(dir)) emitNotConnected()
    }

    fun tuneRadioInput(rawInput: String) {
        val cleaned = rawInput.trim().replace(",", ".")
        val number = cleaned.toDoubleOrNull()
        if (number == null || number <= 0.0) {
            _snackbarEvents.tryEmit("Frecuencia inválida. Ej: 98.3 o 720")
            return
        }
        // Si es <= 200 asumimos FM en MHz (ej. 98.3 -> 98300 kHz).
        // Si es > 200 asumimos kHz directamente (ej. 720 o 98300).
        val khz = if (number <= 200.0) (number * 1000.0).toInt() else number.toInt()
        if (!SppClientManager.radioSetFreq(khz)) {
            emitNotConnected()
        } else {
            _snackbarEvents.tryEmit("Sintonizando $cleaned…")
        }
    }

    fun launchSlot(slot: String, label: String) {
        if (SppClientManager.launchSlot(slot)) {
            _snackbarEvents.tryEmit("Abriendo $label en la radio…")
        } else {
            emitNotConnected()
        }
    }

    fun launchApp(app: RadioApp) {
        if (SppClientManager.launchPackage(app.pkg)) {
            _snackbarEvents.tryEmit("Abriendo ${app.label} en la radio…")
        } else {
            emitNotConnected()
        }
    }

    fun goHome() {
        if (SppClientManager.home()) {
            _snackbarEvents.tryEmit("Volviendo a Kazevel OS…")
        } else {
            emitNotConnected()
        }
    }

    fun requestApps() {
        if (!SppClientManager.requestApps()) {
            emitNotConnected()
        }
    }

    fun requestStatus() {
        if (!SppClientManager.requestStatus()) {
            emitNotConnected()
        }
    }

    fun sendManualCommand(text: String) {
        if (text.isBlank()) return
        if (!SppClientManager.sendRaw(text)) {
            emitNotConnected()
        }
    }

    fun clearLogs() {
        SppClientManager.clearLogs()
    }

    private fun emitNotConnected() {
        _snackbarEvents.tryEmit("No conectado al radio")
    }
}
