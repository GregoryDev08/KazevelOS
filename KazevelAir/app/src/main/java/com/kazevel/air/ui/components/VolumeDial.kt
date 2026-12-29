package com.gresoft.remote.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gresoft.remote.ui.theme.GreSoftColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val START_ANGLE_DEG = 140f
private const val SWEEP_ANGLE_DEG = 260f
private const val DRAG_THROTTLE_MS = 100L
private const val POST_COMMIT_HOLD_MS = 450L

@Composable
fun VolumeDial(
    volume: Int,
    maxVolume: Int,
    muted: Boolean,
    mcuAvailable: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 236.dp,
    onVolumePreview: (Int) -> Unit = {},
    onVolumeCommit: (Int) -> Unit
) {
    val safeMax = maxVolume.coerceAtLeast(1)
    val haptic = LocalHapticFeedback.current
    val currentOnPreview by rememberUpdatedState(onVolumePreview)
    val currentOnCommit by rememberUpdatedState(onVolumeCommit)
    val currentVolume by rememberUpdatedState(volume.coerceIn(0, safeMax))

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(volume.coerceIn(0, safeMax).toFloat() / safeMax.toFloat()) }
    var lastHapticVal by remember { mutableIntStateOf(volume.coerceIn(0, safeMax)) }
    var lastSentMs by remember { mutableLongStateOf(0L) }
    var lastSentVal by remember { mutableIntStateOf(-1) }
    var holdValue by remember { mutableIntStateOf(-1) }
    var holdUntilMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(volume, isDragging) {
        if (!isDragging) {
            val clamped = volume.coerceIn(0, safeMax)
            lastHapticVal = clamped
            if (holdValue >= 0 && (clamped == holdValue || SystemClock.elapsedRealtime() >= holdUntilMs)) {
                holdValue = -1
            }
        }
    }

    LaunchedEffect(holdValue, holdUntilMs) {
        if (holdValue >= 0) {
            val waitMs = (holdUntilMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (waitMs > 0L) delay(waitMs)
            if (SystemClock.elapsedRealtime() >= holdUntilMs) {
                holdValue = -1
            }
        }
    }

    // Evita que status.vol entrante sobrescriba el arco mientras se arrastra o justo al soltar
    val effectiveVolume = when {
        holdValue >= 0 && SystemClock.elapsedRealtime() < holdUntilMs -> holdValue.coerceIn(0, safeMax)
        else -> volume.coerceIn(0, safeMax)
    }

    val targetFraction = if (isDragging) {
        dragFraction
    } else {
        effectiveVolume.toFloat() / safeMax.toFloat()
    }

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isDragging) spring(stiffness = 2200f) else spring(stiffness = 500f),
        label = "volumeArc"
    )

    val displayVol = if (isDragging) {
        (dragFraction * safeMax).roundToInt().coerceIn(0, safeMax)
    } else {
        effectiveVolume
    }

    fun updateFromPoint(point: Offset, width: Float, height: Float, commit: Boolean) {
        val cx = width / 2f
        val cy = height / 2f
        val dx = point.x - cx
        val dy = point.y - cy
        // Angle in degrees [0, 360) where 0 is right (+X), 90 is down (+Y)
        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angle < 0f) angle += 360f
        // Offset relative to START_ANGLE_DEG (140°)
        var rel = angle - START_ANGLE_DEG
        if (rel < 0f) rel += 360f
        // Ignore middle of dead zone or clamp smoothly to nearest end
        val fraction = if (rel <= SWEEP_ANGLE_DEG) {
            rel / SWEEP_ANGLE_DEG
        } else {
            val deadZoneHalf = (360f - SWEEP_ANGLE_DEG) / 2f
            if (rel < SWEEP_ANGLE_DEG + deadZoneHalf) 1f else 0f
        }
        dragFraction = fraction.coerceIn(0f, 1f)
        val newVal = (dragFraction * safeMax).roundToInt().coerceIn(0, safeMax)
        val now = SystemClock.elapsedRealtime()
        if (newVal != lastHapticVal) {
            lastHapticVal = newVal
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (commit) {
            holdValue = newVal
            holdUntilMs = now + POST_COMMIT_HOLD_MS
            lastSentMs = now
            lastSentVal = newVal
            currentOnCommit(newVal)
        } else if (newVal != lastSentVal && now - lastSentMs >= DRAG_THROTTLE_MS) {
            lastSentMs = now
            lastSentVal = newVal
            currentOnPreview(newVal)
        }
    }

    val activeColor = when {
        !enabled -> GreSoftColors.TextMuted
        muted -> GreSoftColors.Pink
        animatedFraction > 0.78f -> GreSoftColors.Pink
        else -> GreSoftColors.Cyan
    }

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(enabled, safeMax) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    isDragging = true
                    updateFromPoint(offset, this.size.width.toFloat(), this.size.height.toFloat(), commit = true)
                    isDragging = false
                }
            }
            .pointerInput(enabled, safeMax) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        dragFraction = currentVolume.toFloat() / safeMax.toFloat()
                        lastSentVal = currentVolume
                        lastSentMs = 0L
                        isDragging = true
                        updateFromPoint(offset, this.size.width.toFloat(), this.size.height.toFloat(), commit = false)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        updateFromPoint(change.position, this.size.width.toFloat(), this.size.height.toFloat(), commit = false)
                    },
                    onDragEnd = {
                        val finalVal = (dragFraction * safeMax).roundToInt().coerceIn(0, safeMax)
                        val now = SystemClock.elapsedRealtime()
                        holdValue = finalVal
                        holdUntilMs = now + POST_COMMIT_HOLD_MS
                        lastSentMs = now
                        lastSentVal = finalVal
                        isDragging = false
                        currentOnCommit(finalVal)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 18.dp.toPx()
            val inset = strokePx + 14.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerRadius = this.size.minDimension / 2f - 4.dp.toPx()
            val innerRadius = outerRadius - 8.dp.toPx()

            // Outer tick marks
            val tickCount = 24
            for (i in 0..tickCount) {
                val frac = i.toFloat() / tickCount.toFloat()
                val deg = START_ANGLE_DEG + SWEEP_ANGLE_DEG * frac
                val rad = deg * (PI / 180.0)
                val isMajor = i % 6 == 0
                val rStart = if (isMajor) innerRadius - 3.dp.toPx() else innerRadius
                val start = Offset(
                    center.x + (rStart * cos(rad)).toFloat(),
                    center.y + (rStart * sin(rad)).toFloat()
                )
                val end = Offset(
                    center.x + (outerRadius * cos(rad)).toFloat(),
                    center.y + (outerRadius * sin(rad)).toFloat()
                )
                val lit = enabled && frac <= animatedFraction && !muted
                drawLine(
                    color = when {
                        lit && frac > 0.78f -> GreSoftColors.Pink.copy(alpha = 0.85f)
                        lit -> GreSoftColors.Cyan.copy(alpha = 0.75f)
                        else -> GreSoftColors.BorderStrong.copy(alpha = 0.55f)
                    },
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 2.5.dp.toPx() else 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Inner glass disc
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (enabled) 0.14f else 0.04f),
                        Color(0xFF0A1222)
                    ),
                    center = center,
                    radius = arcSize.width / 2f
                ),
                radius = arcSize.width / 2f - 10.dp.toPx(),
                center = center
            )

            // Track arc
            drawArc(
                color = GreSoftColors.BorderSubtle,
                startAngle = START_ANGLE_DEG,
                sweepAngle = SWEEP_ANGLE_DEG,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active value arc
            val sweep = (SWEEP_ANGLE_DEG * animatedFraction).coerceAtLeast(0.5f)
            if (animatedFraction > 0.005f || isDragging) {
                val gradient = if (muted) {
                    Brush.sweepGradient(listOf(GreSoftColors.Pink, GreSoftColors.Pink))
                } else {
                    Brush.linearGradient(
                        colors = listOf(GreSoftColors.Cyan, Color(0xFF38BDF8), GreSoftColors.Pink),
                        start = Offset(0f, this.size.height),
                        end = Offset(this.size.width, 0f)
                    )
                }
                // Soft glow under arc
                drawArc(
                    color = activeColor.copy(alpha = if (enabled) 0.22f else 0.08f),
                    startAngle = START_ANGLE_DEG,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx + 10.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    brush = gradient,
                    startAngle = START_ANGLE_DEG,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Thumb indicator
            val thumbAngleRad = (START_ANGLE_DEG + SWEEP_ANGLE_DEG * animatedFraction) * (PI / 180.0)
            val arcRadius = arcSize.width / 2f
            val thumbCenter = Offset(
                center.x + (arcRadius * cos(thumbAngleRad)).toFloat(),
                center.y + (arcRadius * sin(thumbAngleRad)).toFloat()
            )
            drawCircle(
                color = GreSoftColors.BgDeep,
                radius = 12.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = if (muted) GreSoftColors.Pink else Color.White,
                radius = 8.dp.toPx(),
                center = thumbCenter
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (muted) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "Silenciado",
                    tint = GreSoftColors.Pink,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "SILENCIADO",
                    color = GreSoftColors.Pink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            } else {
                Text(
                    text = displayVol.toString(),
                    style = TextStyle(
                        color = if (enabled) GreSoftColors.TextPrimary else GreSoftColors.TextMuted,
                        fontSize = 62.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-1.5).sp
                    )
                )
                Text(
                    text = "/ $safeMax",
                    style = TextStyle(
                        color = GreSoftColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            StatusPill(
                label = if (mcuAvailable) "MCU Hardware" else "Android Stream",
                accent = if (mcuAvailable) GreSoftColors.Emerald else GreSoftColors.Amber,
                showDot = true
            )
        }
    }
}
