package com.kazevel.air.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.ui.theme.KazevelColors

data class NavTabItem(
    val label: String,
    val icon: ImageVector
)

/**
 * Barra inferior animada de Kazevel Air v2.0 con 4 estilos elegibles:
 * - "island_radial": 04 Isla con luz + 03 Botón central radial '+' (defecto)
 * - "island_light" : 04 Isla con luz sola
 * - "spring_pill"  : 02 Ícono que salta (píldora expansible con resorte)
 * - "minimal_dot"  : 06 Punto/línea minimal
 */
@Composable
fun KazevelNavBar(
    tabs: List<NavTabItem>,
    selectedIndex: Int,
    style: String,
    alarmEnabled: Boolean,
    ampOn: Boolean,
    muted: Boolean,
    radialActions: List<String> = emptyList(),
    onSelect: (Int) -> Unit,
    onQuickAmp: () -> Unit,
    onQuickMute: () -> Unit,
    onQuickPark: () -> Unit,
    onQuickLock: () -> Unit,
    onQuickUnlock: () -> Unit,
    onQuickWaze: () -> Unit = {},
    onQuickNight: () -> Unit = {},
    onQuickRecents: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var fabOpen by remember { mutableStateOf(false) }

    val defaultSlots = if (alarmEnabled) listOf("lock", "mute", "unlock") else listOf("amp", "mute", "park")
    val slots = remember(radialActions, alarmEnabled) {
        val valid = radialActions.filter {
            it in setOf("amp", "mute", "park", "waze", "night", "recents", "lock", "unlock") &&
                (alarmEnabled || (it != "lock" && it != "unlock"))
        }
        if (valid.size == 3) valid else defaultSlots
    }

    val showRadialFab = style == "island_radial"
    val rotation by animateFloatAsState(
        targetValue = if (fabOpen) 45f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fabRotate"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Burbujas radiales del botón central "03"
        if (showRadialFab) {
            AnimatedVisibility(
                visible = fabOpen,
                enter = fadeIn() + scaleIn(initialScale = 0.4f),
                exit = fadeOut() + scaleOut(targetScale = 0.4f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 78.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    slots.forEachIndexed { idx, actionId ->
                        val (label, icon, accent) = when (actionId) {
                            "lock" -> Triple("Cerrar", Icons.Rounded.Lock, KazevelColors.Pink)
                            "unlock" -> Triple("Abrir", Icons.Rounded.LockOpen, KazevelColors.Emerald)
                            "amp" -> Triple(if (ampOn) "AMP ON" else "AMP", Icons.Rounded.GraphicEq, if (ampOn) KazevelColors.Emerald else KazevelColors.Cyan)
                            "mute" -> Triple(if (muted) "Activo" else "Mute", Icons.AutoMirrored.Rounded.VolumeOff, if (muted) KazevelColors.Pink else Color(0xFF94A3B8))
                            "park" -> Triple("Parqueo", Icons.Rounded.MyLocation, KazevelColors.Cyan)
                            "waze" -> Triple("Mapa", Icons.Rounded.Navigation, KazevelColors.Emerald)
                            "night" -> Triple("Noche", Icons.Rounded.DarkMode, Color(0xFFA78BFA))
                            "recents" -> Triple("Recientes", Icons.Rounded.ViewCarousel, KazevelColors.Amber)
                            else -> Triple("AMP", Icons.Rounded.GraphicEq, KazevelColors.Cyan)
                        }
                        RadialQuickBubble(
                            label = label,
                            icon = icon,
                            accent = accent,
                            modifier = if (idx == 1) Modifier else Modifier.offset(y = 12.dp),
                            onClick = {
                                fabOpen = false
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (actionId) {
                                    "lock" -> onQuickLock()
                                    "unlock" -> onQuickUnlock()
                                    "amp" -> onQuickAmp()
                                    "mute" -> onQuickMute()
                                    "park" -> onQuickPark()
                                    "waze" -> onQuickWaze()
                                    "night" -> onQuickNight()
                                    "recents" -> onQuickRecents()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Cápsula flotante principal
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = KazevelColors.Cyan.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.7f)
                ),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xEB0A1120),
            border = BorderStroke(1.dp, Color(0x38FFFFFF))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    // Deja hueco al centro para el botón radial en island_radial
                    if (showRadialFab && idx == 2) {
                        Spacer(modifier = Modifier.width(64.dp))
                    }
                    val active = idx == selectedIndex
                    when (style) {
                        "spring_pill" -> SpringPillItem(tab, active, Modifier.weight(1f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fabOpen = false
                            onSelect(idx)
                        }
                        "minimal_dot" -> MinimalDotItem(tab, active, Modifier.weight(1f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fabOpen = false
                            onSelect(idx)
                        }
                        else -> IslandLightItem(tab, active, Modifier.weight(1f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fabOpen = false
                            onSelect(idx)
                        }
                    }
                }
            }
        }

        // Botón circular central elevado con halo carmesí→cian
        if (showRadialFab) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-22).dp)
                    .size(58.dp)
                    .shadow(16.dp, CircleShape, spotColor = KazevelColors.Pink.copy(alpha = 0.55f))
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFFF2A54), Color(0xFF00E5FF))
                        )
                    )
                    .padding(2.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0C1426))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        fabOpen = !fabOpen
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (fabOpen) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = "Acciones rápidas",
                    tint = Color.White,
                    modifier = Modifier
                        .size(28.dp)
                        .rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun IslandLightItem(
    tab: NavTabItem,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val barWidth by animateDpAsState(
        targetValue = if (active) 32.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "lightBar"
    )
    val liftY by animateDpAsState(
        targetValue = if (active) (-2).dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.55f),
        label = "liftY"
    )

    Box(
        modifier = modifier
            .height(64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (active) {
            // Haz de luz cian desde el borde superior
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(barWidth)
                    .height(3.dp)
                    .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .background(KazevelColors.Cyan)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(56.dp)
                    .height(50.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                KazevelColors.Cyan.copy(alpha = 0.30f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        Column(
            modifier = Modifier.offset(y = liftY),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                tint = if (active) KazevelColors.Cyan else KazevelColors.TextMuted,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = tab.label,
                color = if (active) KazevelColors.Cyan else KazevelColors.TextMuted,
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SpringPillItem(
    tab: NavTabItem,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (active) KazevelColors.Cyan.copy(alpha = 0.2f) else Color.Transparent)
                .padding(horizontal = if (active) 10.dp else 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                tint = if (active) KazevelColors.Cyan else KazevelColors.TextMuted,
                modifier = Modifier.size(21.dp)
            )
            if (active) {
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = tab.label,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MinimalDotItem(
    tab: NavTabItem,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .height(64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = if (active) Color.White else KazevelColors.TextMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(if (active) 22.dp else 0.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(KazevelColors.Cyan)
        )
    }
}

@Composable
private fun RadialQuickBubble(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xF0101829),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        shadowElevation = 10.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
