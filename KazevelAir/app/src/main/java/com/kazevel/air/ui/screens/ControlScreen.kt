package com.kazevel.air.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.data.ConnectionState
import com.kazevel.air.data.RadioStatus
import com.kazevel.air.data.UserPreferences
import com.kazevel.air.ui.components.BluetoothOffBanner
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.components.MissingPermissionBanner
import com.kazevel.air.ui.components.NoFavoriteBanner
import com.kazevel.air.ui.components.StatusPill
import com.kazevel.air.ui.components.VolumeDial
import com.kazevel.air.ui.theme.KazevelColors
import java.text.NumberFormat
import java.util.Locale

@Composable
fun ControlScreen(
    connectionState: ConnectionState,
    status: RadioStatus,
    preferences: UserPreferences,
    hasBtPermissions: Boolean,
    isBtEnabled: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenConnectionTab: () -> Unit,
    onToggleConnection: () -> Unit,
    onAlarm: (com.kazevel.air.data.AlarmAction) -> Unit,
    alarmTxState: com.kazevel.air.data.AlarmTxState,
    isFindPhoneRinging: Boolean,
    onStopFindPhone: () -> Unit,
    onSaveParkedHere: () -> Unit,
    onOpenParked: () -> Unit,
    onUpdateVehicle: (Long?, Float?) -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeSet: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleAmp: () -> Unit,
    onLoudness: () -> Unit,
    onOpenEq: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSelectSource: (String) -> Unit,
    onSwitchSourceAB: () -> Unit,
    onRadioStep: (Int) -> Unit,
    onRadioSeek: (Int) -> Unit,
    onTuneRadioFreq: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isConnected = connectionState is ConnectionState.Connected
    var showTuneDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header + Connection CTA
        ConnectionHeaderCard(
            connectionState = connectionState,
            favoriteName = preferences.favoriteName,
            onToggleConnection = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleConnection()
            }
        )

        if (isFindPhoneRinging) {
            FindPhoneRingingBanner(onStop = onStopFindPhone)
        }

        if (preferences.btAlarmEnabled) {
            AlarmPanel(
                preferences = preferences,
                txState = alarmTxState,
                hasBtPermissions = hasBtPermissions,
                isBtEnabled = isBtEnabled,
                onSend = onAlarm,
                onOpenSettings = onOpenConnectionTab
            )
        }

        // Smart setup banners
        if (!hasBtPermissions) {
            MissingPermissionBanner(onRequestPermissions = onRequestPermissions)
        } else if (!isBtEnabled) {
            BluetoothOffBanner(onEnableBluetooth = onEnableBluetooth)
        } else if (preferences.favoriteAddress.isBlank() && !isConnected) {
            NoFavoriteBanner(onOpenConnectionTab = onOpenConnectionTab)
        }

        // 2. Hero MCU Volume Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (status.muted) KazevelColors.Pink.copy(alpha = 0.45f)
            else if (isConnected) KazevelColors.Cyan.copy(alpha = 0.28f)
            else KazevelColors.BorderSubtle
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VOLUMEN DEL RADIO",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                if (preferences.interceptHardwareVolume) {
                    StatusPill(
                        label = "Botones Vol+/− activos",
                        accent = KazevelColors.Cyan,
                        showDot = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                VolumeDial(
                    volume = status.vol,
                    maxVolume = status.maxVol,
                    muted = status.muted,
                    mcuAvailable = status.mcu,
                    enabled = isConnected,
                    size = 242.dp,
                    onVolumePreview = { previewVal -> onVolumeSet(previewVal) },
                    onVolumeCommit = { newVal -> onVolumeSet(newVal) }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Tactile − / MUTE / + buttons (>= 56dp touch height)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Volume Down
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = KazevelColors.CardHighlight,
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onVolumeDown()
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Bajar volumen",
                            tint = KazevelColors.TextPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                        if (preferences.volumeStep > 1) {
                            Text(
                                text = "${preferences.volumeStep}",
                                color = KazevelColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Mute / Unmute
                Surface(
                    modifier = Modifier
                        .weight(1.15f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = if (status.muted) KazevelColors.Pink.copy(alpha = 0.22f) else KazevelColors.CardHighlight,
                    border = BorderStroke(
                        1.dp,
                        if (status.muted) KazevelColors.Pink else KazevelColors.BorderStrong
                    ),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleMute()
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (status.muted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = if (status.muted) "Quitar silencio" else "Silenciar",
                            tint = if (status.muted) KazevelColors.Pink else KazevelColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (status.muted) "SONIDO" else "MUTE",
                            color = if (status.muted) KazevelColors.Pink else KazevelColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }

                // Volume Up
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = KazevelColors.CyanDim,
                    border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.55f)),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onVolumeUp()
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Subir volumen",
                            tint = KazevelColors.Cyan,
                            modifier = Modifier.size(26.dp)
                        )
                        if (preferences.volumeStep > 1) {
                            Text(
                                text = "${preferences.volumeStep}",
                                color = KazevelColors.Cyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 2b. Car Audio Remote Card (AMP ON/OFF, Loudness, EQ)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (status.ampOn && isConnected) KazevelColors.Emerald.copy(alpha = 0.45f)
            else KazevelColors.BorderSubtle
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CAR AUDIO · POTENCIA",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                StatusPill(
                    label = if (status.speedKmh > 0) "${status.speedKmh} km/h"
                    else if (status.ampOn) "AMP ON" else "AMP OFF",
                    accent = if (status.ampOn) KazevelColors.Emerald else KazevelColors.Red,
                    showDot = true
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (status.ampOn) KazevelColors.EmeraldDim else KazevelColors.RedDim,
                    border = BorderStroke(
                        1.dp,
                        if (status.ampOn) KazevelColors.Emerald.copy(alpha = 0.65f)
                        else KazevelColors.Red.copy(alpha = 0.65f)
                    ),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleAmp()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (status.ampOn) "AMP ENCENDIDO" else "AMP APAGADO",
                            color = if (status.ampOn) KazevelColors.Emerald else KazevelColors.Red,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = KazevelColors.CardHighlight,
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenEq()
                    }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Ecualizador",
                            tint = KazevelColors.Cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "EQ",
                            color = KazevelColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = KazevelColors.CardHighlight,
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLoudness()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "LOUD",
                            color = KazevelColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 3. Media Player & Source Switcher Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "REPRODUCTOR Y FUENTES",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                StatusPill(
                    label = status.sourceLabel.ifBlank { "Sin fuente" },
                    accent = if (status.playing) KazevelColors.Emerald else KazevelColors.Cyan,
                    showDot = true
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Track Info Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(KazevelColors.CyanDim, KazevelColors.PinkDim)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (status.source == "radio") Icons.Rounded.Radio else Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (status.playing) KazevelColors.Cyan else KazevelColors.TextSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = status.title.ifBlank { "Sin reproducción activa" },
                        color = KazevelColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = status.artist.ifBlank {
                            if (status.radio.isNotBlank() && status.source == "radio") status.radio
                            else "Esperando datos del radio"
                        },
                        color = KazevelColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Big Transport Controls (>= 58dp touch target)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = KazevelColors.CardHighlight,
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPrev()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Anterior",
                            tint = KazevelColors.TextPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Hero Play/Pause
                Box(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(62.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(KazevelColors.Cyan, Color(0xFF0EA5E9), KazevelColors.Pink)
                            )
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (status.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (status.playing) "Pausa" else "Reproducir",
                        tint = Color(0xFF050B14),
                        modifier = Modifier.size(34.dp)
                    )
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = KazevelColors.CardHighlight,
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNext()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Siguiente",
                            tint = KazevelColors.TextPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Source Pills (BT, Local, Radio, App)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourceChip("bt", "BT", status.source == "bt", Modifier.weight(1f)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectSource("bt")
                }
                SourceChip("local", "Local", status.source == "local", Modifier.weight(1f)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectSource("local")
                }
                SourceChip("radio", "Radio", status.source == "radio", Modifier.weight(1f)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectSource("radio")
                }
                SourceChip("app", "App", status.source == "app", Modifier.weight(1f)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectSource("app")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick A/B Switch button
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSwitchSourceAB()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.4f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = KazevelColors.CyanDim.copy(alpha = 0.12f),
                    contentColor = KazevelColors.Cyan
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "⇄ Alternar A/B",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            // Inline FM/AM Radio Tuner Controls when radio is reported or active
            if (status.radio.isNotBlank() || status.source == "radio") {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = KazevelColors.BorderSubtle)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TunerIconButton(
                        icon = Icons.Rounded.FastRewind,
                        desc = "Seek anterior",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRadioSeek(-1)
                        }
                    )
                    TunerIconButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        desc = "Paso atrás",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRadioStep(-1)
                        }
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = KazevelColors.BgDeep,
                        border = BorderStroke(1.dp, KazevelColors.Pink.copy(alpha = 0.4f)),
                        onClick = { showTuneDialog = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = status.radio.ifBlank { "FM / AM" },
                                style = TextStyle(
                                    color = KazevelColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TunerIconButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        desc = "Paso adelante",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRadioStep(1)
                        }
                    )
                    TunerIconButton(
                        icon = Icons.Rounded.FastForward,
                        desc = "Seek siguiente",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRadioSeek(1)
                        }
                    )
                }
            }
        }

        // 4. Compact Vehicle Telemetry Card (editable from phone)
        TelemetryCard(
            status = status,
            isConnected = isConnected,
            onUpdateVehicle = onUpdateVehicle
        )

        ParkingCard(
            preferences = preferences,
            onSaveHere = onSaveParkedHere,
            onOpenParked = onOpenParked
        )

        Spacer(modifier = Modifier.height(6.dp))
    }

    if (showTuneDialog) {
        RadioTuneDialog(
            currentLabel = status.radio,
            onDismiss = { showTuneDialog = false },
            onConfirm = { input ->
                showTuneDialog = false
                onTuneRadioFreq(input)
            }
        )
    }
}

