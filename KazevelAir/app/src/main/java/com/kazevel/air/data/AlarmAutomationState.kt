package com.kazevel.air.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Estado compartido para la automatización local de la alarma BLE:
 *   - Aproximación (0xE0) y Agitación (0xD0)
 *   - Pausa manual o automática al ir conduciendo (velocidad > 5 km/h desde Kazevel OS)
 *   - Marca temporal de la última orden "Cerrar" para el recordatorio al desconectarse del radio
 */
object AlarmAutomationState {
    private val _manualPaused = MutableStateFlow(false)
    val manualPaused: StateFlow<Boolean> = _manualPaused.asStateFlow()

    private val _drivingPaused = MutableStateFlow(false)
    val drivingPaused: StateFlow<Boolean> = _drivingPaused.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    @Volatile
    var lastSpeedKmh: Int = 0
        private set

    @Volatile
    var lastLockSentAtMs: Long = 0L
        private set

    @Volatile
    var lastShakeTriggerElapsedMs: Long = 0L
        private set

    @Volatile
    var latestPrefs: UserPreferences = UserPreferences()

    fun setManualPaused(paused: Boolean) {
        _manualPaused.value = paused
    }

    fun toggleManualPause(): Boolean {
        val next = !_manualPaused.value
        _manualPaused.value = next
        return next
    }

    fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun onLockCommandSent() {
        lastLockSentAtMs = System.currentTimeMillis()
    }

    fun onSpeedUpdate(speedKmh: Int) {
        lastSpeedKmh = speedKmh.coerceAtLeast(0)
        val shouldPause = latestPrefs.alarmPauseWhileDriving && lastSpeedKmh > 5
        _drivingPaused.value = shouldPause
    }

    fun resetDrivingState() {
        lastSpeedKmh = 0
        _drivingPaused.value = false
    }

    fun canTransmitAutomation(): Boolean = !_manualPaused.value && !_drivingPaused.value

    fun markShakeTriggered() {
        lastShakeTriggerElapsedMs = SystemClock.elapsedRealtime()
    }

    fun shouldRunService(prefs: UserPreferences): Boolean =
        prefs.btAlarmEnabled &&
            prefs.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}")) &&
            (prefs.alarmProximityEnabled || prefs.alarmShakeEnabled)

    fun syncService(context: Context, prefs: UserPreferences) {
        latestPrefs = prefs
        val shouldRun = shouldRunService(prefs)
        val intent = Intent(context, AlarmProximityService::class.java)
        try {
            if (shouldRun) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else if (_serviceRunning.value) {
                context.stopService(intent)
            }
        } catch (_: Exception) {
            // Android 12+ puede bloquear startForegroundService si la app está restringida en segundo plano
        }
    }
}
