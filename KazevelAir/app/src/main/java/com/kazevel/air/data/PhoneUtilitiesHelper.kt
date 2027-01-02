package com.kazevel.air.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.kazevel.air.BuildConfig
import org.json.JSONObject

/**
 * Adaptador opcional (desactivado por defecto en builds estandar de Google Play) para quienes
 * habiliten manualmente permisos avanzados via ADB (WRITE_SECURE_SETTINGS).
 */
interface SecureSettingsAdapter {
    fun tryToggle(context: Context, key: String): Pair<Boolean, String>?
}

/**
 * Utilidades remotas disparadas desde Kazevel OS hacia el celular.
 * Compatible con Android 10-15+ y politicas de Google Play:
 * - Ejecucion directa donde Android lo permite con permisos estandar del usuario.
 * - Ajustes restringidos (Wi-Fi, Datos, Hotspot, Modo avion, Bluetooth, NFC, Ubicacion,
 *   Ahorro de bateria, Modo oscuro, Sincronizacion): abren el Panel / Pantalla oficial del SO
 *   sin hacks ni SecurityException.
 */
object PhoneUtilitiesHelper {

    @Volatile
    private var torchOn = false

    @Volatile
    private var torchCallbackRegistered = false

    /** Hook extensible opcional; null en builds estandar de Play. */
    @Volatile
    var secureAdapter: SecureSettingsAdapter? = null

