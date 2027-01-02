package com.kazevel.air.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.telephony.TelephonyManager
import org.json.JSONObject
import java.util.TimeZone

/**
 * Recolecta estado real ligero del celular para enviarlo por Bluetooth SPP a Kazevel OS.
 */
object PhoneStateMonitor {

    fun buildPhoneStateJson(context: Context): JSONObject {
        PhoneUtilitiesHelper.ensureTorchCallback(context)
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val netLabel = resolveNetworkLabel(context)
        val operator = runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkOperatorName?.trim().orEmpty()
        }.getOrDefault("")

        return JSONObject()
            .put("type", "phone_state")
            .put("battery", batteryPct)
            .put("charging", charging)
            .put("net", netLabel)
            .put("operator", operator)
            .put("name", Build.MODEL ?: "Celular")
            .put("phoneTimeMs", System.currentTimeMillis())
            .put("tzId", TimeZone.getDefault().id)
            .put("torchOn", PhoneUtilitiesHelper.isTorchOn())
            .put("dndOn", PhoneUtilitiesHelper.isDndEnabled(context))
            .put("ringerMode", PhoneUtilitiesHelper.getRingerModeName(context))
            .put("wifiOn", PhoneUtilitiesHelper.isWifiEnabled(context))
            .put("mobileDataOn", netLabel == "Móvil")
            .put("hotspotOn", false)
            .put("airplaneOn", PhoneUtilitiesHelper.isAirplaneEnabled(context))
            .put("btOn", PhoneUtilitiesHelper.isBtEnabled())
            .put("nfcOn", PhoneUtilitiesHelper.isNfcEnabled(context))
            .put("locationOn", PhoneUtilitiesHelper.isLocationEnabled(context))
            .put("autoSyncOn", PhoneUtilitiesHelper.isAutoSyncEnabled())
            .put("batterySaverOn", PhoneUtilitiesHelper.isBatterySaverEnabled(context))
            .put("autoRotateOn", PhoneUtilitiesHelper.isAutoRotateEnabled(context))
            .put("darkModeOn", PhoneUtilitiesHelper.isDarkModeEnabled(context))
            .put("brightnessPct", PhoneUtilitiesHelper.getBrightnessPct(context))
            .put("mediaVolPct", PhoneUtilitiesHelper.getMediaVolumePct(context))
            .put("hotspotClients", 0)
    }

    private fun resolveNetworkLabel(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return ""
        return try {
            val active = cm.activeNetwork ?: return "Sin red"
            val caps = cm.getNetworkCapabilities(active) ?: return "Sin red"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Móvil"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Red"
                else -> "Conectado"
            }
        } catch (_: Exception) {
            ""
        }
    }
}
