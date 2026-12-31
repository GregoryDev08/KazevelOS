package com.kazevel.air.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.kazevel.air.BuildConfig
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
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
import com.kazevel.air.data.ParkingTracker
import com.kazevel.air.data.PhoneNotificationListener
import com.kazevel.air.data.UserPreferences
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.components.StatusPill
import com.kazevel.air.ui.theme.KazevelColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FindPhoneRingingBanner(onStop: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = KazevelColors.Amber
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
                    tint = KazevelColors.Amber,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("¡Buscando tu celular!", color = KazevelColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Alarma activada desde el radio.", color = KazevelColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Button(
                onClick = onStop,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.Amber, contentColor = Color(0xFF0A0A0A))
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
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
                    tint = KazevelColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "AUTO ESTACIONADO",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
            if (preferences.hasParkedLocation) {
                StatusPill(
                    label = timeFmt.format(Date(preferences.parkedTimeMs)),
                    accent = KazevelColors.Emerald,
                    showDot = true
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (preferences.hasParkedLocation) {
            Text(
                text = "%.5f, %.5f".format(Locale.US, preferences.parkedLat, preferences.parkedLon),
                color = KazevelColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Se actualiza solo al desconectarte del radio Bluetooth.",
                color = KazevelColors.TextMuted,
                fontSize = 11.sp
            )
        } else {
            Text(
                text = "Sin ubicación guardada. Activa el permiso de ubicación o guarda aquí manualmente.",
                color = KazevelColors.TextSecondary,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onSaveHere,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KazevelColors.BorderStrong)
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guardar aquí", color = KazevelColors.TextPrimary, fontSize = 12.sp)
            }
            Button(
                onClick = onOpenParked,
                enabled = preferences.hasParkedLocation,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KazevelColors.Emerald.copy(alpha = 0.2f),
                    contentColor = KazevelColors.Emerald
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
    val hasNotifListenerFeature = BuildConfig.HAS_NOTIF_LISTENER
    val hasCallBridgeFeature = BuildConfig.HAS_CALL_BRIDGE
    var notifAccessGranted by remember {
        mutableStateOf(PhoneNotificationListener.isPermissionGranted(context))
    }
    var callPermsGranted by remember {
        mutableStateOf(
            hasCallBridgeFeature &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
                    PackageManager.PERMISSION_GRANTED)
        )
    }
    val callPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val phoneOk = results[Manifest.permission.READ_PHONE_STATE] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val ansOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            results[Manifest.permission.ANSWER_PHONE_CALLS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
            PackageManager.PERMISSION_GRANTED
        callPermsGranted = phoneOk && ansOk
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
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Puente Celular → Radio",
                    color = KazevelColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            StatusPill(
                label = if (hasNotifListenerFeature) {
                    if (notifAccessGranted) "Full" else "Permiso"
                } else "Safe",
                accent = if (!hasNotifListenerFeature || notifAccessGranted) {
                    KazevelColors.Emerald
                } else KazevelColors.Amber,
                showDot = true
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (hasNotifListenerFeature) {
            BridgeSwitchRow(
                title = "Reenviar notificaciones al radio",
                subtitle = "WhatsApp, Telegram, SMS y Gmail con lectura en voz alta y respuestas rápidas.",
                checked = preferences.bridgeNotifications,
                onCheckedChange = { enabled ->
                    onToggleNotifications(enabled)
                    notifAccessGranted = PhoneNotificationListener.isPermissionGranted(context)
                    if (enabled && !notifAccessGranted) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            BridgeSwitchRow(
                title = "Modo privacidad en el radio",
                subtitle = "Muestra solo el remitente o app, ocultando el texto del mensaje.",
                checked = preferences.bridgePrivacyMode,
                onCheckedChange = onTogglePrivacy
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { pickingApps = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong)
                ) {
                    Text(
                        "Apps (${preferences.bridgeAllowedApps.size})",
                        color = KazevelColors.TextPrimary,
                        fontSize = 12.sp
                    )
                }
                if (!notifAccessGranted) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KazevelColors.Amber.copy(alpha = 0.2f),
                            contentColor = KazevelColors.Amber
                        )
                    ) {
                        Text("Activar acceso", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (hasCallBridgeFeature && !callPermsGranted) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        val perms = mutableListOf(Manifest.permission.READ_PHONE_STATE)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
                        }
                        callPermLauncher.launch(perms.toTypedArray())
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KazevelColors.Emerald.copy(alpha = 0.5f))
                ) {
                    Text(
                        "Activar banner y control de llamadas en el radio",
                        color = KazevelColors.Emerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        } else {
            Text(
                text = "Edición Safe (Play Protect): no solicita permisos de notificaciones ni llamadas. Para ver mensajes y contestar llamadas en el radio, instala Kazevel Air Full.",
                color = KazevelColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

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
                Text("Conceder permiso de ubicación para estacionamiento", color = KazevelColors.Cyan, fontSize = 12.sp)
            }
        }
    }

    if (pickingApps) {
        var selected by remember { mutableStateOf(preferences.bridgeAllowedApps) }
        AlertDialog(
            onDismissRequest = { pickingApps = false },
            containerColor = KazevelColors.BgElevated,
            title = { Text("Apps permitidas", color = KazevelColors.TextPrimary, fontWeight = FontWeight.Bold) },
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
                                colors = CheckboxDefaults.colors(checkedColor = KazevelColors.Cyan)
                            )
                            Text(app.label, color = KazevelColors.TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveAllowedApps(selected)
                    pickingApps = false
                }) {
                    Text("Guardar", color = KazevelColors.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingApps = false }) {
                    Text("Cancelar", color = KazevelColors.TextSecondary)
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
            Text(title, color = KazevelColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
            color = KazevelColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (preferences.hasBackup) {
                "Último respaldo: ${timeFmt.format(Date(preferences.backupTimeMs))}"
            } else "Sin respaldo sincronizado aún.",
            color = KazevelColors.TextMuted,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onRequestBackup,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KazevelColors.BorderStrong)
            ) {
                Text("Respaldar", color = KazevelColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRestoreBackup,
                enabled = preferences.hasBackup,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KazevelColors.BorderStrong)
            ) {
                Text("Restaurar", color = KazevelColors.TextPrimary, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = clipText,
            onValueChange = { clipText = it },
            placeholder = { Text("Enviar texto o aviso al radio…", color = KazevelColors.TextMuted, fontSize = 13.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = KazevelColors.Cyan,
                unfocusedBorderColor = KazevelColors.BorderStrong,
                focusedTextColor = KazevelColors.TextPrimary,
                unfocusedTextColor = KazevelColors.TextPrimary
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
                colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.CyanDim, contentColor = KazevelColors.Cyan)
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
                colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.EmeraldDim, contentColor = KazevelColors.Emerald)
            ) {
                Text("Leer en radio", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showFavsDialog = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, KazevelColors.BorderStrong)
        ) {
            Text("Contactos favoritos ($favCount)", color = KazevelColors.TextPrimary, fontSize = 12.sp)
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
            containerColor = KazevelColors.BgElevated,
            title = { Text("Favoritos para el radio", color = KazevelColors.TextPrimary, fontWeight = FontWeight.Bold) },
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
                        colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.CyanDim, contentColor = KazevelColors.Cyan)
                    ) {
                        Text("Agregar favorito", fontWeight = FontWeight.Bold)
                    }
                    items.forEachIndexed { idx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${pair.first} · ${pair.second}", color = KazevelColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { items = items.filterIndexed { i, _ -> i != idx } }) {
                                Text("Quitar", color = KazevelColors.Red, fontSize = 11.sp)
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
                    Text("Guardar", color = KazevelColors.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFavsDialog = false }) {
                    Text("Cerrar", color = KazevelColors.TextSecondary)
                }
            }
        )
    }
}
