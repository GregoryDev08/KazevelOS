package com.gresoft.remote.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

/**
 * Detecta cambios de estado de llamada en el celular (entrante / activa / finalizada)
 * y los reenvía por SPP al radio para mostrar el banner de llamada entrante.
 * Requiere permiso opcional READ_PHONE_STATE; si no está concedido no falla ni molesta.
 */
class CallStateBridgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (!SppClientManager.isConnected()) return
        val rawState = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val state = when (rawState) {
            TelephonyManager.EXTRA_STATE_RINGING -> "ringing"
            TelephonyManager.EXTRA_STATE_OFFHOOK -> "offhook"
            TelephonyManager.EXTRA_STATE_IDLE -> "idle"
            else -> return
        }
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()
        SppClientManager.sendCallState(state, number, "")
    }
}
