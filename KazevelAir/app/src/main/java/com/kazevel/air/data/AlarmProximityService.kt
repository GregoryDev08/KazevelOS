package com.kazevel.air.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.kazevel.air.MainActivity
import com.kazevel.air.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Servicio en primer plano ultraligero para la automatización local de la alarma BLE:
 *  - Aproximación (0xE0): emite presencia periódica (intervalo configurable 1–5 s).
 *  - Agitación (0xD0): detecta sacudida doble con acelerómetro + cooldown + filtro pantalla encendida.
 *  - Pausa manual (desde la notificación) y pausa automática si Kazevel OS reporta velocidad > 5 km/h.
 */
class AlarmProximityService : Service(), SensorEventListener {

    companion object {
        private const val CHANNEL_ID = "kazevel_alarm_auto"
        private const val NOTIF_ID = 4201
        private const val ACTION_TOGGLE_PAUSE = "com.kazevel.air.action.TOGGLE_ALARM_AUTO_PAUSE"
        private const val ACTION_STOP = "com.kazevel.air.action.STOP_ALARM_AUTO"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var sensorRegistered = false

    private var firstPeakAtMs = 0L

    private val proximityTick = object : Runnable {
        override fun run() {
            val prefs = AlarmAutomationState.latestPrefs
            if (!AlarmAutomationState.shouldRunService(prefs)) {
                stopSelf()
                return
            }
            if (prefs.alarmProximityEnabled &&
                AlarmAutomationState.canTransmitAutomation() &&
                !AlarmBleAdvertiser.isBusy
            ) {
                val cmd = prefs.alarmCommands[AlarmAction.AUTO.wire] ?: AlarmAction.AUTO.defaultByte
                AlarmBleAdvertiser.send(
                    context = applicationContext,
                    auth = prefs.alarmAuthCodeHex,
                    command = cmd,
                    durationMs = 300,
                    label = AlarmAction.AUTO.label,
                    silent = true
                ) { _, _ -> }
            }
            val delayMs = (prefs.alarmProximityIntervalSec.coerceIn(1, 5)) * 1000L
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        AlarmAutomationState.setServiceRunning(true)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        createChannel()
        startForegroundCompat(buildNotification())

        serviceScope.launch {
            combine(
                AlarmAutomationState.manualPaused,
                AlarmAutomationState.drivingPaused
            ) { _, _ -> Unit }.collect {
                updateNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PAUSE -> {
                AlarmAutomationState.toggleManualPause()
                updateNotification()
                return START_STICKY
            }
            ACTION_STOP -> {
                AlarmAutomationState.setManualPaused(true)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val prefs = AlarmAutomationState.latestPrefs
        if (!AlarmAutomationState.shouldRunService(prefs)) {
            stopSelf()
            return START_NOT_STICKY
        }

        syncSensor(prefs.alarmShakeEnabled)
        handler.removeCallbacks(proximityTick)
        if (prefs.alarmProximityEnabled) {
            handler.post(proximityTick)
        }
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        syncSensor(false)
        serviceScope.cancel()
        AlarmAutomationState.setServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun syncSensor(enable: Boolean) {
        val sm = sensorManager ?: return
        val acc = accelerometer ?: return
        if (enable && !sensorRegistered) {
            sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME)
            sensorRegistered = true
        } else if (!enable && sensorRegistered) {
            sm.unregisterListener(this)
            sensorRegistered = false
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val prefs = AlarmAutomationState.latestPrefs
        if (!prefs.btAlarmEnabled || !prefs.alarmShakeEnabled) return
        if (!AlarmAutomationState.canTransmitAutomation()) return
        if (prefs.alarmShakeScreenOnOnly && !isScreenInteractive()) return

        val gx = event.values[0] / SensorManager.GRAVITY_EARTH
        val gy = event.values[1] / SensorManager.GRAVITY_EARTH
        val gz = event.values[2] / SensorManager.GRAVITY_EARTH
        val gForceDelta = abs(sqrt((gx * gx + gy * gy + gz * gz).toDouble()) - 1.0)

        val threshold = when (prefs.alarmShakeSensitivity) {
            0 -> 2.35 // Baja (requiere sacudida fuerte)
            2 -> 1.35 // Alta
            else -> 1.80 // Media
        }
        if (gForceDelta < threshold) return

        val now = SystemClock.elapsedRealtime()
        val cooldownMs = prefs.alarmShakeCooldownSec.coerceIn(2, 10) * 1000L
        if (now - AlarmAutomationState.lastShakeTriggerElapsedMs < cooldownMs) return

        // Confirmación de doble pico (450 ms) para evitar falsos disparos por un golpe suelto
        if (firstPeakAtMs == 0L || now - firstPeakAtMs > 450L) {
            firstPeakAtMs = now
            return
        }
        if (now - firstPeakAtMs < 90L) return

        firstPeakAtMs = 0L
        AlarmAutomationState.markShakeTriggered()
        vibrateShort()
        val cmd = prefs.alarmCommands[AlarmAction.SHAKE.wire] ?: AlarmAction.SHAKE.defaultByte
        AlarmBleAdvertiser.send(
            context = applicationContext,
            auth = prefs.alarmAuthCodeHex,
            command = cmd,
            durationMs = prefs.alarmBurstMs,
            label = AlarmAction.SHAKE.label
        ) { _, _ -> }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    @Suppress("DEPRECATION")
    private fun vibrateShort() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    v?.vibrate(60L)
                }
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Alarma automática (BLE)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Servicio en segundo plano para aproximación y agitación de la alarma."
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else 0
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val prefs = AlarmAutomationState.latestPrefs
        val pausedManual = AlarmAutomationState.manualPaused.value
        val pausedDriving = AlarmAutomationState.drivingPaused.value

        val modes = buildList {
            if (prefs.alarmProximityEnabled) add("Aproximación (${prefs.alarmProximityIntervalSec}s)")
            if (prefs.alarmShakeEnabled) add("Agitación")
        }.joinToString(" · ").ifEmpty { "En espera" }

        val text = when {
            pausedDriving -> "Pausada en movimiento (${AlarmAutomationState.lastSpeedKmh} km/h)"
            pausedManual -> "En pausa · $modes"
            else -> "Activa · $modes"
        }

        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pausePi = PendingIntent.getService(
            this, 1, Intent(this, AlarmProximityService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 2, Intent(this, AlarmProximityService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_lock)
            .setContentTitle("Kazevel Air · Alarma inteligente")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(0, if (pausedManual) "Reanudar" else "Pausar", pausePi)
            .addAction(0, "Detener", stopPi)
            .build()
    }
}
