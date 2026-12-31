package com.kazevel.air.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.kazevel.air.MainActivity
import com.kazevel.air.R
import com.kazevel.air.data.FuelIntelligence
import com.kazevel.air.data.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Widget "Mi Auto" (4x2): muestra odómetro, combustible + autonomía, rendimiento real (km/gal)
 * y ubicación de estacionamiento con botón directo "Mapa". No depende de la alarma Bluetooth.
 */
class MyCarWidget : AppWidgetProvider() {

    companion object {
        fun requestRefresh(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, MyCarWidget::class.java))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, MyCarWidget::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = runBlocking { PreferencesRepository(context).preferencesFlow.first() }
        val backup = runCatching {
            if (prefs.backupJson.isNotBlank()) JSONObject(prefs.backupJson) else null
        }.getOrNull()
        val vehicle = backup?.optString("vehicle", "")?.ifBlank { "Mi Auto" } ?: "Mi Auto"
        val odoText = if (backup != null && backup.has("odoKm")) {
            "${backup.optLong("odoKm")} km"
        } else "—"
        val tankCap = backup?.optDouble("tankLiters", 45.0)?.toFloat()?.coerceAtLeast(10f) ?: 45f
        val fills = FuelIntelligence.parseJson(prefs.fuelLogJson, tankCap)
        val analysis = FuelIntelligence.analyze(fills)
        val fuelText = if (backup != null && backup.has("fuelLiters")) {
            val l = backup.optDouble("fuelLiters", 0.0).toFloat()
            val range = (l * analysis.learnedKmPerL).roundToInt()
            String.format(Locale.US, "%.1f L · ~%dkm", l, range)
        } else "—"
        val effText = if (analysis.confidencePct > 0) {
            String.format(Locale.US, "%.1f km/g", analysis.learnedKmPerGal)
        } else "Aprend."

        val parkText = if (prefs.hasParkedLocation) {
            val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            "Estacionado: ${fmt.format(Date(prefs.parkedTimeMs))}"
        } else "Sin ubicación de estacionamiento"

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_my_car)
            views.setTextViewText(R.id.car_widget_title, "Kazevel · $vehicle")
            views.setTextViewText(R.id.car_widget_odo, odoText)
            views.setTextViewText(R.id.car_widget_fuel, fuelText)
            views.setTextViewText(R.id.car_widget_eff, effText)
            views.setTextViewText(R.id.car_widget_park, parkText)

            val openApp = PendingIntent.getActivity(
                context,
                200,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.car_widget_root, openApp)

            if (prefs.hasParkedLocation) {
                views.setViewVisibility(R.id.car_widget_map_btn, View.VISIBLE)
                val uri = Uri.parse(
                    "geo:${prefs.parkedLat},${prefs.parkedLon}?q=${prefs.parkedLat},${prefs.parkedLon}(Mi%20auto)"
                )
                val mapIntent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val mapPi = PendingIntent.getActivity(
                    context,
                    201,
                    mapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.car_widget_map_btn, mapPi)
            } else {
                views.setViewVisibility(R.id.car_widget_map_btn, View.GONE)
            }
            manager.updateAppWidget(id, views)
        }
    }
}
