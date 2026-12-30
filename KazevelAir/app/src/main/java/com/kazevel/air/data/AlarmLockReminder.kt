package com.kazevel.air.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kazevel.air.MainActivity
import com.kazevel.air.R

/**
 * Recordatorio inteligente "¿Cerraste tu carro?":
 * Al desconectarse del radio Bluetooth favorito, agenda una verificación tras alarmDisconnectDelaySec
 * (por defecto 60 s). Si durante ese lapso el usuario NO pulsó "Cerrar", muestra una notificación
 * con botón rápido "Cerrar puertas" que emite directamente la ráfaga BLE de bloqueo.
 */
object AlarmLockReminder {
    private const val CHANNEL_ID = "kazevel_alarm_reminder"
    private const val NOTIF_ID = 4202
    private const val REQ_CHECK = 4203
    private const val REQ_LOCK = 4204
    const val ACTION_CHECK_LOCK = "com.kazevel.air.action.CHECK_LOCK_REMINDER"
    const val ACTION_LOCK_NOW = "com.kazevel.air.action.LOCK_NOW_FROM_NOTIF"
    const val EXTRA_DISCONNECT_AT = "disconnect_at_ms"

    fun onRadioDisconnected(context: Context, prefs: UserPreferences) {
        if (!prefs.btAlarmEnabled || !prefs.alarmDisconnectReminder) return
        if (!prefs.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) return

        val disconnectAt = System.currentTimeMillis()
        val delayMs = prefs.alarmDisconnectDelaySec.coerceIn(30, 180) * 1000L
        val intent = Intent(context, AlarmReminderReceiver::class.java)
            .setAction(ACTION_CHECK_LOCK)
            .putExtra(EXTRA_DISCONNECT_AT, disconnectAt)
        val pi = PendingIntent.getBroadcast(
            context, REQ_CHECK, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, disconnectAt + delayMs, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, disconnectAt + delayMs, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val intent = Intent(context, AlarmReminderReceiver::class.java).setAction(ACTION_CHECK_LOCK)
        val pi = PendingIntent.getBroadcast(
            context, REQ_CHECK, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.cancel(pi)
            pi.cancel()
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIF_ID)
    }

    internal fun showReminderNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Recordatorio de cierre",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avisa si te desconectaste del radio sin cerrar las puertas."
            }
            nm.createNotificationChannel(ch)
        }

        val openPi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val lockPi = PendingIntent.getBroadcast(
            context,
            REQ_LOCK,
            Intent(context, AlarmReminderReceiver::class.java).setAction(ACTION_LOCK_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_lock)
            .setContentTitle("¿Cerraste tu carro?")
            .setContentText("Te desconectaste del radio y aún no has enviado Cerrar.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_tile_lock, "Cerrar puertas", lockPi)
            .build()
        nm.notify(NOTIF_ID, notif)
    }
}

class AlarmReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = AlarmAutomationState.latestPrefs
        when (intent.action) {
            AlarmLockReminder.ACTION_CHECK_LOCK -> {
                if (!prefs.btAlarmEnabled || !prefs.alarmDisconnectReminder) return
                if (SppClientManager.isConnected()) return
                val disconnectAt = intent.getLongExtra(AlarmLockReminder.EXTRA_DISCONNECT_AT, 0L)
                if (AlarmAutomationState.lastLockSentAtMs >= disconnectAt && disconnectAt > 0L) return
                AlarmLockReminder.showReminderNotification(context)
            }
            AlarmLockReminder.ACTION_LOCK_NOW -> {
                SppClientManager.sendAlarm(AlarmAction.LOCK)
                AlarmLockReminder.cancel(context)
            }
        }
    }
}
