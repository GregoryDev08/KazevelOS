package com.kazevel.air.data

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Función "Buscar mi celular" disparada desde Kazevel OS por SPP:
 * sube volumen de alarma, hace sonar el timbre, vibra y parpadea la linterna (máx. 30 s).
 */
object FindPhoneHelper {
    private const val AUTO_STOP_MS = 30_000L

    private val handler = Handler(Looper.getMainLooper())
    private val _isRinging = MutableStateFlow(false)
    val isRinging: StateFlow<Boolean> = _isRinging.asStateFlow()

    var onStoppedByUser: ((String) -> Unit)? = null

    private var ringtone: Ringtone? = null
    private var previousAlarmVol: Int = -1
    private var torchCameraId: String? = null
    private var torchOn = false
    private var blinkTask: Runnable? = null
    private var stopTask: Runnable? = null

    fun start(context: Context): Pair<Boolean, String> {
        val app = context.applicationContext
        handler.post {
            stopInternal(app)
            _isRinging.value = true

            // 1. Volumen de alarma al máximo (guardamos el previo para restaurar)
            val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                runCatching {
                    previousAlarmVol = am.getStreamVolume(AudioManager.STREAM_ALARM)
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
                }
            }

            // 2. Timbre de alarma
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val rt = RingtoneManager.getRingtone(app, uri)
                if (rt != null) {
                    rt.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) rt.isLooping = true
                    rt.play()
                    ringtone = rt
                }
            }

            // 3. Vibración continua
            runCatching {
                val pattern = longArrayOf(0, 600, 300)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    val vib = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    @Suppress("DEPRECATION")
                    vib?.vibrate(pattern, 0)
                }
            }

            // 4. Parpadeo de linterna (best-effort; requiere permiso CAMERA o acceso torch)
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            torchCameraId = runCatching {
                cm?.cameraIdList?.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }.getOrNull()
            if (cm != null && torchCameraId != null) {
                val task = object : Runnable {
                    override fun run() {
                        if (!_isRinging.value) return
                        torchOn = !torchOn
                        runCatching { cm.setTorchMode(torchCameraId!!, torchOn) }
                        handler.postDelayed(this, 450L)
                    }
                }
                blinkTask = task
                handler.post(task)
            }

            // 5. Auto-apagado por seguridad
            val autoStop = Runnable { stop(app) }
            stopTask = autoStop
            handler.postDelayed(autoStop, AUTO_STOP_MS)
        }
        return true to "Celular sonando"
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        val wasRinging = _isRinging.value
        handler.post {
            stopInternal(app)
            if (wasRinging) onStoppedByUser?.invoke("Silenciado")
        }
    }

    private fun stopInternal(app: Context) {
        stopTask?.let(handler::removeCallbacks)
        stopTask = null
        blinkTask?.let(handler::removeCallbacks)
        blinkTask = null
        _isRinging.value = false

        runCatching { ringtone?.stop() }
        ringtone = null

        if (previousAlarmVol >= 0) {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            runCatching { am?.setStreamVolume(AudioManager.STREAM_ALARM, previousAlarmVol, 0) }
            previousAlarmVol = -1
        }

        if (torchOn && torchCameraId != null) {
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            runCatching { cm?.setTorchMode(torchCameraId!!, false) }
        }
        torchOn = false

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val vib = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vib?.cancel()
            }
        }
    }
}
