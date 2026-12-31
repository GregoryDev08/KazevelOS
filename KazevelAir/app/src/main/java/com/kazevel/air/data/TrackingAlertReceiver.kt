package com.kazevel.air.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Verifica periódicamente eventos de encendido o geocerca del vehículo en segundo plano. */
class TrackingAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                TrackingMonitor.checkOnce(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