@Composable
private fun ConnectionHeaderCard(
    connectionState: ConnectionState,
    favoriteName: String,
    onToggleConnection: () -> Unit
) {
    val isConnected = connectionState is ConnectionState.Connected
    val isBusy = connectionState is ConnectionState.Connecting || connectionState is ConnectionState.Reconnecting

    val (statusText, accentColor) = when (connectionState) {
        is ConnectionState.Connected -> "Conectado a ${connectionState.deviceName}" to KazevelColors.Emerald
        is ConnectionState.Connecting -> "Conectando a ${connectionState.deviceName}…" to KazevelColors.Cyan
        is ConnectionState.Reconnecting -> "Reconectando (#${connectionState.attempt}) en ${connectionState.nextRetrySec}s" to KazevelColors.Amber
        is ConnectionState.Error -> connectionState.message to KazevelColors.Red
        ConnectionState.Disconnected -> {
            val suffix = if (favoriteName.isNotBlank()) " · $favoriteName" else ""
            "Desconectado$suffix" to KazevelColors.TextSecondary
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = accentColor.copy(alpha = if (isConnected) 0.55f else 0.28f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = accentColor
                    )
                } else {
                    Icon(
                        imageVector = if (isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Kazevel Air",
                    color = KazevelColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = statusText,
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onToggleConnection,
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = when {
                        isConnected -> KazevelColors.Red.copy(alpha = 0.2f)
                        isBusy -> KazevelColors.Amber.copy(alpha = 0.2f)
                        else -> KazevelColors.Emerald
                    },
                    contentColor = when {
                        isConnected -> KazevelColors.Red
                        isBusy -> KazevelColors.Amber
                        else -> Color(0xFF021A12)
                    }
                ),
                border = if (isConnected || isBusy) {
                    BorderStroke(1.dp, if (isConnected) KazevelColors.Red.copy(alpha = 0.5f) else KazevelColors.Amber.copy(alpha = 0.5f))
                } else null
            ) {
                Text(
                    text = when {
                        isConnected -> "Desconectar"
                        isBusy -> "Cancelar"
                        else -> "Conectar"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun SourceChip(
    id: String,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) KazevelColors.CyanDim else KazevelColors.CardHighlight,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) KazevelColors.Cyan else KazevelColors.BorderSubtle
        ),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) KazevelColors.Cyan else KazevelColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TunerIconButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.size(52.dp),
        shape = RoundedCornerShape(14.dp),
        color = KazevelColors.CardHighlight,
        border = BorderStroke(1.dp, KazevelColors.BorderStrong),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = KazevelColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun TelemetryCard(
    status: RadioStatus,
    isConnected: Boolean,
    onUpdateVehicle: (Long?, Float?) -> Unit
) {
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale("es", "EC")) }
    val lowFuel = status.hasReceivedStatus && status.fuelLiters in 0.1f..9.9f
    var showEditDialog by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = KazevelColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = status.vehicle.ifBlank { "TELEMETRÍA DEL VEHÍCULO" },
                    color = KazevelColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isConnected) {
                TextButton(onClick = { showEditDialog = true }) {
                    Text("Editar", color = KazevelColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else if (status.version.isNotBlank()) {
                StatusPill(
                    label = "Launcher v${status.version}",
                    accent = KazevelColors.TextSecondary,
                    showDot = false
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TelemetryMetric(
                icon = Icons.Rounded.Speed,
                label = "Odómetro",
                value = if (status.hasReceivedStatus) "${numFmt.format(status.odoKm)} km" else "—",
                accent = KazevelColors.Cyan,
                modifier = Modifier.weight(1f)
            )
            TelemetryMetric(
                icon = Icons.Rounded.LocalGasStation,
                label = "Combustible",
                value = if (status.hasReceivedStatus) {
                    String.format(Locale.US, "%.1f L", status.fuelLiters)
                } else "—",
                accent = if (lowFuel) KazevelColors.Amber else KazevelColors.Emerald,
                modifier = Modifier.weight(1f)
            )
            TelemetryMetric(
                icon = Icons.Rounded.Route,
                label = "Autonomía",
                value = if (status.hasReceivedStatus) "${numFmt.format(status.rangeKm)} km" else "—",
                accent = if (lowFuel) KazevelColors.Amber else KazevelColors.Pink,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showEditDialog) {
        var odoText by remember { mutableStateOf(if (status.odoKm > 0) status.odoKm.toString() else "") }
        var fuelText by remember {
            mutableStateOf(if (status.fuelLiters > 0f) String.format(Locale.US, "%.1f", status.fuelLiters) else "")
        }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = KazevelColors.CardSurfaceSolid,
            titleContentColor = KazevelColors.TextPrimary,
            textContentColor = KazevelColors.TextSecondary,
            title = { Text("Actualizar datos del vehículo", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Actualiza el odómetro o combustible en el radio al instante.",
                        fontSize = 12.sp,
                        color = KazevelColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = odoText,
                        onValueChange = { odoText = it.filter(Char::isDigit).take(7) },
                        label = { Text("Odómetro (km)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KazevelColors.Cyan,
                            unfocusedBorderColor = KazevelColors.BorderStrong,
                            focusedTextColor = KazevelColors.TextPrimary,
                            unfocusedTextColor = KazevelColors.TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = fuelText,
                        onValueChange = { fuelText = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(5) },
                        label = { Text("Combustible (litros)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KazevelColors.Cyan,
                            unfocusedBorderColor = KazevelColors.BorderStrong,
                            focusedTextColor = KazevelColors.TextPrimary,
                            unfocusedTextColor = KazevelColors.TextPrimary
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val odo = odoText.toLongOrNull()
                        val fuel = fuelText.toFloatOrNull()
                        if (odo != null || fuel != null) {
                            onUpdateVehicle(odo, fuel)
                        }
                        showEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KazevelColors.Cyan,
                        contentColor = Color(0xFF03151B)
                    )
                ) {
                    Text("Enviar al radio", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancelar", color = KazevelColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun TelemetryMetric(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = KazevelColors.BgDeep.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, KazevelColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = TextStyle(
                    color = KazevelColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                color = KazevelColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RadioTuneDialog(
    currentLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var freqText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KazevelColors.CardSurfaceSolid,
        titleContentColor = KazevelColors.TextPrimary,
        textContentColor = KazevelColors.TextSecondary,
        title = {
            Text(text = "Sintonizar frecuencia", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentLabel.isNotBlank()) {
                    Text(text = "Actual: $currentLabel", fontSize = 13.sp, color = KazevelColors.Cyan)
                }
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { freqText = it },
                    singleLine = true,
                    placeholder = { Text("Ej: 98.3 (MHz) o 720 (kHz)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = KazevelColors.Cyan,
                        unfocusedBorderColor = KazevelColors.BorderStrong,
                        focusedTextColor = KazevelColors.TextPrimary,
                        unfocusedTextColor = KazevelColors.TextPrimary,
                        cursorColor = KazevelColors.Cyan
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(freqText) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = KazevelColors.Cyan,
                    contentColor = Color(0xFF03151B)
                )
            ) {
                Text("Sintonizar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = KazevelColors.TextSecondary)
            }
        }
    )
}
