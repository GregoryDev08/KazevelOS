package com.kazevel.air.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Utilidad de ubicación para:
 * - Guardar automáticamente el punto de estacionamiento al desconectar del radio
 *   (solicita un fix fresco con timeout y respaldo a la última ubicación conocida).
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

    /**
     * Solicita una ubicación fresca con [timeoutMs] ms de espera máxima.
     * Si no llega a tiempo o no hay proveedores activos, retorna la mejor ubicación cacheada.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun fetchFreshOrBestLocation(context: Context, timeoutMs: Long = 5_000L): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return getBestLastLocation(context)
        val cached = getBestLastLocation(context)
        // Si ya tenemos un fix muy reciente (< 60 s y precisión < 80 m), úsalo directo.
        if (cached != null &&
            (System.currentTimeMillis() - cached.time) < 60_000L &&
            (!cached.hasAccuracy() || cached.accuracy <= 80f)
        ) {
            return cached
        }

        val provider = when {
            runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                LocationManager.GPS_PROVIDER
            runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                LocationManager.NETWORK_PROVIDER
            else -> return cached
        }

        val fresh = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val cancel = CancellationSignal()
                    cont.invokeOnCancellation { runCatching { cancel.cancel() } }
                    runCatching {
                        lm.getCurrentLocation(
                            provider,
                            cancel,
                            ContextCompat.getMainExecutor(context)
                        ) { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            runCatching { lm.removeUpdates(this) }
                            if (cont.isActive) cont.resume(location)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) {}
                        override fun onProviderEnabled(p: String) {}
                        override fun onProviderDisabled(p: String) {}
                    }
                    cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
                    runCatching {
                        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
        return fresh ?: cached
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
