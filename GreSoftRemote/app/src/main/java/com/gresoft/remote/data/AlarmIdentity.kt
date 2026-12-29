package com.gresoft.remote.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Replica exactamente PhoneUtil.getIdentifyId() del APK Car-Alarm:
 * deriva un código de autorización de 5 bytes (10 hex) a partir de android_id.
 * Nota: TransportMediator.KEYCODE_MEDIA_PAUSE en Android Support v4 equivale a 127.
 */
object AlarmIdentity {
    private const val MEDIA_PAUSE_MOD = 127

    fun deriveFromAndroidId(androidId: String): String {
        val buf = androidId.toByteArray(Charsets.UTF_8)
        var sum: Byte = 0
        var star: Byte = 1
        var fan: Byte = 0
        var huo: Byte = 0
        var yihuo: Byte = 0
        for (b in buf) {
            val signed = b.toInt()
            sum = (signed + sum).toByte()
            star = ((signed * star) % MEDIA_PAUSE_MOD).toByte()
            fan = ((signed xor -1) + fan).toByte()
            huo = (signed or huo.toInt()).toByte()
            yihuo = (signed xor yihuo.toInt()).toByte()
        }
        return "%02X%02X%02X%02X%02X".format(sum, star, fan, huo, yihuo)
    }

    @SuppressLint("HardwareIds")
    fun generateForDevice(context: Context): String {
        val id = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: runCatching {
                Settings.System.getString(context.contentResolver, Settings.System.ANDROID_ID)
            }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER}-${Build.MODEL}-${Build.DEVICE}"
        return deriveFromAndroidId(id)
    }
}
