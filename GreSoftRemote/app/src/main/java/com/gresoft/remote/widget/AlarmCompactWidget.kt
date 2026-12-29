package com.gresoft.remote.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.gresoft.remote.MainActivity
import com.gresoft.remote.R
import com.gresoft.remote.data.AlarmAction
import com.gresoft.remote.data.AlarmBleAdvertiser
import com.gresoft.remote.data.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Widget compacto de pantalla de inicio para abrir/cerrar el vehículo directamente.
 * Respeta el interruptor opcional de alarma Bluetooth: si está apagado, muestra aviso.
 */
class AlarmCompactWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_UNLOCK = "com.gresoft.remote.WIDGET_UNLOCK"
        const val ACTION_LOCK = "com.gresoft.remote.WIDGET_LOCK"
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_alarm_compact)
            views.setOnClickPendingIntent(R.id.widget_btn_unlock, actionPi(context, ACTION_UNLOCK, 101))
            views.setOnClickPendingIntent(R.id.widget_btn_lock, actionPi(context, ACTION_LOCK, 102))
            val openApp = PendingIntent.getActivity(
                context, 100, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, openApp)
            manager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = when (intent.action) {
            ACTION_UNLOCK -> AlarmAction.UNLOCK
            ACTION_LOCK -> AlarmAction.LOCK
            else -> return
        }
        val prefs = runBlocking { PreferencesRepository(context).preferencesFlow.first() }
        if (!prefs.btAlarmEnabled) {
            android.widget.Toast.makeText(
                context,
                "Activa la alarma Bluetooth en GreSoft Remote",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (!prefs.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) {
            android.widget.Toast.makeText(
                context,
                "Configura el código de autorización en la app",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        val cmd = prefs.alarmCommands[action.wire] ?: action.defaultByte
        AlarmBleAdvertiser.send(context, prefs.alarmAuthCodeHex, cmd, prefs.alarmBurstMs, action.label) { _, _ -> }
    }

    private fun actionPi(ctx: Context, action: String, req: Int): PendingIntent {
        val i = Intent(ctx, AlarmCompactWidget::class.java).apply { this.action = action }
        return PendingIntent.getBroadcast(
            ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