    fun ensureTorchCallback(context: Context) {
        if (torchCallbackRegistered) return
        val cm = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        runCatching {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    torchOn = enabled
                }
            }, null)
            torchCallbackRegistered = true
        }
    }

    fun isTorchOn(): Boolean = torchOn

    fun isDndEnabled(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching {
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)
    }

    fun getRingerModeName(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "NORMAL"
        return when (runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)) {
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            else -> "NORMAL"
        }
    }

    fun getMediaVolumePct(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return -1
        return runCatching {
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (cur * 100 / max).coerceIn(0, 100)
        }.getOrDefault(-1)
    }

    fun isWifiEnabled(context: Context): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wm?.isWifiEnabled == true
    }.getOrDefault(false)

    fun isAirplaneEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }.getOrDefault(false)

    fun isBtEnabled(): Boolean = runCatching {
        BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
    }.getOrDefault(false)

    fun isNfcEnabled(context: Context): Boolean = runCatching {
        NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
    }.getOrDefault(false)

    fun isLocationEnabled(context: Context): Boolean = runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm?.isLocationEnabled == true
        } else {
            @Suppress("DEPRECATION")
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        }
    }.getOrDefault(false)

    fun isAutoSyncEnabled(): Boolean = runCatching {
        ContentResolver.getMasterSyncAutomatically()
    }.getOrDefault(false)

    fun isBatterySaverEnabled(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)

    fun isAutoRotateEnabled(context: Context): Boolean = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) != 0
    }.getOrDefault(false)

    fun isDarkModeEnabled(context: Context): Boolean = runCatching {
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }.getOrDefault(false)

    fun getBrightnessPct(context: Context): Int = runCatching {
        val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        if (raw < 0) -1 else (raw * 100 / 255).coerceIn(0, 100)
    }.getOrDefault(-1)

    fun cycleRingerMode(context: Context): Pair<Boolean, String> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "Audio no disponible"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val canSilence = nm?.isNotificationPolicyAccessGranted == true
        val next = when (runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> if (canSilence) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        return try {
            am.ringerMode = next
            val label = when (next) {
                AudioManager.RINGER_MODE_VIBRATE -> "Timbre en Vibrar"
                AudioManager.RINGER_MODE_SILENT -> "Timbre en Silencio"
                else -> "Timbre Normal"
            }
            true to label
        } catch (e: Exception) {
            false to "Permiso requerido para cambiar timbre"
        }
    }

    fun stepMediaVolume(context: Context): Pair<Boolean, String> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "Audio no disponible"
        return runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val step = (max / 10).coerceAtLeast(1)
            val next = if (cur >= max) (max / 3).coerceAtLeast(1) else (cur + step).coerceAtMost(max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
            true to "Volumen multimedia: ${next * 100 / max}%"
        }.getOrElse { false to "No se pudo ajustar el volumen" }
    }

    fun toggleTorch(context: Context): Pair<Boolean, String> {
        ensureTorchCallback(context)
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return false to "Sin cámara disponible"
        return try {
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false to "Sin linterna disponible"
            val next = !torchOn
            cm.setTorchMode(camId, next)
            torchOn = next
            true to if (next) "Linterna encendida" else "Linterna apagada"
        } catch (e: Exception) {
            false to "No se pudo controlar linterna"
        }
    }

    fun toggleDnd(context: Context): Pair<Boolean, String> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false to "No disponible"
        return if (!nm.isNotificationPolicyAccessGranted) {
            false to "Activa permiso No Molestar en el celular"
        } else {
            val next = if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(next)
            val on = next != NotificationManager.INTERRUPTION_FILTER_ALL
            true to if (on) "No Molestar activado" else "No Molestar desactivado"
        }
    }

    fun stepBrightness(context: Context): Pair<Boolean, String> {
        if (!Settings.System.canWrite(context)) {
            return openSettingsAction(context, Settings.ACTION_MANAGE_WRITE_SETTINGS, "Permiso de brillo")
        }
        return runCatching {
            val cur = getBrightnessPct(context).takeIf { it >= 0 } ?: 50
            val nextPct = if (cur >= 90) 25 else (cur + 25).coerceAtMost(100)
            val raw = (nextPct * 255 / 100).coerceIn(10, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, raw)
            true to "Brillo: $nextPct%"
        }.getOrElse { false to "No se pudo ajustar el brillo" }
    }

    fun toggleAutoRotate(context: Context): Pair<Boolean, String> {
        if (!Settings.System.canWrite(context)) {
            return openSettingsAction(context, Settings.ACTION_MANAGE_WRITE_SETTINGS, "Permiso de rotación")
        }
        return runCatching {
            val next = if (isAutoRotateEnabled(context)) 0 else 1
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, next)
            true to if (next == 1) "Rotación automática activada" else "Rotación bloqueada"
        }.getOrElse { false to "No se pudo cambiar rotación" }
    }

    fun openCameraQuick(context: Context): Pair<Boolean, String> = runCatching {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true to "Cámara abierta"
    }.getOrElse { false to "No se pudo abrir la cámara" }

    /** Maneja ajustes restringidos por Android 10-15+ usando Paneles/Ajustes oficiales (Play-safe). */
    fun handleRestrictedCommand(context: Context, cmd: String): Pair<Boolean, String> {
        // Primero intenta adaptador opcional solo si el usuario lo habilito manualmente
        secureAdapter?.tryToggle(context, cmd)?.let { return it }

        val action: String = when (cmd) {
            "wifi_panel" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "internet_panel" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
            "hotspot_settings" -> Settings.ACTION_WIRELESS_SETTINGS
            "airplane_settings" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "bt_settings" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "nfc_settings" -> Settings.ACTION_NFC_SETTINGS
            "location_settings" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "sync_settings" -> Settings.ACTION_SYNC_SETTINGS
            "battery_saver_settings" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "display_settings" -> Settings.ACTION_DISPLAY_SETTINGS
            "screen_lock" -> Settings.ACTION_SECURITY_SETTINGS
            else -> return false to "Acción no compatible: $cmd"
        }
        return openSettingsAction(context, action, "Panel abierto en el celular")
    }

    private fun openSettingsAction(context: Context, action: String, label: String): Pair<Boolean, String> {
        return runCatching {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to label
        }.getOrElse {
            runCatching {
                val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true to "Ajustes abiertos en el celular"
            }.getOrElse { false to "No se pudo abrir el ajuste" }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun answerCall(context: Context): Pair<Boolean, String> {
        if (!BuildConfig.HAS_CALL_BRIDGE) {
            return false to "Disponible en Kazevel Air Full"
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false to "Requiere Android 8.0 o superior"
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false to "Concede el permiso de llamadas en Kazevel Air Full"
        }
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return false to "Servicio de llamadas no disponible"
        return try {
            tm.acceptRingingCall()
            true to "Contestando llamada…"
        } catch (e: Exception) {
            false to "No se pudo contestar: ${e.message ?: "error"}"
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun endCall(context: Context): Pair<Boolean, String> {
        if (!BuildConfig.HAS_CALL_BRIDGE) {
            return false to "Disponible en Kazevel Air Full"
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false to "Requiere Android 9.0 o superior"
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false to "Concede el permiso de llamadas en Kazevel Air Full"
        }
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return false to "Servicio de llamadas no disponible"
        return try {
            if (tm.endCall()) true to "Llamada finalizada"
            else false to "No hay llamada activa"
        } catch (e: Exception) {
            false to "No se pudo colgar: ${e.message ?: "error"}"
        }
    }

    fun dialNumber(context: Context, number: String): Pair<Boolean, String> {
        if (number.isBlank()) return false to "Número vacío"
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to "Marcando $number"
        } catch (e: Exception) {
            false to "No se pudo abrir el marcador"
        }
    }

    fun buildVehicleUpdateJson(odoKm: Long?, fuelLiters: Float?): JSONObject {
        val obj = JSONObject().put("type", "set_vehicle")
        if (odoKm != null && odoKm >= 0) obj.put("odoKm", odoKm)
        if (fuelLiters != null && fuelLiters >= 0f) obj.put("fuelLiters", fuelLiters.toDouble())
        return obj
    }
}
