package com.gresoft.remote.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.gresoft.remote.MainActivity
import com.gresoft.remote.R
import com.gresoft.remote.data.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Widget "Mi Auto" (4x2): muestra odómetro, combustible, autonomía del último respaldo
 * y hora del último estacionamiento guardado. No depende de la alarma Bluetooth.
 */
class MyCarWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = runBlocking { PreferencesRepository(context).preferencesFlow.first() }
        val backup = runCatching {
            if (prefs.backupJson.isNotBlank()) JSONObject(prefs.backupJson) else null
        }.getOrNull()
        val vehicle = backup?.optString("vehicle", "")?.ifBlank { "Mi Auto" } ?: "Mi Auto"
        val odoText = if (backup != null && backup.has("odoKm")) {
            "${backup.optLong("odoKm")} km"
        } else "—"
        val fuelText = if (backup != null && backup.has("fuelLiters")) {
            String.format(Locale.US, "%.1f L", backup.optDouble("fuelLiters", 0.0))
        } else "—"
        val parkText = if (prefs.hasParkedLocation) {
            val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            "Estacionado: ${fmt.format(Date(prefs.parkedTimeMs))}"
        } else "Sin ubicación de estacionamiento"

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_my_car)
            views.setTextViewText(R.id.car_widget_title, "GreSoft · $vehicle")
            views.setTextViewText(R.id.car_widget_odo, odoText)
            views.setTextViewText(R.id.car_widget_fuel, fuelText)
            views.setTextViewText(R.id.car_widget_park, parkText)
            val openApp = PendingIntent.getActivity(
                context,
                200,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.car_widget_root, openApp)
            manager.updateAppWidget(id, views)
        }
    }
}
