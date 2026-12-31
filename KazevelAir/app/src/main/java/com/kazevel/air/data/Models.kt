package com.kazevel.air.data

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val deviceName: String) : ConnectionState
    data class Connected(val deviceName: String, val address: String) : ConnectionState
    data class Reconnecting(
        val deviceName: String,
        val attempt: Int,
        val nextRetrySec: Int
    ) : ConnectionState
    data class Error(val message: String) : ConnectionState
}

data class RadioStatus(
    val vol: Int = 0,
    val maxVol: Int = 40,
    val muted: Boolean = false,
    val mcu: Boolean = false,
    val ampOn: Boolean = false,
    val source: String = "bt",
    val sourceLabel: String = "Sin fuente",
    val playing: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val radio: String = "",
    val vehicle: String = "",
    val garageCarId: String = "kazevel_default",
    val odoKm: Long = 0L,
    val fuelLiters: Float = 0f,
    val tankCapacity: Float = 45f,
    val tripKm: Float = 0f,
    val rangeKm: Int = 0,
    val fuelKmPerL: Float = 0f,
    val fuelConfidence: Int = 0,
    val fuelTrend: String = "",
    val obdConnected: Boolean = false,
    val obdRpm: Int = 0,
    val obdCoolantC: Int = -999,
    val obdVoltageV: Float = -1f,
    val obdLoadPct: Int = -1,
    val obdDtcCount: Int = 0,
    val themeStyle: String = "",
    val themeMode: String = "auto",
    val radioDeviceId: String = "",
    val radioLat: Double = Double.NaN,
    val radioLon: Double = Double.NaN,
    val navActive: Boolean = false,
    val navDest: String = "",
    val navStep: String = "",
    val navEta: String = "",
    val navSummary: String = "",
    val navDestLat: Double = Double.NaN,
    val navDestLon: Double = Double.NaN,
    val version: String = "",
    val speedKmh: Int = 0,
    val hasReceivedStatus: Boolean = false
)

data class RadioApp(
    val pkg: String,
    val label: String
)

data class PairedDeviceInfo(
    val name: String,
    val address: String,
    val isFavorite: Boolean = false
)

enum class LogDirection { TX, RX, SYS }

data class SppLogEntry(
    val id: Long,
    val timestamp: String,
    val direction: LogDirection,
    val text: String
)

data class UserPreferences(
    val favoriteAddress: String = "",
    val favoriteName: String = "",
    val autoReconnect: Boolean = true,
    val interceptHardwareVolume: Boolean = true,
    val volumeStep: Int = 1,
    val btAlarmEnabled: Boolean = false,
    val alarmAuthCodeHex: String = "",
    val alarmBurstMs: Int = 350,
    val alarmFromRadio: Boolean = true,
    val alarmCommands: Map<String, Int> = AlarmAction.defaults,
    // Automatización y seguridad de la alarma BLE (todas opcionales / seguras por defecto)
    val alarmProximityEnabled: Boolean = false,
    val alarmProximityIntervalSec: Int = 2,
    val alarmShakeEnabled: Boolean = false,
    val alarmShakeSensitivity: Int = 1, // 0 = baja, 1 = media, 2 = alta
    val alarmShakeCooldownSec: Int = 3,
    val alarmShakeScreenOnOnly: Boolean = true,
    val alarmDisconnectReminder: Boolean = true,
    val alarmDisconnectDelaySec: Int = 60,
    val alarmPauseWhileDriving: Boolean = true,
    val alarmBiometricLock: Boolean = false,
    // Puente Celular <-> Radio
    val bridgeNotifications: Boolean = true,
    val bridgePrivacyMode: Boolean = false,
    val bridgeAllowFindPhone: Boolean = true,
    val bridgeAllowedApps: Set<String> = PhoneNotificationListener.DEFAULT_ALLOWED_PKGS,
    val bridgeAutoPark: Boolean = true,
    val parkedLat: Double = Double.NaN,
    val parkedLon: Double = Double.NaN,
    val parkedTimeMs: Long = 0L,
    val favoriteContactsJson: String = "[]",
    val backupJson: String = "",
    val backupTimeMs: Long = 0L,
    // Kazevel Air v2.0: estilo de barra inferior y viajes/rastreo
    val navBarStyle: String = "island_radial",
    val radialActionsCsv: String = "",
    val recentTripsJson: String = "[]",
    val fuelLogJson: String = "[]",
    val vehicleEventsJson: String = "[]",
    val bestDragRunsJson: String = "[]",
    val trackAlertsEnabled: Boolean = true,
    val lastTrackEventTs: String = "",
    val trackingDeviceId: String = "",
    val trackingPin: String = "",
    val selectedGarageCarId: String = "",
    val customCarPhotoVersion: Long = 0L
) {
    val hasParkedLocation: Boolean
        get() = !parkedLat.isNaN() && !parkedLon.isNaN() && parkedTimeMs > 0L
    val hasBackup: Boolean
        get() = backupJson.isNotBlank() && backupTimeMs > 0L
}

data class FavoriteContact(
    val name: String,
    val number: String
)

/**
 * Confirmación LOCAL de que la ráfaga BLE se transmitió (o no) desde este teléfono.
 * El módulo de la alarma no envía ningún ACK real (protocolo connectionless, ver AlarmBleAdvertiser);
 * [ok] = true solo significa "Android reportó éxito al emitir la ráfaga + reset", nunca que la puerta
 * realmente se bloqueó/desbloqueó. Se serializa y se envía por SPP a KazevelLauncher como
 * {"type":"alarm_ack", "action":..., "ok":..., "reason":..., "alarmReady":...}.
 */
data class AlarmAck(
    val action: String,
    val ok: Boolean,
    val reason: String,
    val alarmReady: Boolean
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("type", "alarm_ack")
        .put("action", action)
        .put("ok", ok)
        .put("reason", reason)
        .put("alarmReady", alarmReady)
}

/**
 * Estado de disponibilidad de la alarma BLE (permisos + Bluetooth + código configurado + toggle remoto),
 * publicado proactivamente a KazevelLauncher como {"type":"alarm_ready", "alarmReady":..., "reason":...}.
 */
data class AlarmReadyEvent(
    val alarmReady: Boolean,
    val reason: String = ""
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("type", "alarm_ready")
        .put("alarmReady", alarmReady)
        .put("reason", reason)
}

