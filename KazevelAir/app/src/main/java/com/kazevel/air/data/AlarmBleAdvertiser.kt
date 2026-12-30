package com.kazevel.air.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AlarmTxState {
    data object Idle : AlarmTxState
    data class Sending(val label: String) : AlarmTxState
    data class Sent(val label: String) : AlarmTxState
    data class Error(val message: String) : AlarmTxState
}

/**
 * Emisor BLE idéntico al ciclo de BleHelper.java (Car-Alarm):
 * 1. Transmite la trama del comando (dirección c0c1c2c3c4) durante al menos duration ms (mín. 300 ms).
 * 2. Detiene esa publicidad y transmite inmediatamente la trama de liberación/reset
 *    (dirección c3c2c0c4c1, cmd = 0x00) durante 300 ms.
 *
 * También soporta modo press-and-hold (startHold / stopHold) para el "Código de estudio" (0x17).
 * Nota: la alarma es unidireccional (open-loop); el éxito local solo confirma emisión BLE.
 */
object AlarmBleAdvertiser {
    private const val COMPANY_ID = 0xFFF0
    private const val RESET_DURATION_MS = 300L
    private const val START_TIMEOUT_MS = 5000L

    private val handler = Handler(Looper.getMainLooper())

    private data class Request(
        val id: Long,
        val label: String,
        val commandData: ByteArray,
        val resetData: ByteArray,
        val durationMs: Int,
        val holdMode: Boolean,
        val silent: Boolean,
        val done: (Boolean, String) -> Unit
    )

    private val _txState = MutableStateFlow<AlarmTxState>(AlarmTxState.Idle)
    val txState: StateFlow<AlarmTxState> = _txState.asStateFlow()

    val isBusy: Boolean
        get() = active != null || pending != null

    private var seq = 0L
    private var active: Request? = null
    private var pending: Request? = null
    private var callback: AdvertiseCallback? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var timer: Runnable? = null
    private var clearStateTask: Runnable? = null
    private var holdStartedAtMs = 0L
    private var holdReleaseRequested = false
    private var phaseReset = false

