package com.kazevel.air.data

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Receiver para detectar conexión y desconexión Bluetooth A2DP/ACL con el radio favorito:
 * - Al conectar: dispara auto-reconexión SPP.
 * - Al desconectar: guarda automáticamente la ubicación de estacionamiento.
 */
class BluetoothAutoConnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val device = extractDevice(intent) ?: return

        when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                runCatching { SppClientManager.onExternalDeviceConnected(device, "ACL") }
            }

            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                runCatching { SppClientManager.onExternalDeviceDisconnected(context, device, "ACL") }
            }

            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(
                    BluetoothProfile.EXTRA_STATE,
                    BluetoothProfile.STATE_DISCONNECTED
                )
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    runCatching { SppClientManager.onExternalDeviceConnected(device, "A2DP") }
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    runCatching { SppClientManager.onExternalDeviceDisconnected(context, device, "A2DP") }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }
}
