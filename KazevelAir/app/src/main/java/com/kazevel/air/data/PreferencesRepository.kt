package com.kazevel.air.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kazevel_air_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val FAVORITE_ADDRESS = stringPreferencesKey("favorite_address")
        val FAVORITE_NAME = stringPreferencesKey("favorite_name")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val INTERCEPT_HW_VOLUME = booleanPreferencesKey("intercept_hw_volume")
        val VOLUME_STEP = intPreferencesKey("volume_step")
        val BT_ALARM_ENABLED = booleanPreferencesKey("bt_alarm_enabled")
        val ALARM_AUTH = stringPreferencesKey("alarm_auth_hex")
        val ALARM_BURST = intPreferencesKey("alarm_burst_ms")
        val ALARM_REMOTE = booleanPreferencesKey("alarm_from_radio")
        val ALARM_PROX_ENABLED = booleanPreferencesKey("alarm_prox_enabled")
        val ALARM_PROX_INTERVAL_SEC = intPreferencesKey("alarm_prox_interval_sec")
        val ALARM_SHAKE_ENABLED = booleanPreferencesKey("alarm_shake_enabled")
        val ALARM_SHAKE_SENS = intPreferencesKey("alarm_shake_sens")
        val ALARM_SHAKE_COOLDOWN_SEC = intPreferencesKey("alarm_shake_cooldown_sec")
        val ALARM_SHAKE_SCREEN_ONLY = booleanPreferencesKey("alarm_shake_screen_only")
        val ALARM_DISCONNECT_REMINDER = booleanPreferencesKey("alarm_disconnect_reminder")
        val ALARM_DISCONNECT_DELAY_SEC = intPreferencesKey("alarm_disconnect_delay_sec")
        val ALARM_PAUSE_DRIVING = booleanPreferencesKey("alarm_pause_driving")
        val ALARM_BIOMETRIC = booleanPreferencesKey("alarm_biometric")
        fun command(name: String) = intPreferencesKey("alarm_command_" + name)
        val BRIDGE_NOTIFS = booleanPreferencesKey("bridge_notifs")
        val BRIDGE_PRIVACY = booleanPreferencesKey("bridge_privacy")
        val BRIDGE_FIND_PHONE = booleanPreferencesKey("bridge_find_phone")
        val BRIDGE_ALLOWED_APPS = stringSetPreferencesKey("bridge_allowed_apps")
        val BRIDGE_AUTO_PARK = booleanPreferencesKey("bridge_auto_park")
        val PARKED_LAT = doublePreferencesKey("parked_lat")
        val PARKED_LON = doublePreferencesKey("parked_lon")
        val PARKED_TIME = longPreferencesKey("parked_time_ms")
        val FAVORITE_CONTACTS = stringPreferencesKey("favorite_contacts_json")
        val BACKUP_JSON = stringPreferencesKey("backup_json")
        val BACKUP_TIME = longPreferencesKey("backup_time_ms")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            UserPreferences(
                favoriteAddress = prefs[Keys.FAVORITE_ADDRESS].orEmpty(),
                favoriteName = prefs[Keys.FAVORITE_NAME].orEmpty(),
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                interceptHardwareVolume = prefs[Keys.INTERCEPT_HW_VOLUME] ?: true,
                volumeStep = (prefs[Keys.VOLUME_STEP] ?: 1).coerceIn(1, 5),
                btAlarmEnabled = prefs[Keys.BT_ALARM_ENABLED] ?: false,
                alarmAuthCodeHex = prefs[Keys.ALARM_AUTH].orEmpty(),
                alarmBurstMs = (prefs[Keys.ALARM_BURST] ?: 350).coerceIn(300, 5000),
                alarmFromRadio = prefs[Keys.ALARM_REMOTE] ?: true,
                alarmCommands = AlarmAction.defaults.mapValues { (name, default) -> prefs[Keys.command(name)] ?: default },
                alarmProximityEnabled = prefs[Keys.ALARM_PROX_ENABLED] ?: false,
                alarmProximityIntervalSec = (prefs[Keys.ALARM_PROX_INTERVAL_SEC] ?: 2).coerceIn(1, 5),
                alarmShakeEnabled = prefs[Keys.ALARM_SHAKE_ENABLED] ?: false,
                alarmShakeSensitivity = (prefs[Keys.ALARM_SHAKE_SENS] ?: 1).coerceIn(0, 2),
                alarmShakeCooldownSec = (prefs[Keys.ALARM_SHAKE_COOLDOWN_SEC] ?: 3).coerceIn(2, 10),
                alarmShakeScreenOnOnly = prefs[Keys.ALARM_SHAKE_SCREEN_ONLY] ?: true,
                alarmDisconnectReminder = prefs[Keys.ALARM_DISCONNECT_REMINDER] ?: true,
                alarmDisconnectDelaySec = (prefs[Keys.ALARM_DISCONNECT_DELAY_SEC] ?: 60).coerceIn(30, 180),
                alarmPauseWhileDriving = prefs[Keys.ALARM_PAUSE_DRIVING] ?: true,
                alarmBiometricLock = prefs[Keys.ALARM_BIOMETRIC] ?: false,
                bridgeNotifications = prefs[Keys.BRIDGE_NOTIFS] ?: true,
                bridgePrivacyMode = prefs[Keys.BRIDGE_PRIVACY] ?: false,
                bridgeAllowFindPhone = prefs[Keys.BRIDGE_FIND_PHONE] ?: true,
                bridgeAllowedApps = prefs[Keys.BRIDGE_ALLOWED_APPS] ?: PhoneNotificationListener.DEFAULT_ALLOWED_PKGS,
                bridgeAutoPark = prefs[Keys.BRIDGE_AUTO_PARK] ?: true,
                parkedLat = prefs[Keys.PARKED_LAT] ?: Double.NaN,
                parkedLon = prefs[Keys.PARKED_LON] ?: Double.NaN,
                parkedTimeMs = prefs[Keys.PARKED_TIME] ?: 0L,
                favoriteContactsJson = prefs[Keys.FAVORITE_CONTACTS].orEmpty().ifBlank { "[]" },
                backupJson = prefs[Keys.BACKUP_JSON].orEmpty(),
                backupTimeMs = prefs[Keys.BACKUP_TIME] ?: 0L
            )
        }

    suspend fun setFavoriteDevice(address: String, name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FAVORITE_ADDRESS] = address
            prefs[Keys.FAVORITE_NAME] = name
        }
    }

    suspend fun clearFavoriteDevice() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.FAVORITE_ADDRESS)
            prefs.remove(Keys.FAVORITE_NAME)
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }

    suspend fun setInterceptHardwareVolume(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.INTERCEPT_HW_VOLUME] = enabled
        }
    }

    suspend fun setVolumeStep(step: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VOLUME_STEP] = step.coerceIn(1, 5)
        }
    }
    suspend fun ensureAlarmAuthCode(generatedHex: String) {
        if (!generatedHex.matches(Regex("[0-9a-fA-F]{10}"))) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ALARM_AUTH].orEmpty()
            if (!current.matches(Regex("[0-9a-fA-F]{10}"))) {
                prefs[Keys.ALARM_AUTH] = generatedHex.uppercase()
            }
        }
    }

    suspend fun setAlarmSettings(auth: String, burst: Int, commands: Map<String, Int>, fromRadio: Boolean) {
        require(auth.isEmpty() || auth.matches(Regex("[0-9a-fA-F]{10}")))
        require(burst in 300..5000)
        require(commands.all { (key, value) -> key in AlarmAction.defaults && value in 0..255 })
        context.dataStore.edit { prefs ->
            prefs[Keys.ALARM_AUTH] = auth.uppercase()
            prefs[Keys.ALARM_BURST] = burst
            prefs[Keys.ALARM_REMOTE] = fromRadio
            commands.forEach { (name, value) -> prefs[Keys.command(name)] = value }
        }
    }

    suspend fun setBridgeNotifications(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIDGE_NOTIFS] = enabled }
    }

    suspend fun setBridgePrivacyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIDGE_PRIVACY] = enabled }
    }

    suspend fun setBridgeAllowFindPhone(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIDGE_FIND_PHONE] = enabled }
    }

    suspend fun setBridgeAllowedApps(pkgs: Set<String>) {
        context.dataStore.edit { it[Keys.BRIDGE_ALLOWED_APPS] = pkgs }
    }

    suspend fun setBridgeAutoPark(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIDGE_AUTO_PARK] = enabled }
    }

    suspend fun saveParkedLocation(lat: Double, lon: Double, timeMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit {
            it[Keys.PARKED_LAT] = lat
            it[Keys.PARKED_LON] = lon
            it[Keys.PARKED_TIME] = timeMs
        }
    }

    suspend fun clearParkedLocation() {
        context.dataStore.edit {
            it.remove(Keys.PARKED_LAT)
            it.remove(Keys.PARKED_LON)
            it.remove(Keys.PARKED_TIME)
        }
    }

    suspend fun setBtAlarmEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BT_ALARM_ENABLED] = enabled }
    }

    suspend fun setAlarmAutomation(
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
        context.dataStore.edit { prefs ->
            proximityEnabled?.let { prefs[Keys.ALARM_PROX_ENABLED] = it }
            proximityIntervalSec?.let { prefs[Keys.ALARM_PROX_INTERVAL_SEC] = it.coerceIn(1, 5) }
            shakeEnabled?.let { prefs[Keys.ALARM_SHAKE_ENABLED] = it }
            shakeSensitivity?.let { prefs[Keys.ALARM_SHAKE_SENS] = it.coerceIn(0, 2) }
            shakeCooldownSec?.let { prefs[Keys.ALARM_SHAKE_COOLDOWN_SEC] = it.coerceIn(2, 10) }
            shakeScreenOnOnly?.let { prefs[Keys.ALARM_SHAKE_SCREEN_ONLY] = it }
            disconnectReminder?.let { prefs[Keys.ALARM_DISCONNECT_REMINDER] = it }
            disconnectDelaySec?.let { prefs[Keys.ALARM_DISCONNECT_DELAY_SEC] = it.coerceIn(30, 180) }
            pauseWhileDriving?.let { prefs[Keys.ALARM_PAUSE_DRIVING] = it }
            biometricLock?.let { prefs[Keys.ALARM_BIOMETRIC] = it }
        }
    }

    suspend fun setFavoriteContactsJson(json: String) {
        context.dataStore.edit { it[Keys.FAVORITE_CONTACTS] = json.ifBlank { "[]" } }
    }

    suspend fun saveBackupData(json: String, timeMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit {
            it[Keys.BACKUP_JSON] = json
            it[Keys.BACKUP_TIME] = timeMs
        }
    }
}