    fun unavailableReason(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) return "Falta permiso Bluetooth (publicidad BLE)"
        } else {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) != PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) != PackageManager.PERMISSION_GRANTED
            ) return "Falta permiso Bluetooth"
        }
        return try {
            val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
                ?: return "Bluetooth no disponible"
            when {
                !adapter.isEnabled -> "Bluetooth apagado"
                !adapter.isMultipleAdvertisementSupported || adapter.bluetoothLeAdvertiser == null ->
                    "Este equipo no soporta publicidad BLE"
                else -> null
            }
        } catch (_: SecurityException) {
            "Falta permiso Bluetooth"
        }
    }

    /** Envía un comando puntual con duración configurable + trama reset de 300 ms. */
    fun send(
        context: Context,
        auth: String,
        command: Int,
        durationMs: Int,
        label: String = "Alarma",
        silent: Boolean = false,
        done: (Boolean, String) -> Unit
    ) {
        enqueue(context, auth, command, durationMs, label, holdMode = false, silent = silent, done = done)
    }

    /**
     * Inicia la emisión continua mientras el usuario mantiene pulsado (como SettingActivity.studyCodeOnTouch).
     * Al soltar, llamar [stopHold] para respetar el mínimo de 300 ms y emitir la trama reset.
     */
    fun startHold(
        context: Context,
        auth: String,
        command: Int,
        minDurationMs: Int,
        label: String,
        done: (Boolean, String) -> Unit
    ) {
        enqueue(context, auth, command, minDurationMs, label, holdMode = true, silent = false, done = done)
    }

    fun stopHold(context: Context) {
        val app = context.applicationContext
        handler.post {
            val req = active ?: return@post
            if (!req.holdMode || phaseReset) return@post
            holdReleaseRequested = true
            val elapsed = SystemClock.elapsedRealtime() - holdStartedAtMs
            val remaining = (req.durationMs.toLong() - elapsed).coerceAtLeast(0L)
            if (holdStartedAtMs > 0L) {
                cancelTimer()
                schedule(remaining) { startResetPhase(app, req) }
            }
        }
    }

    private fun enqueue(
        context: Context,
        auth: String,
        command: Int,
        durationMs: Int,
        label: String,
        holdMode: Boolean,
        silent: Boolean,
        done: (Boolean, String) -> Unit
    ) {
        val app = context.applicationContext
        handler.post {
            if (silent && active != null) {
                done(false, "Ocupado")
                return@post
            }
            val reason = unavailableReason(app)
            if (reason != null) {
                if (!silent) setTransientState(AlarmTxState.Error(reason), 2500L)
                done(false, reason)
                return@post
            }
            val cmdData: ByteArray
            val rstData: ByteArray
            try {
                cmdData = AlarmPayloadEncoder.encode(auth, command)
                rstData = AlarmPayloadEncoder.encodeReset(auth)
            } catch (_: IllegalArgumentException) {
                val msg = "Código de autorización inválido"
                if (!silent) setTransientState(AlarmTxState.Error(msg), 2500L)
                done(false, msg)
                return@post
            }
            val request = Request(
                id = ++seq,
                label = label,
                commandData = cmdData,
                resetData = rstData,
                durationMs = durationMs.coerceIn(300, 5000),
                holdMode = holdMode,
                silent = silent,
                done = done
            )
            if (active != null) {
                pending?.done?.invoke(false, "Solicitud reemplazada")
                pending = request
            } else {
                startCommandPhase(app, request)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCommandPhase(context: Context, request: Request) {
        val reason = unavailableReason(context)
        if (reason != null) {
            setTransientState(AlarmTxState.Error(reason), 2500L)
            request.done(false, reason)
            drain(context)
            return
        }
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        val adv = try { adapter?.bluetoothLeAdvertiser } catch (_: SecurityException) { null }
        if (adv == null) {
            val msg = "Publicidad BLE no disponible"
            setTransientState(AlarmTxState.Error(msg), 2500L)
            request.done(false, msg)
            drain(context)
            return
        }

        active = request
        advertiser = adv
        phaseReset = false
        holdStartedAtMs = 0L
        holdReleaseRequested = false
        if (!request.silent) {
            clearStateTimer()
            _txState.value = AlarmTxState.Sending(request.label)
        }

        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                handler.post {
                    if (callback !== this || active?.id != request.id) return@post
                    cancelTimer()
                    holdStartedAtMs = SystemClock.elapsedRealtime()
                    if (!request.holdMode) {
                        schedule(request.durationMs.toLong()) { startResetPhase(context, request) }
                    } else if (holdReleaseRequested) {
                        schedule(request.durationMs.toLong()) { startResetPhase(context, request) }
                    }
                }
            }

            override fun onStartFailure(errorCode: Int) {
                handler.post {
                    if (callback === this && active?.id == request.id) {
                        finish(context, false, "Error BLE: $errorCode")
                    }
                }
            }
        }
        callback = cb

        try {
            val settings = buildSettings()
            val data = AdvertiseData.Builder().addManufacturerData(COMPANY_ID, request.commandData).build()
            schedule(START_TIMEOUT_MS) { finish(context, false, "Tiempo de inicio BLE agotado") }
            adv.startAdvertising(settings, data, cb)
        } catch (_: RuntimeException) {
            finish(context, false, "No se pudo iniciar BLE")
        }
    }

    /** Segunda fase idéntica a BleHelper.stopSend() -> startSend() (c3c2c0c4c1, cmd = 0x00, 300 ms). */
    @SuppressLint("MissingPermission")
    private fun startResetPhase(context: Context, request: Request) {
        if (active?.id != request.id || phaseReset) return
        phaseReset = true
        cancelTimer()
        val oldCb = callback
        callback = null
        val adv = advertiser
        if (oldCb != null) {
            try { adv?.stopAdvertising(oldCb) } catch (_: RuntimeException) { }
        }
        if (adv == null) {
            finish(context, true, "Señal enviada")
            return
        }

        val rstCb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                handler.post {
                    if (callback !== this || active?.id != request.id) return@post
                    cancelTimer()
                    schedule(RESET_DURATION_MS) { finish(context, true, "Señal enviada") }
                }
            }

            override fun onStartFailure(errorCode: Int) {
                handler.post {
                    if (callback === this && active?.id == request.id) {
                        // El comando principal ya salió; completamos con éxito pero deteniendo todo.
                        finish(context, true, "Señal enviada")
                    }
                }
            }
        }
        callback = rstCb
        try {
            val settings = buildSettings()
            val resetAdvData = AdvertiseData.Builder().addManufacturerData(COMPANY_ID, request.resetData).build()
            // Fallback por si el controlador no responde al callback de la trama reset.
            schedule(RESET_DURATION_MS + 400L) { finish(context, true, "Señal enviada") }
            adv.startAdvertising(settings, resetAdvData, rstCb)
        } catch (_: RuntimeException) {
            finish(context, true, "Señal enviada")
        }
    }

    private fun buildSettings(): AdvertiseSettings = AdvertiseSettings.Builder()
        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
        .setConnectable(true)
        .setTimeout(0)
        .build()

    private fun schedule(ms: Long, block: () -> Unit) {
        cancelTimer()
        val task = Runnable { block() }
        timer = task
        handler.postDelayed(task, ms)
    }

    private fun cancelTimer() {
        timer?.let(handler::removeCallbacks)
        timer = null
    }

    private fun clearStateTimer() {
        clearStateTask?.let(handler::removeCallbacks)
        clearStateTask = null
    }

    private fun setTransientState(state: AlarmTxState, holdMs: Long) {
        clearStateTimer()
        _txState.value = state
        val task = Runnable {
            if (_txState.value == state) _txState.value = AlarmTxState.Idle
        }
        clearStateTask = task
        handler.postDelayed(task, holdMs)
    }

    @SuppressLint("MissingPermission")
    private fun finish(context: Context, ok: Boolean, reason: String) {
        cancelTimer()
        val request = active
        val cb = callback
        callback = null
        if (cb != null) {
            try { advertiser?.stopAdvertising(cb) } catch (_: RuntimeException) { }
        }
        advertiser = null
        active = null
        phaseReset = false
        holdStartedAtMs = 0L
        holdReleaseRequested = false

        if (request != null) {
            if (!request.silent) {
                setTransientState(
                    if (ok) AlarmTxState.Sent(request.label) else AlarmTxState.Error(reason),
                    if (ok) 1800L else 2800L
                )
            }
            request.done(ok, reason)
        }
        drain(context)
    }

    private fun drain(context: Context) {
        val next = pending ?: return
        pending = null
        startCommandPhase(context, next)
    }
}
