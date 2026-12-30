package com.kazevel.air.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.kazevel.air.BuildConfig
import org.json.JSONObject

/**
 * Utilidades remotas disparadas desde el radio (Kazevel OS) hacia el celular:
 * - Linterna ON/OFF
 * - Modo No Molestar ON/OFF
 * - Contestar / colgar llamadas (best-effort según permisos Android)
 * - Marcar contacto favorito
 */
object PhoneUtilitiesHelper {

    @Volatile
    private var torchOn = false

    fun toggleTorch(context: Context): Pair<Boolean, String> {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return false to "Sin cámara disponible"
        return try {
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false to "Sin linterna disponible"
            torchOn = !torchOn
            cm.setTorchMode(camId, torchOn)
            true to if (torchOn) "Linterna encendida" else "Linterna apagada"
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
