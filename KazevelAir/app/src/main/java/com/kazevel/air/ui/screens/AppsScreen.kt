package com.kazevel.air.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.data.ConnectionState
import com.kazevel.air.data.RadioApp
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.theme.KazevelColors
import java.util.Locale
import kotlin.math.abs

private data class QuickShortcut(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val isHome: Boolean = false
)

@Composable
fun AppsScreen(
    connectionState: ConnectionState,
    apps: List<RadioApp>,
    searchQuery: String,
    isLoadingApps: Boolean,
    onSearchChange: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onGoHome: () -> Unit,
    onLaunchSlot: (slot: String, label: String) -> Unit,
    onLaunchApp: (RadioApp) -> Unit,
    onSendLinkOrPlace: (String) -> Unit = {},
    onNavigateKazevel: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isConnected = connectionState is ConnectionState.Connected
    var quickLinkText by remember { mutableStateOf("") }
    // Doble barrera contra claves duplicadas si el radio envía actividades repetidas
    val safeApps = remember(apps) {
        apps.distinctBy { "${it.pkg.lowercase(Locale.ROOT)}#${it.label.lowercase(Locale.ROOT)}" }
    }

    val shortcuts = remember {
        listOf(
            QuickShortcut("home", "Inicio", Icons.Rounded.Home, KazevelColors.Cyan, isHome = true),
            QuickShortcut("nav", "Mapa", Icons.Rounded.Map, KazevelColors.Emerald),
            QuickShortcut("radio", "Radio", Icons.Rounded.Radio, KazevelColors.Pink),
            QuickShortcut("local", "Local", Icons.Rounded.Folder, Color(0xFF38BDF8)),
            QuickShortcut("bt", "BT", Icons.Rounded.BluetoothAudio, KazevelColors.Cyan),
            QuickShortcut("phone", "Teléfono", Icons.Rounded.Phone, KazevelColors.Emerald),
            QuickShortcut("eq", "EQ", Icons.Rounded.Equalizer, KazevelColors.Amber)
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Title & Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Apps del Radio",
                    color = KazevelColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (safeApps.isNotEmpty()) "${safeApps.size} aplicaciones disponibles"
                    else if (isConnected) "Pulsa actualizar para listar apps"
                    else "Conéctate a tu auto para explorar apps",
                    color = KazevelColors.TextSecondary,
                    fontSize = 12.sp
                )
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRefreshApps()
                },
                enabled = !isLoadingApps,
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KazevelColors.CyanDim,
                    contentColor = KazevelColors.Cyan,
                    disabledContainerColor = KazevelColors.CardHighlight,
                    disabledContentColor = KazevelColors.TextMuted
                ),
                border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.4f)),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                if (isLoadingApps) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = KazevelColors.Cyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Actualizar apps",
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Actualizar", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Quick 1-Tap Shortcuts
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp)
        ) {
            Text(
                text = "ACCESOS RÁPIDOS",
                color = KazevelColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                shortcuts.forEach { item ->
                    Surface(
                        modifier = Modifier
                            .width(78.dp)
                            .height(72.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = item.accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, item.accent.copy(alpha = 0.35f)),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (item.isHome) onGoHome()
                            else onLaunchSlot(item.id, item.label)
                        }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = item.accent,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = item.label,
                                color = KazevelColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Enviar enlace o dirección directamente al radio
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(12.dp)
        ) {
            Text(
                text = "ENVIAR ENLACE O DIRECCIÓN AL RADIO",
                color = KazevelColors.Cyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickLinkText,
                    onValueChange = { quickLinkText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            text = "URL, Maps o dirección…",
                            color = KazevelColors.TextMuted,
                            fontSize = 12.sp
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = KazevelColors.BgDeep,
                        unfocusedContainerColor = KazevelColors.BgDeep,
                        focusedBorderColor = KazevelColors.Cyan,
                        unfocusedBorderColor = KazevelColors.BorderSubtle,
                        focusedTextColor = KazevelColors.TextPrimary,
                        unfocusedTextColor = KazevelColors.TextPrimary,
                        cursorColor = KazevelColors.Cyan
                    )
                )
                Button(
                    onClick = {
                        val txt = quickLinkText.trim()
                        if (txt.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSendLinkOrPlace(txt)
                            quickLinkText = ""
                        }
                    },
                    enabled = quickLinkText.isNotBlank(),
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KazevelColors.Cyan,
                        contentColor = Color(0xFF04101D)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Enviar",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    modifier = Modifier.weight(1.3f).height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = KazevelColors.Emerald.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, KazevelColors.Emerald.copy(alpha = 0.45f)),
                    onClick = {
                        val txt = quickLinkText.trim()
                        if (txt.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onNavigateKazevel(txt)
                            quickLinkText = ""
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Ir en Kazevel Map", color = KazevelColors.Emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    modifier = Modifier.weight(0.8f).height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = KazevelColors.BgDeep,
                    border = BorderStroke(1.dp, KazevelColors.BorderSubtle),
                    onClick = { onNavigateKazevel("Casa") }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Casa", color = KazevelColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    modifier = Modifier.weight(0.8f).height(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = KazevelColors.BgDeep,
                    border = BorderStroke(1.dp, KazevelColors.BorderSubtle),
                    onClick = { onNavigateKazevel("Trabajo") }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Trabajo", color = KazevelColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Instant Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    text = "Buscar app en la radio…",
                    color = KazevelColors.TextMuted
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = KazevelColors.Cyan
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Limpiar búsqueda",
                            tint = KazevelColors.TextSecondary
                        )
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = KazevelColors.CardSurfaceSolid,
                unfocusedContainerColor = KazevelColors.CardSurfaceSolid,
                focusedBorderColor = KazevelColors.Cyan,
                unfocusedBorderColor = KazevelColors.BorderSubtle,
                focusedTextColor = KazevelColors.TextPrimary,
                unfocusedTextColor = KazevelColors.TextPrimary,
                cursorColor = KazevelColors.Cyan
            )
        )

        // Apps Grid
        if (safeApps.isEmpty()) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(24.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = KazevelColors.TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isLoadingApps) "Cargando aplicaciones de la radio…"
                            else if (searchQuery.isNotBlank()) "Sin resultados para \"$searchQuery\""
                            else "Sin lista de apps aún.\nConéctate al radio y pulsa Actualizar.",
                            color = KazevelColors.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 10.dp)
            ) {
                itemsIndexed(
                    items = safeApps,
                    key = { index, app -> "${app.pkg}#${app.label}#$index" }
                ) { _, app ->
                    RadioAppTile(
                        app = app,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLaunchApp(app)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioAppTile(
    app: RadioApp,
    onClick: () -> Unit
) {
    val palette = remember {
        listOf(
            listOf(Color(0xFF06B6D4), Color(0xFF3B82F6)),
            listOf(Color(0xFF0EA5E9), Color(0xFF8B5CF6)),
            listOf(Color(0xFF10B981), Color(0xFF06B6D4)),
            listOf(Color(0xFFF59E0B), Color(0xFF0EA5E9)),
            listOf(Color(0xFF6366F1), Color(0xFF22D3EE)),
            listOf(Color(0xFF14B8A6), Color(0xFF10B981))
        )
    }
    val colors = palette[abs(app.pkg.hashCode()) % palette.size]
    val initials = app.label
        .trim()
        .split(" ")
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "A" }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(108.dp),
        shape = RoundedCornerShape(18.dp),
        color = KazevelColors.CardSurfaceSolid,
        border = BorderStroke(1.dp, KazevelColors.BorderSubtle),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(colors)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = app.label,
                color = KazevelColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
        }
    }
}
