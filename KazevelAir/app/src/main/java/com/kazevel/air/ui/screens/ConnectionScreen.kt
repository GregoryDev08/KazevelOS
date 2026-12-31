package com.kazevel.air.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.data.ConnectionState
import com.kazevel.air.data.LogDirection
import com.kazevel.air.data.PairedDeviceInfo
import com.kazevel.air.data.SppLogEntry
import com.kazevel.air.data.UserPreferences
import com.kazevel.air.ui.components.BluetoothOffBanner
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.components.MissingPermissionBanner
import com.kazevel.air.ui.components.StatusPill
import com.kazevel.air.ui.theme.KazevelColors

@Composable
fun ConnectionScreen(
    connectionState: ConnectionState,
    pairedDevices: List<PairedDeviceInfo>,
    preferences: UserPreferences,
    logs: List<SppLogEntry>,
    hasBtPermissions: Boolean,
    isBtEnabled: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRefreshDevices: () -> Unit,
    onSetFavorite: (PairedDeviceInfo) -> Unit,
    onConnectDevice: (PairedDeviceInfo) -> Unit,
    onToggleConnection: () -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetInterceptHwVolume: (Boolean) -> Unit,
    onSetVolumeStep: (Int) -> Unit,
    onSendManualCommand: (String) -> Unit,
    onClearLogs: () -> Unit,
    onToggleBtAlarm: (Boolean) -> Unit,
    onSaveAlarm: (String, Int, Map<String, Int>, Boolean) -> Unit,
    onSaveAlarmAutomation: (
        proximityEnabled: Boolean?,
        proximityIntervalSec: Int?,
        shakeEnabled: Boolean?,
        shakeSensitivity: Int?,
        shakeCooldownSec: Int?,
        shakeScreenOnOnly: Boolean?,
        disconnectReminder: Boolean?,
        disconnectDelaySec: Int?,
        pauseWhileDriving: Boolean?,
        biometricLock: Boolean?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    alarmTxState: com.kazevel.air.data.AlarmTxState,
    onStartStudyHold: () -> Unit,
    onStopStudyHold: () -> Unit,
    onGetAutoAuthCode: () -> String,
    onToggleBridgeNotifications: (Boolean) -> Unit,
    onToggleBridgePrivacy: (Boolean) -> Unit,
    onToggleBridgeFindPhone: (Boolean) -> Unit,
    onToggleBridgeAutoPark: (Boolean) -> Unit,
    onSaveBridgeAllowedApps: (Set<String>) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onSendClipboard: (String, Boolean) -> Unit,
    onSaveFavoritesJson: (String) -> Unit,
    onSetNavBarStyle: (String) -> Unit = {},
    onSetRadialActions: (String) -> Unit = {},
    onSetRadioTheme: (String) -> Unit = {},
    onSetRadioThemeMode: (String) -> Unit = {},
    onSetRadioScreenDim: (Int, Int) -> Unit = { _, _ -> },
    onSendRadioRecents: () -> Unit = {},
    onSaveTrackingCredentials: (String, String) -> Unit = { _, _ -> },
    radioDeviceId: String = "",
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var manualCmd by remember { mutableStateOf("") }
    val logListState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.animateScrollToItem(logs.lastIndex)
        }
    }

    val isConnected = connectionState is ConnectionState.Connected
    val connectedAddress = (connectionState as? ConnectionState.Connected)?.address

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Conexión y Diagnóstico",
            color = KazevelColors.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold
        )

        if (!hasBtPermissions) {
            MissingPermissionBanner(onRequestPermissions = onRequestPermissions)
        } else if (!isBtEnabled) {
            BluetoothOffBanner(onEnableBluetooth = onEnableBluetooth)
        }

        AlarmSettings(
            preferences = preferences,
            txState = alarmTxState,
            onToggleEnabled = onToggleBtAlarm,
            onSave = onSaveAlarm,
            onSaveAutomation = onSaveAlarmAutomation,
            onRequestPermissions = onRequestPermissions,
            onStartStudyHold = onStartStudyHold,
            onStopStudyHold = onStopStudyHold,
            onGetAutoAuthCode = onGetAutoAuthCode
        )

        PhoneBridgeSettings(
            preferences = preferences,
            onToggleNotifications = onToggleBridgeNotifications,
            onTogglePrivacy = onToggleBridgePrivacy,
            onToggleFindPhone = onToggleBridgeFindPhone,
            onToggleAutoPark = onToggleBridgeAutoPark,
            onSaveAllowedApps = onSaveBridgeAllowedApps,
            onRequestLocationPermission = onRequestLocationPermission
        )

        VehicleSyncAndToolsCard(
            preferences = preferences,
            onRequestBackup = onRequestBackup,
            onRestoreBackup = onRestoreBackup,
            onSendClipboard = onSendClipboard,
            onSaveFavoritesJson = onSaveFavoritesJson
        )

        // 1. Paired Devices Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DISPOSITIVOS EMPAREJADOS",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                IconButton(onClick = onRefreshDevices) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refrescar emparejados",
                        tint = KazevelColors.Cyan
                    )
                }
            }

            if (pairedDevices.isEmpty()) {
                Text(
                    text = if (!hasBtPermissions) "Concede permisos de Bluetooth para ver dispositivos emparejados."
                    else if (!isBtEnabled) "Enciende Bluetooth para listar tu radio emparejado."
                    else "No hay dispositivos Bluetooth emparejados. Empareja tu radio desde Ajustes de Android.",
                    color = KazevelColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pairedDevices.forEach { dev ->
                        val isDevConnected = dev.address.equals(connectedAddress, ignoreCase = true)
                        PairedDeviceRow(
                            device = dev,
                            isConnected = isDevConnected,
                            onToggleFavorite = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSetFavorite(dev)
                            },
                            onConnectClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (isDevConnected) onToggleConnection() else onConnectDevice(dev)
                            }
                        )
                    }
                }
            }
        }

        // 2. Control & Auto-Reconnect Options
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "OPCIONES DE CONTROL",
                color = KazevelColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            OptionSwitchRow(
                title = "Usar botones físicos de volumen",
                subtitle = "Mientras la app esté abierta y conectada, Vol+/Vol− controlan el volumen MCU del radio.",
                checked = preferences.interceptHardwareVolume,
                onCheckedChange = onSetInterceptHwVolume
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = KazevelColors.BorderSubtle)
            Spacer(modifier = Modifier.height(10.dp))

            OptionSwitchRow(
                title = "Auto-reconexión inteligente",
                subtitle = "Conectar al abrir la app y al detectar conexión Bluetooth A2DP con Mi Auto.",
                checked = preferences.autoReconnect,
                onCheckedChange = onSetAutoReconnect
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = KazevelColors.BorderSubtle)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Paso de volumen por toque",
                color = KazevelColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (1..5).forEach { step ->
                    val selected = preferences.volumeStep == step
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) KazevelColors.CyanDim else KazevelColors.CardHighlight,
                        border = BorderStroke(
                            1.dp,
                            if (selected) KazevelColors.Cyan else KazevelColors.BorderSubtle
                        ),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetVolumeStep(step)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "+/−$step",
                                color = if (selected) KazevelColors.Cyan else KazevelColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3. Live SPP Diagnostics Console
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (isConnected) KazevelColors.Emerald.copy(alpha = 0.25f) else KazevelColors.BorderSubtle
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = KazevelColors.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "CONSOLA SPP EN VIVO",
                        color = KazevelColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                IconButton(onClick = onClearLogs) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Limpiar consola",
                        tint = KazevelColors.TextSecondary
                    )
                }
            }

            // Quick test command buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("status", "vol+", "vol-", "apps").forEach { preset ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = KazevelColors.BgDeep,
                        border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendManualCommand(preset)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preset,
                                color = KazevelColors.Cyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Monospace terminal log box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF04070D))
                    .border(1.dp, KazevelColors.BorderSubtle, RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                if (logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Sin tráfico SPP aún.",
                            color = KazevelColors.TextMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    LazyColumn(
                        state = logListState,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logs, key = { it.id }) { entry ->
                            val color = when (entry.direction) {
                                LogDirection.TX -> KazevelColors.Cyan
                                LogDirection.RX -> KazevelColors.Emerald
                                LogDirection.SYS -> KazevelColors.TextSecondary
                            }
                            val prefix = when (entry.direction) {
                                LogDirection.TX -> "→"
                                LogDirection.RX -> "←"
                                LogDirection.SYS -> "•"
                            }
                            Text(
                                text = "[${entry.timestamp}] $prefix ${entry.text}",
                                color = color,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Manual command input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = manualCmd,
                    onValueChange = { manualCmd = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            text = "status, vol+, o JSON…",
                            color = KazevelColors.TextMuted,
                            fontSize = 13.sp
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = KazevelColors.BgDeep,
                        unfocusedContainerColor = KazevelColors.BgDeep,
                        focusedBorderColor = KazevelColors.Cyan,
                        unfocusedBorderColor = KazevelColors.BorderStrong,
                        focusedTextColor = KazevelColors.TextPrimary,
                        unfocusedTextColor = KazevelColors.TextPrimary,
                        cursorColor = KazevelColors.Cyan
                    )
                )
                Button(
                    onClick = {
                        val text = manualCmd.trim()
                        if (text.isNotEmpty()) {
                            onSendManualCommand(text)
                            manualCmd = ""
                        }
                    },
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KazevelColors.Cyan,
                        contentColor = Color(0xFF03151B)
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Enviar comando",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Selector de estilo de barra inferior (Kazevel Air v2.0)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "ESTILO DEL MENÚ INFERIOR",
                color = KazevelColors.Cyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            val styles = listOf(
                "island_radial" to "Isla + Botón '+'" ,
                "island_light" to "Isla con luz",
                "spring_pill" to "Píldora resorte",
                "minimal_dot" to "Línea minimal"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                styles.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (id, label) ->
                            val selected = preferences.navBarStyle == id
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) KazevelColors.CyanDim else KazevelColors.BgDeep,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) KazevelColors.Cyan else KazevelColors.BorderSubtle
                                ),
                                onClick = { onSetNavBarStyle(id) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        color = if (selected) KazevelColors.Cyan else KazevelColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (preferences.navBarStyle == "island_radial") {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "ACCIONES DEL BOTÓN CENTRAL '+'",
                    color = KazevelColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                val opts = buildList {
                    if (preferences.btAlarmEnabled) {
                        add("lock" to "Cerrar")
                        add("unlock" to "Abrir")
                    }
                    add("amp" to "AMP")
                    add("mute" to "Mute")
                    add("park" to "Parqueo")
                    add("waze" to "Mapa")
                    add("night" to "Noche")
                    add("recents" to "Recientes")
                }
                val defaults = if (preferences.btAlarmEnabled) listOf("lock", "mute", "unlock") else listOf("amp", "mute", "park")
                val current = preferences.radialActionsCsv.split(",").filter { it.isNotBlank() }.let {
                    if (it.size == 3) it else defaults
                }.toMutableList()
                listOf("Izquierdo", "Centro", "Derecho").forEachIndexed { slotIdx, slotName ->
                    val activeId = current.getOrElse(slotIdx) { defaults[slotIdx] }
                    val labelMap = opts.toMap()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(slotName, color = KazevelColors.TextSecondary, fontSize = 11.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = KazevelColors.CyanDim,
                                border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.5f)),
                                onClick = {
                                    val ids = opts.map { it.first }
                                    val nextIdx = (ids.indexOf(activeId) + 1) % ids.size
                                    current[slotIdx] = ids[nextIdx]
                                    onSetRadialActions(current.joinToString(","))
                                }
                            ) {
                                Text(
                                    text = "${labelMap[activeId] ?: activeId} ↻",
                                    color = KazevelColors.Cyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Control de Copiloto (cambiar tema y día/noche del radio desde el celular)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "CONTROL DE COPILOTO (RADIO)",
                color = KazevelColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Auto", "day" to "Día", "night" to "Noche").forEach { (mode, lbl) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = KazevelColors.CardHighlight,
                        border = BorderStroke(1.dp, KazevelColors.BorderSubtle),
                        onClick = { onSetRadioThemeMode(mode) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(lbl, color = KazevelColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "sound_stage" to "Sound Stage",
                    "highway" to "Highway",
                    "modular" to "Modular"
                ).forEach { (th, lbl) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = KazevelColors.BgDeep,
                        border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.35f)),
                        onClick = { onSetRadioTheme(th) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(lbl, color = KazevelColors.Cyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Filtro nocturno / brillo del radio",
                color = KazevelColors.TextMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    0 to "Normal",
                    25 to "Suave",
                    45 to "Oscuro",
                    65 to "Ultra"
                ).forEach { (dimPct, lbl) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = KazevelColors.BgDeep,
                        border = BorderStroke(1.dp, KazevelColors.BorderSubtle),
                        onClick = { onSetRadioScreenDim(dimPct, -1) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(lbl, color = KazevelColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
                shape = RoundedCornerShape(10.dp),
                color = KazevelColors.CardHighlight,
                onClick = onSendRadioRecents
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("Abrir apps recientes en el radio", color = KazevelColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Configuración de Rastreo Remoto y Modo Robo
        var trackIdText by remember(preferences.trackingDeviceId, radioDeviceId) {
            mutableStateOf(preferences.trackingDeviceId.ifBlank { radioDeviceId })
        }
        var trackPinText by remember(preferences.trackingPin) {
            mutableStateOf(preferences.trackingPin)
        }
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "RASTREO GPS Y MODO ROBO",
                color = KazevelColors.Pink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = trackIdText,
                    onValueChange = { trackIdText = it.uppercase() },
                    label = { Text("ID del radio", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = trackPinText,
                    onValueChange = { trackPinText = it.filter(Char::isDigit) },
                    label = { Text("PIN dueño", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onSaveTrackingCredentials(trackIdText, trackPinText) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.Pink, contentColor = Color.White)
            ) {
                Text("Guardar datos de rastreo", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }

        Spacer(modifier = Modifier.height(104.dp))
    }
}

@Composable
private fun PairedDeviceRow(
    device: PairedDeviceInfo,
    isConnected: Boolean,
    onToggleFavorite: () -> Unit,
    onConnectClick: () -> Unit
) {
    val borderColor = when {
        isConnected -> KazevelColors.Emerald.copy(alpha = 0.6f)
        device.isFavorite -> KazevelColors.Cyan.copy(alpha = 0.45f)
        else -> KazevelColors.BorderSubtle
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = KazevelColors.BgDeep.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isConnected -> KazevelColors.EmeraldDim
                            device.isFavorite -> KazevelColors.CyanDim
                            else -> KazevelColors.CardHighlight
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isConnected -> Icons.Rounded.BluetoothConnected
                        device.isFavorite -> Icons.Rounded.DirectionsCar
                        else -> Icons.Rounded.Bluetooth
                    },
                    contentDescription = null,
                    tint = when {
                        isConnected -> KazevelColors.Emerald
                        device.isFavorite -> KazevelColors.Cyan
                        else -> KazevelColors.TextSecondary
                    },
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = device.name,
                        color = KazevelColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isFavorite) {
                        StatusPill(
                            label = "Mi Auto",
                            accent = KazevelColors.Cyan,
                            showDot = false
                        )
                    }
                }
                Text(
                    text = device.address,
                    color = KazevelColors.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (device.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "Marcar como Mi Auto",
                    tint = if (device.isFavorite) KazevelColors.Cyan else KazevelColors.TextMuted
                )
            }

            Surface(
                modifier = Modifier.height(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = if (isConnected) KazevelColors.RedDim else KazevelColors.EmeraldDim,
                border = BorderStroke(
                    1.dp,
                    if (isConnected) KazevelColors.Red.copy(alpha = 0.5f)
                    else KazevelColors.Emerald.copy(alpha = 0.5f)
                ),
                onClick = onConnectClick
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isConnected) "Salir" else "Conectar",
                        color = if (isConnected) KazevelColors.Red else KazevelColors.Emerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = KazevelColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = KazevelColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF03151B),
                checkedTrackColor = KazevelColors.Cyan,
                uncheckedThumbColor = KazevelColors.TextSecondary,
                uncheckedTrackColor = KazevelColors.BgDeep,
                uncheckedBorderColor = KazevelColors.BorderStrong
            )
        )
    }
}
