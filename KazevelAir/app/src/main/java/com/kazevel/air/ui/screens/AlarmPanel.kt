package com.kazevel.air.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.data.AlarmAction
import com.kazevel.air.data.AlarmTxState
import com.kazevel.air.data.UserPreferences
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.components.StatusPill
import com.kazevel.air.ui.theme.KazevelColors

@Composable
fun AlarmPanel(
    preferences: UserPreferences,
    txState: AlarmTxState,
    hasBtPermissions: Boolean,
    isBtEnabled: Boolean,
    onSend: (AlarmAction) -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val hasValidCode = preferences.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))
    val ready = hasValidCode && hasBtPermissions && isBtEnabled

    val (pillLabel, pillColor) = when (txState) {
        is AlarmTxState.Sending -> "Enviando ${txState.label}…" to KazevelColors.Cyan
        is AlarmTxState.Sent -> "Señal enviada" to KazevelColors.Emerald
        is AlarmTxState.Error -> txState.message to KazevelColors.Red
        AlarmTxState.Idle -> when {
            !hasBtPermissions -> "Falta permiso BLE" to KazevelColors.Amber
            !isBtEnabled -> "Bluetooth apagado" to KazevelColors.Amber
            !hasValidCode -> "Sin código" to KazevelColors.Red
            else -> "Listo · BLE" to KazevelColors.Emerald
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = when (txState) {
            is AlarmTxState.Sending -> KazevelColors.Cyan.copy(alpha = 0.6f)
            is AlarmTxState.Sent -> KazevelColors.Emerald.copy(alpha = 0.55f)
            is AlarmTxState.Error -> KazevelColors.Red.copy(alpha = 0.55f)
            AlarmTxState.Idle -> KazevelColors.BorderSubtle
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ALARMA DEL VEHÍCULO",
                color = KazevelColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            StatusPill(
                label = pillLabel,
                accent = pillColor,
                showDot = true
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Grid 2x2: Cerrar / Abrir / Maletero / Alarma
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AlarmTileButton(
                label = "Cerrar",
                icon = Icons.Rounded.Lock,
                accent = KazevelColors.Pink,
                enabled = ready,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSend(AlarmAction.LOCK)
                }
            )
            AlarmTileButton(
                label = "Abrir",
                icon = Icons.Rounded.LockOpen,
                accent = KazevelColors.Emerald,
                enabled = ready,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSend(AlarmAction.UNLOCK)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AlarmTileButton(
                label = "Maletero",
                icon = Icons.Rounded.DirectionsCar,
                accent = KazevelColors.Cyan,
                enabled = ready,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSend(AlarmAction.TRUNK)
                }
            )
            AlarmTileButton(
                label = "Alarma",
                icon = Icons.Rounded.NotificationsActive,
                accent = KazevelColors.Amber,
                enabled = ready,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSend(AlarmAction.FIND)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Acción secundaria: Silenciar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            color = KazevelColors.CardHighlight,
            border = BorderStroke(1.dp, KazevelColors.BorderStrong),
            enabled = ready,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSend(AlarmAction.MUTE)
            }
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "Silenciar alarma",
                    tint = if (ready) KazevelColors.TextSecondary else KazevelColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Modo silencio",
                    color = if (ready) KazevelColors.TextPrimary else KazevelColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Señal BLE unidireccional (el módulo no confirma puertas).",
                color = KazevelColors.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = KazevelColors.Cyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Ajustes",
                    color = KazevelColors.Cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun AlarmTileButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val activeAccent = if (enabled) accent else KazevelColors.TextMuted
    Surface(
        modifier = modifier.height(78.dp),
        shape = RoundedCornerShape(18.dp),
        color = activeAccent.copy(alpha = if (enabled) 0.14f else 0.06f),
        border = BorderStroke(
            width = if (enabled) 1.25.dp else 1.dp,
            color = activeAccent.copy(alpha = if (enabled) 0.55f else 0.22f)
        ),
        enabled = enabled,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(activeAccent.copy(alpha = if (enabled) 0.22f else 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = activeAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                color = if (enabled) KazevelColors.TextPrimary else KazevelColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AlarmSettings(
    preferences: UserPreferences,
    txState: AlarmTxState,
    onToggleEnabled: (Boolean) -> Unit,
    onSave: (String, Int, Map<String, Int>, Boolean) -> Unit,
    onSaveAutomation: (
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
    onRequestPermissions: () -> Unit,
    onStartStudyHold: () -> Unit,
    onStopStudyHold: () -> Unit,
    onGetAutoAuthCode: () -> String
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var editing by remember { mutableStateOf(false) }
    var holdingStudy by remember { mutableStateOf(false) }
    var showAutoSection by remember { mutableStateOf(false) }

    val codeDisplay = preferences.alarmAuthCodeHex.ifBlank { "Sin código" }
    val hasValidCode = preferences.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = when {
            !preferences.btAlarmEnabled -> KazevelColors.BorderSubtle
            hasValidCode -> KazevelColors.Cyan.copy(alpha = 0.28f)
            else -> KazevelColors.Amber.copy(alpha = 0.4f)
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (preferences.btAlarmEnabled) KazevelColors.Cyan else KazevelColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Alarma vehicular (BLE)",
                        color = KazevelColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Opcional · Desactivada por defecto",
                        color = KazevelColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            Switch(
                checked = preferences.btAlarmEnabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF041016),
                    checkedTrackColor = KazevelColors.Emerald
                )
            )
        }

        if (!preferences.btAlarmEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Activa esta opción solo si tu vehículo tiene módulo de alarma Bluetooth compatible (Car-Alarm).",
                color = KazevelColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            return@GlassCard
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Código de autorización visible y copiable
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = KazevelColors.BgDeep,
            border = BorderStroke(1.dp, KazevelColors.BorderStrong)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CÓDIGO DE AUTORIZACIÓN",
                        color = KazevelColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = codeDisplay.chunked(2).joinToString(" "),
                        color = KazevelColors.Cyan,
                        fontSize = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                IconButton(
                    enabled = hasValidCode,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Código Alarma", preferences.alarmAuthCodeHex))
                        Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copiar código",
                        tint = if (hasValidCode) KazevelColors.TextPrimary else KazevelColors.TextMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Instrucciones y botón real "Código de estudio" (mantener pulsado como en Car-Alarm)
        Text(
            text = "Cómo vincular con tu alarma:\n" +
                "1. Acércate al carro con Bluetooth encendido.\n" +
                "2. Pon el módulo físico en modo aprendizaje.\n" +
                "3. Mantén pulsado el botón inferior 1–2 s hasta oír confirmación.",
            color = KazevelColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        if (holdingStudy) listOf(KazevelColors.Amber, KazevelColors.Pink)
                        else listOf(KazevelColors.Cyan.copy(alpha = 0.85f), KazevelColors.Emerald.copy(alpha = 0.85f))
                    )
                )
                .pointerInput(hasValidCode) {
                    if (!hasValidCode) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown()
                        holdingStudy = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStartStudyHold()
                        waitForUpOrCancellation()
                        holdingStudy = false
                        onStopStudyHold()
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = null,
                    tint = Color(0xFF041016),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        holdingStudy -> "Transmitiendo código de estudio…"
                        txState is AlarmTxState.Sent && txState.label == AlarmAction.STUDY.label -> "Código de estudio enviado"
                        else -> "Mantener: Enviar código de estudio"
                    },
                    color = Color(0xFF041016),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Switch rápido: permitir control desde Kazevel OS (radio)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Control desde el radio (Launcher)",
                    color = KazevelColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Habilita los botones Abrir/Cerrar y el menú en Kazevel OS.",
                    color = KazevelColors.TextMuted,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = preferences.alarmFromRadio,
                onCheckedChange = { enabled ->
                    onSave(preferences.alarmAuthCodeHex, preferences.alarmBurstMs, preferences.alarmCommands, enabled)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF041016),
                    checkedTrackColor = KazevelColors.Emerald
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val act = context as? android.app.Activity
                    if (preferences.alarmBiometricLock && act != null) {
                        com.kazevel.air.data.BiometricAuthHelper.authenticate(
                            activity = act,
                            title = "Ajustes de alarma",
                            subtitle = "Confirma tu identidad para ver o editar el código.",
                            onSuccess = { editing = true },
                            onFailure = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        )
                    } else {
                        editing = true
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KazevelColors.BorderStrong)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = KazevelColors.Cyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Avanzado",
                    color = KazevelColors.TextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KazevelColors.CyanDim,
                    contentColor = KazevelColors.Cyan
                )
            ) {
                Text(
                    text = "Permisos BLE",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = KazevelColors.BorderSubtle)
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showAutoSection = !showAutoSection }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Automatización y seguridad",
                color = KazevelColors.Cyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Icon(
                imageVector = if (showAutoSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = KazevelColors.Cyan
            )
        }

        AnimatedVisibility(visible = showAutoSection) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                AlarmAutoSwitch(
                    title = "Apertura por aproximación (0xE0)",
                    subtitle = "Emite presencia periódica para que el módulo del carro desbloquee al acercarte.",
                    checked = preferences.alarmProximityEnabled,
                    onCheckedChange = { onSaveAutomation(it, null, null, null, null, null, null, null, null, null) }
                )
                if (preferences.alarmProximityEnabled) {
                    ChipOptionRow(
                        label = "Intervalo:",
                        options = listOf(1 to "1 s", 2 to "2 s", 3 to "3 s"),
                        selected = preferences.alarmProximityIntervalSec,
                        onSelect = { onSaveAutomation(null, it, null, null, null, null, null, null, null, null) }
                    )
                }

                AlarmAutoSwitch(
                    title = "Control por agitación (0xD0)",
                    subtitle = "Sacude el teléfono dos veces rápido para enviar la señal de agitación.",
                    checked = preferences.alarmShakeEnabled,
                    onCheckedChange = { onSaveAutomation(null, null, it, null, null, null, null, null, null, null) }
                )
                if (preferences.alarmShakeEnabled) {
                    ChipOptionRow(
                        label = "Sensibilidad:",
                        options = listOf(0 to "Baja", 1 to "Media", 2 to "Alta"),
                        selected = preferences.alarmShakeSensitivity,
                        onSelect = { onSaveAutomation(null, null, null, it, null, null, null, null, null, null) }
                    )
                    ChipOptionRow(
                        label = "Cooldown:",
                        options = listOf(2 to "2 s", 3 to "3 s", 5 to "5 s"),
                        selected = preferences.alarmShakeCooldownSec,
                        onSelect = { onSaveAutomation(null, null, null, null, it, null, null, null, null, null) }
                    )
                    AlarmAutoSwitch(
                        title = "Solo con pantalla encendida",
                        subtitle = "Evita disparos falsos cuando caminas con el celular en el bolsillo.",
                        checked = preferences.alarmShakeScreenOnOnly,
                        onCheckedChange = { onSaveAutomation(null, null, null, null, null, it, null, null, null, null) }
                    )
                }

                AlarmAutoSwitch(
                    title = "Pausar en movimiento (> 5 km/h)",
                    subtitle = "Detiene aproximación y agitación automáticamente mientras manejas.",
                    checked = preferences.alarmPauseWhileDriving,
                    onCheckedChange = { onSaveAutomation(null, null, null, null, null, null, null, null, it, null) }
                )

                AlarmAutoSwitch(
                    title = "Recordatorio al bajarme del carro",
                    subtitle = "Avisa si te desconectas del radio sin haber pulsado Cerrar.",
                    checked = preferences.alarmDisconnectReminder,
                    onCheckedChange = { onSaveAutomation(null, null, null, null, null, null, it, null, null, null) }
                )
                if (preferences.alarmDisconnectReminder) {
                    ChipOptionRow(
                        label = "Esperar:",
                        options = listOf(30 to "30 s", 60 to "60 s", 120 to "2 min"),
                        selected = preferences.alarmDisconnectDelaySec,
                        onSelect = { onSaveAutomation(null, null, null, null, null, null, null, it, null, null) }
                    )
                }

                AlarmAutoSwitch(
                    title = "Bloqueo biométrico (Huella / PIN)",
                    subtitle = "Pide huella o PIN antes de Abrir, Maletero o editar el código.",
                    checked = preferences.alarmBiometricLock,
                    onCheckedChange = { onSaveAutomation(null, null, null, null, null, null, null, null, null, it) }
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = KazevelColors.BgDeep.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, KazevelColors.BorderSubtle)
                ) {
                    Text(
                        text = "Tip Samsung / Android: desliza la barra rápida dos veces → Editar botones y agrega \"Abrir Auto\" y \"Cerrar Auto\" junto a Wi-Fi y Bluetooth.",
                        color = KazevelColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }

    if (editing) {
        AlarmSettingsDialog(
            preferences = preferences,
            onGetAutoAuthCode = onGetAutoAuthCode,
            onDismiss = { editing = false },
            onSave = { auth, burst, commands, remote ->
                onSave(auth, burst, commands, remote)
                editing = false
            }
        )
    }
}

@Composable
private fun AlarmAutoSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = KazevelColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = KazevelColors.TextMuted, fontSize = 11.sp, lineHeight = 14.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF041016),
                checkedTrackColor = KazevelColors.Emerald
            )
        )
    }
}

