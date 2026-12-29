package com.gresoft.remote.ui.screens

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
import com.gresoft.remote.data.ConnectionState
import com.gresoft.remote.data.LogDirection
import com.gresoft.remote.data.PairedDeviceInfo
import com.gresoft.remote.data.SppLogEntry
import com.gresoft.remote.data.UserPreferences
import com.gresoft.remote.ui.components.BluetoothOffBanner
import com.gresoft.remote.ui.components.GlassCard
import com.gresoft.remote.ui.components.MissingPermissionBanner
import com.gresoft.remote.ui.components.StatusPill
import com.gresoft.remote.ui.theme.GreSoftColors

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
    alarmTxState: com.gresoft.remote.data.AlarmTxState,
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
            color = GreSoftColors.TextPrimary,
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
                    color = GreSoftColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                IconButton(onClick = onRefreshDevices) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refrescar emparejados",
                        tint = GreSoftColors.Cyan
                    )
                }
            }

            if (pairedDevices.isEmpty()) {
                Text(
                    text = if (!hasBtPermissions) "Concede permisos de Bluetooth para ver dispositivos emparejados."
                    else if (!isBtEnabled) "Enciende Bluetooth para listar tu radio emparejado."
                    else "No hay dispositivos Bluetooth emparejados. Empareja tu radio desde Ajustes de Android.",
                    color = GreSoftColors.TextSecondary,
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
                color = GreSoftColors.TextSecondary,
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
            HorizontalDivider(color = GreSoftColors.BorderSubtle)
            Spacer(modifier = Modifier.height(10.dp))

            OptionSwitchRow(
                title = "Auto-reconexión inteligente",
                subtitle = "Conectar al abrir la app y al detectar conexión Bluetooth A2DP con Mi Auto.",
                checked = preferences.autoReconnect,
                onCheckedChange = onSetAutoReconnect
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = GreSoftColors.BorderSubtle)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Paso de volumen por toque",
                color = GreSoftColors.TextPrimary,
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
                        color = if (selected) GreSoftColors.CyanDim else GreSoftColors.CardHighlight,
                        border = BorderStroke(
                            1.dp,
                            if (selected) GreSoftColors.Cyan else GreSoftColors.BorderSubtle
                        ),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetVolumeStep(step)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "+/−$step",
                                color = if (selected) GreSoftColors.Cyan else GreSoftColors.TextSecondary,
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
            borderColor = if (isConnected) GreSoftColors.Emerald.copy(alpha = 0.25f) else GreSoftColors.BorderSubtle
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
                        tint = GreSoftColors.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "CONSOLA SPP EN VIVO",
                        color = GreSoftColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                IconButton(onClick = onClearLogs) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Limpiar consola",
                        tint = GreSoftColors.TextSecondary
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
                        color = GreSoftColors.BgDeep,
                        border = BorderStroke(1.dp, GreSoftColors.BorderStrong),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendManualCommand(preset)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preset,
                                color = GreSoftColors.Cyan,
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
                    .border(1.dp, GreSoftColors.BorderSubtle, RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                if (logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Sin tráfico SPP aún.",
                            color = GreSoftColors.TextMuted,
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
                                LogDirection.TX -> GreSoftColors.Cyan
                                LogDirection.RX -> GreSoftColors.Emerald
                                LogDirection.SYS -> GreSoftColors.TextSecondary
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
                            color = GreSoftColors.TextMuted,
                            fontSize = 13.sp
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GreSoftColors.BgDeep,
                        unfocusedContainerColor = GreSoftColors.BgDeep,
                        focusedBorderColor = GreSoftColors.Cyan,
                        unfocusedBorderColor = GreSoftColors.BorderStrong,
                        focusedTextColor = GreSoftColors.TextPrimary,
                        unfocusedTextColor = GreSoftColors.TextPrimary,
                        cursorColor = GreSoftColors.Cyan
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
                        containerColor = GreSoftColors.Cyan,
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

        Spacer(modifier = Modifier.height(8.dp))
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
        isConnected -> GreSoftColors.Emerald.copy(alpha = 0.6f)
        device.isFavorite -> GreSoftColors.Cyan.copy(alpha = 0.45f)
        else -> GreSoftColors.BorderSubtle
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = GreSoftColors.BgDeep.copy(alpha = 0.72f),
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
                            isConnected -> GreSoftColors.EmeraldDim
                            device.isFavorite -> GreSoftColors.CyanDim
                            else -> GreSoftColors.CardHighlight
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
                        isConnected -> GreSoftColors.Emerald
                        device.isFavorite -> GreSoftColors.Cyan
                        else -> GreSoftColors.TextSecondary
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
                        color = GreSoftColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isFavorite) {
                        StatusPill(
                            label = "Mi Auto",
                            accent = GreSoftColors.Cyan,
                            showDot = false
                        )
                    }
                }
                Text(
                    text = device.address,
                    color = GreSoftColors.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (device.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "Marcar como Mi Auto",
                    tint = if (device.isFavorite) GreSoftColors.Cyan else GreSoftColors.TextMuted
                )
            }

            Surface(
                modifier = Modifier.height(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = if (isConnected) GreSoftColors.RedDim else GreSoftColors.EmeraldDim,
                border = BorderStroke(
                    1.dp,
                    if (isConnected) GreSoftColors.Red.copy(alpha = 0.5f)
                    else GreSoftColors.Emerald.copy(alpha = 0.5f)
                ),
                onClick = onConnectClick
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isConnected) "Salir" else "Conectar",
                        color = if (isConnected) GreSoftColors.Red else GreSoftColors.Emerald,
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
                color = GreSoftColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = GreSoftColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF03151B),
                checkedTrackColor = GreSoftColors.Cyan,
                uncheckedThumbColor = GreSoftColors.TextSecondary,
                uncheckedTrackColor = GreSoftColors.BgDeep,
                uncheckedBorderColor = GreSoftColors.BorderStrong
            )
        )
    }
}
