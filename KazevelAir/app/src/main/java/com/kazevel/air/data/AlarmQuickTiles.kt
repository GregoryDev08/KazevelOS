package com.kazevel.air.data

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kazevel.air.MainActivity
import com.kazevel.air.R

/**
 * Mosaicos nativos para el panel rápido de Android / Samsung One UI:
 *   - AlarmLockTileService ("Cerrar Auto")
 *   - AlarmUnlockTileService ("Abrir Auto")
 * Se agregan desde el botón Editar de la barra rápida, junto a Wi-Fi y Bluetooth.
 */
class AlarmLockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile(qsTile, AlarmAction.LOCK, R.drawable.ic_tile_lock, "Cerrar Auto")
    }

    override fun onClick() {
        super.onClick()
        val prefs = AlarmAutomationState.latestPrefs
        if (!prefs.btAlarmEnabled) {
            openApp()
            return
        }
        val tile = qsTile
        tile?.label = "Enviando…"
        tile?.updateTile()
        SppClientManager.sendAlarm(AlarmAction.LOCK)
        AlarmLockReminder.cancel(this)
        tile?.state = Tile.STATE_ACTIVE
        tile?.label = "Cerrado"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile?.subtitle = "Señal BLE enviada"
        }
        tile?.updateTile()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        openAndCollapse(i)
    }
}

class AlarmUnlockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile(qsTile, AlarmAction.UNLOCK, R.drawable.ic_tile_unlock, "Abrir Auto")
    }

    override fun onClick() {
        super.onClick()
        val prefs = AlarmAutomationState.latestPrefs
        if (!prefs.btAlarmEnabled || prefs.alarmBiometricLock) {
            // Si el bloqueo biométrico está activo, abrimos la app para autenticar con huella/PIN antes de abrir puertas.
            val i = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("pending_alarm_action", AlarmAction.UNLOCK.wire)
            openAndCollapse(i)
            return
        }
        val tile = qsTile
        tile?.label = "Enviando…"
        tile?.updateTile()
        SppClientManager.sendAlarm(AlarmAction.UNLOCK)
        tile?.state = Tile.STATE_ACTIVE
        tile?.label = "Abierto"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile?.subtitle = "Señal BLE enviada"
        }
        tile?.updateTile()
    }
}

@Suppress("DEPRECATION")
private fun TileService.openAndCollapse(intent: Intent) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        startActivityAndCollapse(pi)
    } else {
        startActivityAndCollapse(intent)
    }
}

private fun TileService.refreshTile(
    tile: Tile?,
    action: AlarmAction,
    iconRes: Int,
    defaultLabel: String
) {
    tile ?: return
    val prefs = AlarmAutomationState.latestPrefs
    val ready = prefs.btAlarmEnabled && prefs.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))
    tile.icon = Icon.createWithResource(this, iconRes)
    tile.label = defaultLabel
    tile.state = if (ready) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        tile.subtitle = when {
            !prefs.btAlarmEnabled -> "Alarma OFF"
            action == AlarmAction.UNLOCK && prefs.alarmBiometricLock -> "Requiere huella"
            ready -> "Listo · BLE"
            else -> "Sin código"
        }
    }
    tile.updateTile()
}