@Composable
private fun ChipOptionRow(
    label: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = KazevelColors.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.width(78.dp))
        options.forEach { (value, text) ->
            val isSel = selected == value
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSel) KazevelColors.CyanDim else KazevelColors.BgDeep,
                border = BorderStroke(1.dp, if (isSel) KazevelColors.Cyan else KazevelColors.BorderSubtle),
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f)
            ) {
                Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = text,
                        color = if (isSel) KazevelColors.Cyan else KazevelColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmSettingsDialog(
    preferences: UserPreferences,
    onGetAutoAuthCode: () -> String,
    onDismiss: () -> Unit,
    onSave: (String, Int, Map<String, Int>, Boolean) -> Unit
) {
    var auth by remember { mutableStateOf(preferences.alarmAuthCodeHex) }
    var burst by remember { mutableStateOf(preferences.alarmBurstMs.toString()) }
    var remote by remember { mutableStateOf(preferences.alarmFromRadio) }
    var commands by remember {
        mutableStateOf(AlarmAction.values().associate { action ->
            action.wire to "%02X".format(preferences.alarmCommands[action.wire] ?: action.defaultByte)
        })
    }
    var showAdvanced by remember { mutableStateOf(false) }

    val parsedCommands = commands.mapNotNull { (k, v) ->
        if (v.matches(Regex("[0-9a-fA-F]{2}"))) k to v.toInt(16) else null
    }.toMap()
    val duration = burst.toIntOrNull()
    val authValid = auth.matches(Regex("[0-9a-fA-F]{10}"))
    val valid = authValid && duration != null && duration in 300..5000 && parsedCommands.size == AlarmAction.values().size

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = KazevelColors.Cyan,
        unfocusedBorderColor = KazevelColors.BorderStrong,
        focusedLabelColor = KazevelColors.Cyan,
        unfocusedLabelColor = KazevelColors.TextSecondary,
        focusedTextColor = KazevelColors.TextPrimary,
        unfocusedTextColor = KazevelColors.TextPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KazevelColors.BgElevated,
        title = {
            Text(
                text = "Ajustes de alarma",
                color = KazevelColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Puedes usar el código generado automáticamente o pegar el mismo código que muestra tu app Car-Alarm (Ajustes → Authorization Code) para no re-vincular el carro.",
                    color = KazevelColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                OutlinedTextField(
                    value = auth,
                    onValueChange = { auth = it.filter { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }.uppercase().take(10) },
                    label = { Text("Código de autorización (10 hex)") },
                    singleLine = true,
                    isError = !authValid,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                TextButton(
                    onClick = { auth = onGetAutoAuthCode() }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = KazevelColors.Cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Generar código automático del teléfono", color = KazevelColors.Cyan, fontSize = 12.sp)
                }

                HorizontalDivider(color = KazevelColors.BorderSubtle)

                // Sección avanzada colapsada por defecto
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Avanzado (códigos hex y ráfaga)",
                        color = KazevelColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = KazevelColors.TextSecondary
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Valores de fábrica idénticos a Car-Alarm v1.1.4. Cámbialos solo si tu módulo usa otros códigos.",
                            color = KazevelColors.TextMuted,
                            fontSize = 11.sp
                        )

                        OutlinedTextField(
                            value = burst,
                            onValueChange = { burst = it.filter(Char::isDigit).take(4) },
                            label = { Text("Duración de ráfaga (300–5000 ms)") },
                            singleLine = true,
                            isError = duration == null || duration !in 300..5000,
                            colors = fieldColors,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        AlarmAction.values().forEach { action ->
                            val hexVal = commands[action.wire].orEmpty()
                            OutlinedTextField(
                                value = hexVal,
                                onValueChange = { raw ->
                                    val clean = raw.filter { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }.uppercase().take(2)
                                    commands = commands + (action.wire to clean)
                                },
                                label = { Text("${action.label} (def: 0x%02X)".format(action.defaultByte)) },
                                supportingText = { Text(action.description, color = KazevelColors.TextMuted, fontSize = 11.sp) },
                                singleLine = true,
                                isError = !hexVal.matches(Regex("[0-9a-fA-F]{2}")),
                                colors = fieldColors,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        TextButton(
                            onClick = {
                                burst = "350"
                                commands = AlarmAction.values().associate { it.wire to "%02X".format(it.defaultByte) }
                            }
                        ) {
                            Text("Restaurar comandos de fábrica", color = KazevelColors.Amber, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onSave(auth, duration!!, parsedCommands, remote) }
            ) {
                Text("Guardar", color = if (valid) KazevelColors.Cyan else KazevelColors.TextMuted, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = KazevelColors.TextSecondary)
            }
        }
    )
}
