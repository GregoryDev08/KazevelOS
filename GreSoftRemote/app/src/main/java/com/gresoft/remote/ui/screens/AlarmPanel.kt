package com.gresoft.remote.ui.screens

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
import com.gresoft.remote.data.AlarmAction
import com.gresoft.remote.data.AlarmTxState
import com.gresoft.remote.data.UserPreferences
import com.gresoft.remote.ui.components.GlassCard
import com.gresoft.remote.ui.components.StatusPill
import com.gresoft.remote.ui.theme.GreSoftColors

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
        is AlarmTxState.Sending -> "Enviando ${txState.label}…" to GreSoftColors.Cyan
        is AlarmTxState.Sent -> "Señal enviada" to GreSoftColors.Emerald
        is AlarmTxState.Error -> txState.message to GreSoftColors.Red
        AlarmTxState.Idle -> when {
            !hasBtPermissions -> "Falta permiso BLE" to GreSoftColors.Amber
            !isBtEnabled -> "Bluetooth apagado" to GreSoftColors.Amber
            !hasValidCode -> "Sin código" to GreSoftColors.Red
            else -> "Listo · BLE" to GreSoftColors.Emerald
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = when (txState) {
            is AlarmTxState.Sending -> GreSoftColors.Cyan.copy(alpha = 0.6f)
            is AlarmTxState.Sent -> GreSoftColors.Emerald.copy(alpha = 0.55f)
            is AlarmTxState.Error -> GreSoftColors.Red.copy(alpha = 0.55f)
            AlarmTxState.Idle -> GreSoftColors.BorderSubtle
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ALARMA DEL VEHÍCULO",
                color = GreSoftColors.TextSecondary,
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
                accent = GreSoftColors.Pink,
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
                accent = GreSoftColors.Emerald,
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
                accent = GreSoftColors.Cyan,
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
                accent = GreSoftColors.Amber,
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
            color = GreSoftColors.CardHighlight,
            border = BorderStroke(1.dp, GreSoftColors.BorderStrong),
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
                    tint = if (ready) GreSoftColors.TextSecondary else GreSoftColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Modo silencio",
                    color = if (ready) GreSoftColors.TextPrimary else GreSoftColors.TextMuted,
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
                color = GreSoftColors.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = GreSoftColors.Cyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Ajustes",
                    color = GreSoftColors.Cyan,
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
    val activeAccent = if (enabled) accent else GreSoftColors.TextMuted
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
                color = if (enabled) GreSoftColors.TextPrimary else GreSoftColors.TextMuted,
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
    onRequestPermissions: () -> Unit,
    onStartStudyHold: () -> Unit,
    onStopStudyHold: () -> Unit,
    onGetAutoAuthCode: () -> String
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var editing by remember { mutableStateOf(false) }
    var holdingStudy by remember { mutableStateOf(false) }

    val codeDisplay = preferences.alarmAuthCodeHex.ifBlank { "Sin código" }
    val hasValidCode = preferences.alarmAuthCodeHex.matches(Regex("[0-9a-fA-F]{10}"))

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = when {
            !preferences.btAlarmEnabled -> GreSoftColors.BorderSubtle
            hasValidCode -> GreSoftColors.Cyan.copy(alpha = 0.28f)
            else -> GreSoftColors.Amber.copy(alpha = 0.4f)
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
                    tint = if (preferences.btAlarmEnabled) GreSoftColors.Cyan else GreSoftColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Alarma vehicular (BLE)",
                        color = GreSoftColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Opcional · Desactivada por defecto",
                        color = GreSoftColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            Switch(
                checked = preferences.btAlarmEnabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF041016),
                    checkedTrackColor = GreSoftColors.Emerald
                )
            )
        }

        if (!preferences.btAlarmEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Activa esta opción solo si tu vehículo tiene módulo de alarma Bluetooth compatible (Car-Alarm).",
                color = GreSoftColors.TextSecondary,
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
            color = GreSoftColors.BgDeep,
            border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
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
                        color = GreSoftColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = codeDisplay.chunked(2).joinToString(" "),
                        color = GreSoftColors.Cyan,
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
                        tint = if (hasValidCode) GreSoftColors.TextPrimary else GreSoftColors.TextMuted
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
            color = GreSoftColors.TextSecondary,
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
                        if (holdingStudy) listOf(GreSoftColors.Amber, GreSoftColors.Pink)
                        else listOf(GreSoftColors.Cyan.copy(alpha = 0.85f), GreSoftColors.Emerald.copy(alpha = 0.85f))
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

        // Switch rápido: permitir control desde GreSoft Launcher (radio)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Control desde el radio (Launcher)",
                    color = GreSoftColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Habilita los botones Abrir/Cerrar y el menú en GreSoft Launcher.",
                    color = GreSoftColors.TextMuted,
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
                    checkedTrackColor = GreSoftColors.Emerald
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { editing = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = GreSoftColors.Cyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Editar / Avanzado", color = GreSoftColors.TextPrimary, fontSize = 12.sp)
            }
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreSoftColors.CyanDim,
                    contentColor = GreSoftColors.Cyan
                )
            ) {
                Text("Permisos BLE", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
        focusedBorderColor = GreSoftColors.Cyan,
        unfocusedBorderColor = GreSoftColors.BorderStrong,
        focusedLabelColor = GreSoftColors.Cyan,
        unfocusedLabelColor = GreSoftColors.TextSecondary,
        focusedTextColor = GreSoftColors.TextPrimary,
        unfocusedTextColor = GreSoftColors.TextPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GreSoftColors.BgElevated,
        title = {
            Text(
                text = "Ajustes de alarma",
                color = GreSoftColors.TextPrimary,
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
                    color = GreSoftColors.TextSecondary,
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
                        tint = GreSoftColors.Cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Generar código automático del teléfono", color = GreSoftColors.Cyan, fontSize = 12.sp)
                }

                HorizontalDivider(color = GreSoftColors.BorderSubtle)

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
                        color = GreSoftColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = GreSoftColors.TextSecondary
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Valores de fábrica idénticos a Car-Alarm v1.1.4. Cámbialos solo si tu módulo usa otros códigos.",
                            color = GreSoftColors.TextMuted,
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
                                supportingText = { Text(action.description, color = GreSoftColors.TextMuted, fontSize = 11.sp) },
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
                            Text("Restaurar comandos de fábrica", color = GreSoftColors.Amber, fontSize = 12.sp)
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
                Text("Guardar", color = if (valid) GreSoftColors.Cyan else GreSoftColors.TextMuted, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = GreSoftColors.TextSecondary)
            }
        }
    )
}
