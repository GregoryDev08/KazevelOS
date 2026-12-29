package com.gresoft.remote.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat

/**
 * Utilidad de ubicación para:
 * - Guardar automáticamente el punto de estacionamiento al desconectar del radio.
 * - Extraer coordenadas/direcciones de enlaces compartidos desde Maps/WhatsApp.
 */
object ParkingTracker {

    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun getBestLastLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best
    }

    fun openInMaps(context: Context, lat: Double, lon: Double, label: String = "Mi auto") {
        val encoded = Uri.encode(label)
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($encoded)")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    data class SharedPlace(val lat: Double?, val lon: Double?, val label: String)

    /** Extrae coordenadas de un intent `geo:` o de texto/enlaces compartidos por Google Maps / Waze / WhatsApp. */
    fun parseSharedIntent(intent: Intent?): SharedPlace? {
        intent ?: return null
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val data = intent.data!!
            if (data.scheme == "geo") {
                val raw = data.schemeSpecificPart.orEmpty()
                val match = Regex("(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)").find(raw)
                val qLabel = raw.substringAfter("(", "").substringBefore(")").ifBlank {
                    data.getQueryParameter("q").orEmpty()
                }
                if (match != null) {
                    val lat = match.groupValues[1].toDoubleOrNull()
                    val lon = match.groupValues[2].toDoubleOrNull()
                    return SharedPlace(lat, lon, qLabel.ifBlank { "Ubicación" })
                }
                if (qLabel.isNotBlank()) return SharedPlace(null, null, qLabel)
            }
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (text.isBlank()) return null
            val match = Regex("(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)").find(text)
            if (match != null) {
                val lat = match.groupValues[1].toDoubleOrNull()
                val lon = match.groupValues[2].toDoubleOrNull()
                val label = text.lineSequence().firstOrNull { !it.contains("http") && it.isNotBlank() }
                    ?.take(60) ?: "Ubicación compartida"
                return SharedPlace(lat, lon, label)
            }
            return SharedPlace(null, null, text.take(120))
        }
        return null
    }
}
