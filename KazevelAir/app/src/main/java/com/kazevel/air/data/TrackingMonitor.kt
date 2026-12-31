package com.kazevel.air.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Monitor centralizado de rastreo remoto GPS, Modo Robo y alertas de encendido / geocerca.
 * Consulta la API de Google Apps Script y notifica automáticamente al usuario en segundo plano.
 */
object TrackingMonitor {
    const val TRACK_ENDPOINT =
        "https://script.google.com/macros/s/AKfycbzKMo5S6xx3bFqt4SheAmo7yauGh_pzmT225jFoCsK-B7qBA56TCKNIXdKaZ_GLjiHgxw/exec"

    private const val ALARM_REQ_CODE = 4201
    private const val INTERVAL_MS = 15 * 60_000L

    suspend fun queryApi(
        action: String,
        deviceId: String,
        pin: String,
        cmd: String = "",
        msg: String = ""
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest("KZV_TRACK:${pin.trim()}".toByteArray(StandardCharsets.UTF_8))
            val pinHash = digest.joinToString("") { "%02x".format(it) }
            val qs = buildString {
                append("?action=").append(URLEncoder.encode(action, "UTF-8"))
                append("&id=").append(URLEncoder.encode(deviceId.trim().uppercase(), "UTF-8"))
                append("&pin_hash=").append(URLEncoder.encode(pinHash, "UTF-8"))
                if (cmd.isNotBlank()) append("&cmd=").append(URLEncoder.encode(cmd, "UTF-8"))
                if (msg.isNotBlank()) append("&mensaje=").append(URLEncoder.encode(msg, "UTF-8"))
            }
            val conn = (URL(TRACK_ENDPOINT + qs).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 12_000
                readTimeout = 12_000
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            conn.disconnect()
            JSONObject(body)
        }.getOrNull()
    }

    suspend fun checkOnce(context: Context): JSONObject? {
        val repo = PreferencesRepository(context)
        val prefs = repo.preferencesFlow.first()
        if (!prefs.trackAlertsEnabled) return null
        val devId = prefs.trackingDeviceId.trim()
        val pin = prefs.trackingPin.trim()
        if (devId.isBlank() || pin.isBlank()) return null

        val res = queryApi("track_status", devId, pin) ?: return null
        if (!res.optBoolean("ok", false)) return res

        val eventName = res.optString("ultimo_evento", "").trim()
        val eventTs = res.optString("evento_ts", "").trim()
        if (eventName.isNotBlank() && eventTs.isNotBlank() && eventTs != prefs.lastTrackEventTs) {
            repo.setLastTrackEventTs(eventTs)
            val pretty = when {
                eventName.startsWith("GEOFENCE_MOVED:") ->
                    "Vehículo movido (${eventName.substringAfter(":")})"
                eventName == "IGNITION" -> "Radio / vehículo encendido"
                else -> eventName
            }
            repo.appendVehicleEvent("track", "Alerta de rastreo", "$pretty · $eventTs")
            LocalAlertNotifier.show(context, "Alerta del vehículo", pretty, 4107)
        }
        return res
    }

    fun syncSchedule(context: Context, enabled: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, TrackingAlertReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
        if (!enabled) return
        val firstAt = SystemClock.elapsedRealtime() + INTERVAL_MS
        am.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            firstAt,
            INTERVAL_MS,
            pi
        )
    }
}
