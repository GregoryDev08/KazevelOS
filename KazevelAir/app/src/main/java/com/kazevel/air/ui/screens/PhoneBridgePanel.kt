package com.gresoft.remote.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gresoft.remote.data.ParkingTracker
import com.gresoft.remote.data.PhoneNotificationListener
import com.gresoft.remote.data.UserPreferences
import com.gresoft.remote.ui.components.GlassCard
import com.gresoft.remote.ui.components.StatusPill
import com.gresoft.remote.ui.theme.GreSoftColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FindPhoneRingingBanner(onStop: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = GreSoftColors.Amber
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = GreSoftColors.Amber,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("¡Buscando tu celular!", color = GreSoftColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Alarma activada desde el radio.", color = GreSoftColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Button(
                onClick = onStop,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GreSoftColors.Amber, contentColor = Color(0xFF0A0A0A))
            ) {
                Icon(Icons.Rounded.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Detener", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun ParkingCard(
    preferences: UserPreferences,
    onSaveHere: () -> Unit,
    onOpenParked: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = GreSoftColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "AUTO ESTACIONADO",
                    color = GreSoftColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
            if (preferences.hasParkedLocation) {
                StatusPill(
                    label = timeFmt.format(Date(preferences.parkedTimeMs)),
                    accent = GreSoftColors.Emerald,
                    showDot = true
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (preferences.hasParkedLocation) {
            Text(
                text = "%.5f, %.5f".format(Locale.US, preferences.parkedLat, preferences.parkedLon),
                color = GreSoftColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Se actualiza solo al desconectarte del radio Bluetooth.",
                color = GreSoftColors.TextMuted,
                fontSize = 11.sp
            )
        } else {
            Text(
                text = "Sin ubicación guardada. Activa el permiso de ubicación o guarda aquí manualmente.",
                color = GreSoftColors.TextSecondary,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onSaveHere,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = GreSoftColors.Cyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guardar aquí", color = GreSoftColors.TextPrimary, fontSize = 12.sp)
            }
            Button(
                onClick = onOpenParked,
                enabled = preferences.hasParkedLocation,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreSoftColors.Emerald.copy(alpha = 0.2f),
                    contentColor = GreSoftColors.Emerald
                )
            ) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Cómo llegar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PhoneBridgeSettings(
    preferences: UserPreferences,
    onToggleNotifications: (Boolean) -> Unit,
    onTogglePrivacy: (Boolean) -> Unit,
    onToggleFindPhone: (Boolean) -> Unit,
    onToggleAutoPark: (Boolean) -> Unit,
    onSaveAllowedApps: (Set<String>) -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    val context = LocalContext.current
    val notifAccessGranted = remember(preferences.bridgeNotifications) {
        PhoneNotificationListener.isPermissionGranted(context)
    }
    val locGranted = remember(preferences.bridgeAutoPark) {
        ParkingTracker.hasLocationPermission(context)
    }
    var pickingApps by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = GreSoftColors.Cyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Puente Celular → Radio",
                    color = GreSoftColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            StatusPill(
                label = if (notifAccessGranted) "Acceso OK" else "Permiso",
                accent = if (notifAccessGranted) GreSoftColors.Emerald else GreSoftColors.Amber,
                showDot = true
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        BridgeSwitchRow(
            title = "Notificaciones en el radio",
            subtitle = "Envía WhatsApp, Telegram, SMS y apps elegidas por Bluetooth.",
            checked = preferences.bridgeNotifications,
            onCheckedChange = onToggleNotifications
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (notifAccessGranted) GreSoftColors.Emerald.copy(alpha = 0.16f) else GreSoftColors.Amber.copy(alpha = 0.2f),
                    contentColor = if (notifAccessGranted) GreSoftColors.Emerald else GreSoftColors.Amber
                )
            ) {
                Text(if (notifAccessGranted) "Acceso activo" else "Dar acceso notif.", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { pickingApps = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
            ) {
                Text("Apps (${preferences.bridgeAllowedApps.size})", color = GreSoftColors.TextPrimary, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        BridgeSwitchRow(
            title = "Modo privacidad",
            subtitle = "Oculta el texto de los mensajes en la pantalla del radio.",
            checked = preferences.bridgePrivacyMode,
            onCheckedChange = onTogglePrivacy
        )

        Spacer(modifier = Modifier.height(6.dp))

        BridgeSwitchRow(
            title = "Permitir \"Buscar mi celular\"",
            subtitle = "El radio puede hacer sonar tu teléfono y encender el flash.",
            checked = preferences.bridgeAllowFindPhone,
            onCheckedChange = onToggleFindPhone
        )

        Spacer(modifier = Modifier.height(6.dp))

        BridgeSwitchRow(
            title = "Guardar estacionamiento automático",
            subtitle = "Guarda dónde quedó el carro al desconectar el Bluetooth.",
            checked = preferences.bridgeAutoPark,
            onCheckedChange = { enabled ->
                onToggleAutoPark(enabled)
                if (enabled && !locGranted) onRequestLocationPermission()
            }
        )

        if (!locGranted) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = onRequestLocationPermission) {
                Text("Conceder permiso de ubicación para estacionamiento", color = GreSoftColors.Cyan, fontSize = 12.sp)
            }
        }
    }

    if (pickingApps) {
        var selected by remember { mutableStateOf(preferences.bridgeAllowedApps) }
        AlertDialog(
            onDismissRequest = { pickingApps = false },
            containerColor = GreSoftColors.BgElevated,
            title = { Text("Apps permitidas", color = GreSoftColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    PhoneNotificationListener.KNOWN_APPS.forEach { app ->
                        val isChecked = app.pkg in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (isChecked) selected - app.pkg else selected + app.pkg
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + app.pkg else selected - app.pkg
                                },
                                colors = CheckboxDefaults.colors(checkedColor = GreSoftColors.Cyan)
                            )
                            Text(app.label, color = GreSoftColors.TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveAllowedApps(selected)
                    pickingApps = false
                }) {
                    Text("Guardar", color = GreSoftColors.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingApps = false }) {
                    Text("Cancelar", color = GreSoftColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun BridgeSwitchRow(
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
            Text(title, color = GreSoftColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = GreSoftColors.TextMuted, fontSize = 11.sp, lineHeight = 14.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF041016),
                checkedTrackColor = GreSoftColors.Emerald
            )
        )
    }
}

@Composable
fun VehicleSyncAndToolsCard(
    preferences: UserPreferences,
    onRequestBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onSendClipboard: (String, Boolean) -> Unit,
    onSaveFavoritesJson: (String) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    var clipText by remember { mutableStateOf("") }
    var showFavsDialog by remember { mutableStateOf(false) }

    val favCount = remember(preferences.favoriteContactsJson) {
        runCatching { org.json.JSONArray(preferences.favoriteContactsJson).length() }.getOrDefault(0)
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "RESPALDO, FAVORITOS Y UTILIDADES",
            color = GreSoftColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (preferences.hasBackup) {
                "Último respaldo: ${timeFmt.format(Date(preferences.backupTimeMs))}"
            } else "Sin respaldo sincronizado aún.",
            color = GreSoftColors.TextMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onRequestBackup,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
            ) {
                Text("Respaldar", color = GreSoftColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRestoreBackup,
                enabled = preferences.hasBackup,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
            ) {
                Text("Restaurar", color = GreSoftColors.TextPrimary, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = clipText,
            onValueChange = { clipText = it },
            placeholder = { Text("Enviar texto o aviso al radio…", color = GreSoftColors.TextMuted, fontSize = 13.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GreSoftColors.Cyan,
                unfocusedBorderColor = GreSoftColors.BorderStrong,
                focusedTextColor = GreSoftColors.TextPrimary,
                unfocusedTextColor = GreSoftColors.TextPrimary
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (clipText.isNotBlank()) {
                        onSendClipboard(clipText, false)
                        clipText = ""
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GreSoftColors.CyanDim, contentColor = GreSoftColors.Cyan)
            ) {
                Text("Enviar texto", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    if (clipText.isNotBlank()) {
                        onSendClipboard(clipText, true)
                        clipText = ""
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GreSoftColors.EmeraldDim, contentColor = GreSoftColors.Emerald)
            ) {
                Text("Leer en radio", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showFavsDialog = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, GreSoftColors.BorderStrong)
        ) {
            Text("Contactos favoritos ($favCount)", color = GreSoftColors.TextPrimary, fontSize = 12.sp)
        }
    }

    if (showFavsDialog) {
        var name by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        var items by remember {
            mutableStateOf(
                runCatching {
                    val arr = org.json.JSONArray(preferences.favoriteContactsJson)
                    List(arr.length()) { i ->
                        val o = arr.getJSONObject(i)
                        o.optString("name", "") to o.optString("number", "")
                    }.filter { it.second.isNotBlank() }
                }.getOrDefault(emptyList())
            )
        }
        AlertDialog(
            onDismissRequest = { showFavsDialog = false },
            containerColor = GreSoftColors.BgElevated,
            title = { Text("Favoritos para el radio", color = GreSoftColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text("Teléfono") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (number.isNotBlank()) {
                                items = items + (name.ifBlank { number } to number.trim())
                                name = ""
                                number = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = GreSoftColors.CyanDim, contentColor = GreSoftColors.Cyan)
                    ) {
                        Text("Agregar favorito", fontWeight = FontWeight.Bold)
                    }
                    items.forEachIndexed { idx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${pair.first} · ${pair.second}", color = GreSoftColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { items = items.filterIndexed { i, _ -> i != idx } }) {
                                Text("Quitar", color = GreSoftColors.Red, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val arr = org.json.JSONArray()
                    items.forEach { (n, p) ->
                        arr.put(org.json.JSONObject().put("name", n).put("number", p))
                    }
                    onSaveFavoritesJson(arr.toString())
                    showFavsDialog = false
                }) {
                    Text("Guardar", color = GreSoftColors.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFavsDialog = false }) {
                    Text("Cerrar", color = GreSoftColors.TextSecondary)
                }
            }
        )
    }
}
