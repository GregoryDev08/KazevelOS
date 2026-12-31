package com.kazevel.air.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Garage
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazevel.air.data.AlarmAction
import com.kazevel.air.data.AlarmTxState
import com.kazevel.air.data.ConnectionState
import com.kazevel.air.data.FuelIntelligence
import com.kazevel.air.data.GarageCarItem
import com.kazevel.air.data.GarageRepository
import com.kazevel.air.data.ParkingTracker
import com.kazevel.air.data.RadioStatus
import com.kazevel.air.data.TrackingMonitor
import com.kazevel.air.data.UserPreferences
import com.kazevel.air.ui.components.GlassCard
import com.kazevel.air.ui.components.StatusPill
import com.kazevel.air.ui.theme.KazevelColors
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AutoScreen(
    connectionState: ConnectionState,
    status: RadioStatus,
    preferences: UserPreferences,
    hasBtPermissions: Boolean,
    isBtEnabled: Boolean,
    alarmTxState: AlarmTxState,
    onAlarm: (AlarmAction) -> Unit,
    onOpenSettings: () -> Unit,
    onSaveParkedHere: () -> Unit,
    onOpenParked: () -> Unit,
    onUpdateVehicle: (Long?, Float?) -> Unit,
    onRecordFuelFill: (usd: Float, liters: Float, odoKm: Int, fullTank: Boolean) -> Unit,
    onSelectGarageCar: (String) -> Unit,
    onImportCustomCarPhoto: (Uri) -> Unit,
    onSetTrackAlertsEnabled: (Boolean) -> Unit,
    onTrackEventSeen: (eventName: String, eventTs: String) -> Unit,
    onClearEvents: () -> Unit,
    onStopRadioNav: () -> Unit = {},
    onSaveTrackingCredentials: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isConnected = connectionState is ConnectionState.Connected
    var showEditDialog by remember { mutableStateOf(false) }
    var showFuelDialog by remember { mutableStateOf(false) }
    var showGarageDialog by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) onImportCustomCarPhoto(uri)
    }

    // Vehículo activo en Mi Garaje (foto propia o catálogo Ecuador)
    val effectiveCarId = preferences.selectedGarageCarId.ifBlank { status.garageCarId.ifBlank { "kazevel_default" } }
    var heroBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(effectiveCarId, preferences.customCarPhotoVersion) {
        heroBitmap = GarageRepository.loadCarBitmap(context, effectiveCarId)
    }

    // Estado de rastreo remoto (Google Sheets / 4G del radio)
    var remoteTrackState by remember { mutableStateOf("") }
    var remoteLat by remember { mutableStateOf(Double.NaN) }
    var remoteLon by remember { mutableStateOf(Double.NaN) }
    var remoteSpeed by remember { mutableStateOf(0) }
    var remoteLastPing by remember { mutableStateOf("") }
    var remoteLastEvent by remember { mutableStateOf("") }
    var remoteEventTs by remember { mutableStateOf("") }
    var remoteBusy by remember { mutableStateOf(false) }

    val nf = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val tankCap = status.tankCapacity.coerceAtLeast(10f)
    val fuelPct = (status.fuelLiters / tankCap).coerceIn(0f, 1f)

    // Inteligencia adaptativa de combustible
    val fuelAnalysis = remember(preferences.fuelLogJson, status.fuelKmPerL, tankCap) {
        val entries = FuelIntelligence.parseJson(preferences.fuelLogJson, tankCap)
        val fallback = if (status.fuelKmPerL >= 3f) status.fuelKmPerL else 11.5f
        FuelIntelligence.analyze(entries, fallbackKmPerL = fallback)
    }

    val recentTrips = remember(preferences.recentTripsJson) {
        runCatching {
            val arr = JSONArray(preferences.recentTripsJson)
            buildList {
                for (i in 0 until arr.length().coerceAtMost(8)) {
                    add(arr.getJSONObject(i))
                }
            }
        }.getOrDefault(emptyList())
    }

    val vehicleEvents = remember(preferences.vehicleEventsJson) {
        runCatching {
            val arr = JSONArray(preferences.vehicleEventsJson)
            buildList {
                for (i in 0 until arr.length().coerceAtMost(6)) {
                    add(arr.getJSONObject(i))
                }
            }
        }.getOrDefault(emptyList())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cabecera
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "KAZEVEL AIR · AUTO",
                    color = KazevelColors.Cyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "Mi Vehículo",
                    color = KazevelColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            StatusPill(
                label = if (isConnected) "Conectado · ${status.vehicle.ifBlank { "Radio" }}" else "Sin enlace",
                accent = if (isConnected) KazevelColors.Cyan else KazevelColors.Amber
            )
        }

        // Tarjeta Hero de vehículo con foto real del Garaje / foto propia
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = KazevelColors.Cyan.copy(alpha = 0.28f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF0E1D33), Color(0xFF070C16))
                        )
                    )
                    .clickable { showGarageDialog = true },
                contentAlignment = Alignment.Center
            ) {
                val bmp = heroBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Vehículo activo",
                        contentScale = if (effectiveCarId == GarageRepository.CUSTOM_CAR_ID) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (effectiveCarId == GarageRepository.CUSTOM_CAR_ID) 0.dp else 8.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = "Vehículo",
                        tint = KazevelColors.Cyan,
                        modifier = Modifier.size(64.dp)
                    )
                }

                // Botón Mi Garaje en esquina superior izquierda
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xCC060C18),
                    border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.55f)),
                    onClick = { showGarageDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Garage, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Mi Garaje", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (status.speedKmh > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = KazevelColors.CyanDim,
                        border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "${status.speedKmh} km/h",
                            color = KazevelColors.Cyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val modelLabel = if (effectiveCarId == GarageRepository.CUSTOM_CAR_ID) {
                status.vehicle.ifBlank { "Mi Auto" }
            } else {
                status.vehicle.ifBlank { GarageRepository.findModel(effectiveCarId).name }
            }
            Text(
                text = "$modelLabel · ${if (status.odoKm > 0) "${nf.format(status.odoKm)} km" else "-- km"}",
                color = KazevelColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Barra de combustible animada cian→esmeralda
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1E293B))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (status.fuelLiters > 0f) fuelPct else 0.02f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(KazevelColors.Emerald, KazevelColors.Cyan)
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Combustible · ${String.format(Locale.US, "%.1f", status.fuelLiters)} / ${tankCap.toInt()} L · ~${status.rangeKm} km",
                    color = KazevelColors.TextSecondary,
                    fontSize = 11.5.sp
                )
                Text(
                    text = "${(fuelPct * 100).toInt()}%",
                    color = KazevelColors.Cyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showEditDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, KazevelColors.BorderStrong)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = KazevelColors.TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Editar", color = KazevelColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { if (preferences.hasParkedLocation) onOpenParked() else onSaveParkedHere() },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp), tint = KazevelColors.Cyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Parqueo GPS", color = KazevelColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (preferences.hasParkedLocation) {
                val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Estacionado: ${fmt.format(Date(preferences.parkedTimeMs))}",
                        color = KazevelColors.Emerald,
                        fontSize = 11.sp
                    )
                    TextButton(onClick = onSaveParkedHere) {
                        Text("Actualizar aquí", color = KazevelColors.Cyan, fontSize = 11.sp)
                    }
                }
            }
        }

        // Navegación activa en Kazevel Navegador (handoff de ruta al celular)
        if (status.navActive) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = KazevelColors.Emerald.copy(alpha = 0.5f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Route, contentDescription = null, tint = KazevelColors.Emerald, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Navegando en el radio", color = KazevelColors.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    if (status.navEta.isNotBlank()) {
                        StatusPill(label = "ETA ${status.navEta}", accent = KazevelColors.Emerald)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = status.navDest.ifBlank { "Destino activo" },
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (status.navStep.isNotBlank() || status.navSummary.isNotBlank()) {
                    Text(
                        text = listOf(status.navSummary, status.navStep).filter { it.isNotBlank() }.joinToString(" · "),
                        color = KazevelColors.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!status.navDestLat.isNaN() && !status.navDestLon.isNaN()) {
                        Button(
                            onClick = { ParkingTracker.openInMaps(context, status.navDestLat, status.navDestLon, status.navDest.ifBlank { "Destino" }) },
                            modifier = Modifier.weight(1.2f).height(40.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.CyanDim, contentColor = KazevelColors.Cyan)
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Abrir en celular", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = onStopRadioNav,
                        modifier = Modifier.weight(0.8f).height(40.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, KazevelColors.Pink.copy(alpha = 0.55f))
                    ) {
                        Text("Detener", color = KazevelColors.Pink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Telemetría OBD-II en vivo (solo visible cuando hay un ELM327 conectado al radio)
        if (status.obdConnected) {
            val overheat = status.obdCoolantC >= 102
            val lowVolt = status.obdVoltageV > 5f && status.obdVoltageV < 11.8f
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (overheat || lowVolt || status.obdDtcCount > 0) KazevelColors.Pink.copy(alpha = 0.65f) else KazevelColors.Emerald.copy(alpha = 0.4f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = KazevelColors.Emerald, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("OBD-II en vivo", color = KazevelColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    StatusPill(
                        label = if (status.obdDtcCount > 0) "${status.obdDtcCount} falla(s)" else "OK",
                        accent = if (status.obdDtcCount > 0) KazevelColors.Pink else KazevelColors.Emerald
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ObdMiniStat("RPM", "${status.obdRpm}", KazevelColors.Cyan)
                    ObdMiniStat(
                        "Motor",
                        if (status.obdCoolantC > -100) "${status.obdCoolantC}°C" else "--",
                        if (overheat) KazevelColors.Pink else KazevelColors.Emerald
                    )
                    ObdMiniStat(
                        "Batería",
                        if (status.obdVoltageV > 5f) String.format(Locale.US, "%.1fV", status.obdVoltageV) else "--",
                        if (lowVolt) KazevelColors.Pink else KazevelColors.Amber
                    )
                    ObdMiniStat(
                        "Carga",
                        if (status.obdLoadPct >= 0) "${status.obdLoadPct}%" else "--",
                        KazevelColors.TextPrimary
                    )
                }
            }
        }

        // Control adaptativo de combustible y gastos reales + gráfica visual + reporte mensual
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = KazevelColors.Emerald.copy(alpha = 0.35f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalGasStation, contentDescription = null, tint = KazevelColors.Emerald, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rendimiento real", color = KazevelColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                val confColor = when {
                    fuelAnalysis.confidencePct >= 65 -> KazevelColors.Emerald
                    fuelAnalysis.confidencePct >= 30 -> KazevelColors.Cyan
                    else -> KazevelColors.Amber
                }
                StatusPill(
                    label = if (fuelAnalysis.confidencePct > 0) "Confianza ${fuelAnalysis.confidencePct}%" else "Aprendiendo",
                    accent = confColor
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = String.format(Locale.US, "%.1f km/gal", fuelAnalysis.learnedKmPerGal),
                        color = KazevelColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f km/L · $%.2f / km · %s", fuelAnalysis.learnedKmPerL, fuelAnalysis.avgUsdPerKm, fuelAnalysis.modeLabel),
                        color = KazevelColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                val (trendIcon, trendColor) = when (fuelAnalysis.trend) {
                    "Mejorando" -> Icons.AutoMirrored.Rounded.TrendingUp to KazevelColors.Emerald
                    "Bajando" -> Icons.AutoMirrored.Rounded.TrendingDown to KazevelColors.Pink
                    else -> Icons.AutoMirrored.Rounded.TrendingFlat to KazevelColors.Cyan
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = trendColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, trendColor.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(trendIcon, contentDescription = null, tint = trendColor, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(fuelAnalysis.trend, color = trendColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Gráfica visual del aprendizaje (Canvas nativo sin librerías externas)
            if (fuelAnalysis.recentSamplesKmPerGal.size >= 2) {
                Spacer(modifier = Modifier.height(10.dp))
                FuelSparklineChart(
                    samples = fuelAnalysis.recentSamplesKmPerGal,
                    avgValue = fuelAnalysis.learnedKmPerGal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            val monthGal = fuelAnalysis.monthLiters / FuelIntelligence.LITERS_PER_GALLON
            Text(
                text = String.format(Locale.US, "Este mes: $%.2f · %.1f gal (%d cargas)", fuelAnalysis.monthUsd, monthGal, fuelAnalysis.monthFills),
                color = KazevelColors.TextSecondary,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = KazevelColors.BgDeep,
                border = BorderStroke(1.dp, KazevelColors.BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$10 ≈ ${fuelAnalysis.predictKmForUsd(10f)} km",
                        color = KazevelColors.Cyan,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$20 ≈ ${fuelAnalysis.predictKmForUsd(20f)} km",
                        color = KazevelColors.Emerald,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "1 gal ≈ ${fuelAnalysis.learnedKmPerGal.toInt()} km",
                        color = KazevelColors.Amber,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showFuelDialog = true },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.Emerald.copy(alpha = 0.22f), contentColor = KazevelColors.Emerald),
                    border = BorderStroke(1.dp, KazevelColors.Emerald.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Tanqueada", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
                OutlinedButton(
                    onClick = {
                        val tripsKm = recentTrips.sumOf { it.optDouble("km", 0.0) }
                        val report = FuelIntelligence.buildMonthlyReportText(
                            vehicleName = status.vehicle,
                            odoKm = status.odoKm,
                            analysis = fuelAnalysis,
                            recentTripsCount = recentTrips.size,
                            recentTripsKm = tripsKm
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Reporte mensual · Kazevel Air")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Compartir reporte mensual"))
                        }.onFailure {
                            onShowMessage("No se pudo abrir el menú de compartir")
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KazevelColors.Cyan.copy(alpha = 0.45f))
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Reporte", color = KazevelColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }

        // Control de Alarma BLE (solo visible si el usuario activó el módulo)
        if (preferences.btAlarmEnabled) {
            AlarmPanel(
                preferences = preferences,
                txState = alarmTxState,
                hasBtPermissions = hasBtPermissions,
                isBtEnabled = isBtEnabled,
                onSend = onAlarm,
                onOpenSettings = onOpenSettings
            )
        }

        // Últimos viajes reales sincronizados
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Route, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Últimos viajes", color = KazevelColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = if (status.tripKm > 0f) "TRIP ${String.format(Locale.US, "%.2f km", status.tripKm)}" else "",
                    color = KazevelColors.Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (recentTrips.isEmpty()) {
                Text(
                    text = "Los recorridos registrados por GPS en el radio aparecerán aquí al terminar cada viaje.",
                    color = KazevelColors.TextSecondary,
                    fontSize = 12.sp
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
                recentTrips.forEach { trip ->
                    val s = trip.optLong("s", 0L)
                    val e = trip.optLong("e", s)
                    val km = trip.optDouble("km", 0.0)
                    val maxKmh = trip.optInt("max", 0)
                    val mins = ((e - s) / 60_000L).coerceAtLeast(1L)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${if (s > 0) fmt.format(Date(s)) else "--"} · $mins min",
                            color = KazevelColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f km · Máx %d km/h", km, maxKmh),
                            color = KazevelColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Rastreo remoto GPS, geocerca y Modo Robo (4G/Wi-Fi del radio)
        val effId = preferences.trackingDeviceId.ifBlank { status.radioDeviceId }
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (remoteTrackState == "LOCKED") KazevelColors.Pink.copy(alpha = 0.65f) else KazevelColors.BorderSubtle
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = KazevelColors.Pink, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rastreo y Modo Robo", color = KazevelColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (remoteTrackState.isNotBlank()) {
                    StatusPill(
                        label = if (remoteTrackState == "LOCKED") "BLOQUEADO" else "NORMAL",
                        accent = if (remoteTrackState == "LOCKED") KazevelColors.Pink else KazevelColors.Emerald
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (effId.isBlank() || preferences.trackingPin.isBlank())
                    "Configura el ID del radio y tu PIN de dueño en Enlace para rastrear o bloquear el vehículo a distancia."
                else if (remoteLastPing.isNotBlank())
                    "Último reporte: $remoteLastPing · $remoteSpeed km/h" + (if (remoteLastEvent.isNotBlank()) "\nEvento: $remoteLastEvent ($remoteEventTs)" else "")
                else
                    "Equipo: $effId · Monitoreo en segundo plano activo cuando las alertas están encendidas.",
                color = KazevelColors.TextSecondary,
                fontSize = 12.sp
            )
            if (effId.isNotBlank() && preferences.trackingPin.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Alertas de encendido y movimiento", color = KazevelColors.TextSecondary, fontSize = 12.sp)
                    Switch(
                        checked = preferences.trackAlertsEnabled,
                        onCheckedChange = onSetTrackAlertsEnabled
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !remoteBusy,
                        onClick = {
                            remoteBusy = true
                            scope.launch {
                                val res = TrackingMonitor.queryApi("track_status", effId, preferences.trackingPin)
                                remoteBusy = false
                                if (res != null && res.optBoolean("ok", false)) {
                                    remoteTrackState = res.optString("estado_robo", "NORMAL")
                                    remoteLat = res.optDouble("lat", Double.NaN)
                                    remoteLon = res.optDouble("lon", Double.NaN)
                                    remoteSpeed = res.optInt("velocidad", 0)
                                    remoteLastPing = res.optString("ultimo_ping", "")
                                    remoteLastEvent = res.optString("ultimo_evento", "")
                                    remoteEventTs = res.optString("evento_ts", "")
                                    if (remoteLastEvent.isNotBlank() && remoteEventTs.isNotBlank()) {
                                        onTrackEventSeen(remoteLastEvent, remoteEventTs)
                                    }
                                    onShowMessage("Estado: $remoteTrackState")
                                } else {
                                    onShowMessage(res?.optString("error") ?: "Sin conexión")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.CyanDim, contentColor = KazevelColors.Cyan),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Consultar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    if (!remoteLat.isNaN() && !remoteLon.isNaN()) {
                        Button(
                            onClick = { ParkingTracker.openInMaps(context, remoteLat, remoteLon, "Kazevel OS") },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.Emerald.copy(alpha = 0.2f), contentColor = KazevelColors.Emerald),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ver mapa", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val locked = remoteTrackState == "LOCKED"
                    Button(
                        enabled = !remoteBusy,
                        onClick = {
                            remoteBusy = true
                            scope.launch {
                                val cmd = if (locked) "UNLOCK" else "LOCK"
                                val res = TrackingMonitor.queryApi("track_cmd", effId, preferences.trackingPin, cmd, if (locked) "" else "Vehículo bloqueado por el propietario.")
                                remoteBusy = false
                                if (res != null && res.optBoolean("ok", false)) {
                                    remoteTrackState = res.optString("estado_robo", if (locked) "NORMAL" else "LOCKED")
                                    onShowMessage(if (locked) "Orden de desbloqueo enviada" else "Modo Robo activado remotamente")
                                } else {
                                    onShowMessage(res?.optString("error") ?: "Error enviando orden")
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (locked) KazevelColors.Emerald else KazevelColors.Pink,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (locked) "Desbloquear" else "Modo Robo", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Button(
                        enabled = !remoteBusy,
                        onClick = {
                            remoteBusy = true
                            scope.launch {
                                val res = TrackingMonitor.queryApi("track_cmd", effId, preferences.trackingPin, "SIREN", "")
                                remoteBusy = false
                                onShowMessage(if (res?.optBoolean("ok") == true) "Alerta sonora enviada" else "Error al enviar")
                            }
                        },
                        modifier = Modifier.weight(0.9f),
                        colors = ButtonDefaults.buttonColors(containerColor = KazevelColors.CardHighlight, contentColor = KazevelColors.Amber),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Alerta", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Línea de tiempo unificada de actividad del vehículo
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Actividad del vehículo", color = KazevelColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (vehicleEvents.isNotEmpty()) {
                    TextButton(onClick = onClearEvents) {
                        Text("Limpiar", color = KazevelColors.TextMuted, fontSize = 11.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (vehicleEvents.isEmpty()) {
                Text(
                    text = "Aquí verás encendidos, alertas OBD, parqueos, tanqueadas y carreras 0–100.",
                    color = KazevelColors.TextSecondary,
                    fontSize = 12.sp
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
                vehicleEvents.forEach { ev ->
                    val kind = ev.optString("kind", "")
                    val title = ev.optString("title", "")
                    val detail = ev.optString("detail", "")
                    val ts = ev.optLong("ts", 0L)
                    val (icon, tint) = when (kind) {
                        "fuel" -> Icons.Rounded.LocalGasStation to KazevelColors.Emerald
                        "obd" -> Icons.Rounded.Warning to KazevelColors.Pink
                        "drag" -> Icons.Rounded.Timer to KazevelColors.Amber
                        "park" -> Icons.Rounded.MyLocation to KazevelColors.Cyan
                        "track", "valet" -> Icons.Rounded.GpsFixed to KazevelColors.Pink
                        "maint" -> Icons.Rounded.Build to KazevelColors.Amber
                        else -> Icons.Rounded.Route to KazevelColors.Cyan
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, color = KazevelColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(detail, color = KazevelColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (ts > 0L) {
                            Text(fmt.format(Date(ts)), color = KazevelColors.TextMuted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        // Espacio para no quedar tapado por la barra flotante + botón radial
        Spacer(modifier = Modifier.height(104.dp))
    }

    // Modal "Mi Garaje" (foto propia + 15 modelos del catálogo Ecuador)
    if (showGarageDialog) {
        val hasCustom = remember(preferences.customCarPhotoVersion) {
            GarageRepository.hasCustomCarPhoto(context)
        }
        var customBmp by remember { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(hasCustom, preferences.customCarPhotoVersion) {
            if (hasCustom) customBmp = GarageRepository.loadCarBitmap(context, GarageRepository.CUSTOM_CAR_ID)
        }
        val items = remember {
            listOf(GarageCarItem(GarageRepository.CUSTOM_CAR_ID, "Mi Auto (Foto propia)", "Propio", "Personal")) +
                GarageRepository.catalog
        }

        AlertDialog(
            onDismissRequest = { showGarageDialog = false },
            containerColor = Color(0xFF0A1120),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mi Garaje", color = Color.White, fontWeight = FontWeight.ExtraBold)
                    TextButton(onClick = { photoPicker.launch("image/*") }) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, tint = KazevelColors.Cyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Subir foto", color = KazevelColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.id }) { car ->
                        val isCustom = car.id == GarageRepository.CUSTOM_CAR_ID
                        val selected = effectiveCarId == car.id
                        var tileBmp by remember(car.id, preferences.customCarPhotoVersion) {
                            mutableStateOf<Bitmap?>(if (isCustom) customBmp else null)
                        }
                        if (!isCustom) {
                            LaunchedEffect(car.id) {
                                tileBmp = GarageRepository.loadCarBitmap(context, car.id)
                            }
                        } else {
                            tileBmp = customBmp
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) KazevelColors.CyanDim else KazevelColors.BgDeep,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) KazevelColors.Cyan else KazevelColors.BorderSubtle
                            ),
                            onClick = {
                                if (isCustom && !hasCustom) {
                                    photoPicker.launch("image/*")
                                } else {
                                    onSelectGarageCar(car.id)
                                    showGarageDialog = false
                                }
                            }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0E182B)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val b = tileBmp
                                    if (b != null) {
                                        Image(
                                            bitmap = b.asImageBitmap(),
                                            contentDescription = car.name,
                                            contentScale = if (isCustom) ContentScale.Crop else ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (isCustom) Icons.Rounded.AddAPhoto else Icons.Rounded.DirectionsCar,
                                            contentDescription = null,
                                            tint = if (isCustom) KazevelColors.Cyan else KazevelColors.TextMuted,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isCustom && !hasCustom) "+ Mi foto" else car.name,
                                    color = if (selected) KazevelColors.Cyan else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (selected) "ACTIVO" else car.category,
                                    color = if (selected) KazevelColors.Emerald else KazevelColors.TextMuted,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGarageDialog = false }) { Text("Cerrar") }
            }
        )
    }

    if (showEditDialog) {
        var odoText by remember { mutableStateOf(if (status.odoKm > 0) status.odoKm.toString() else "") }
        var fuelText by remember { mutableStateOf(if (status.fuelLiters > 0f) String.format(Locale.US, "%.1f", status.fuelLiters) else "") }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = Color(0xFF0D1526),
            title = { Text("Actualizar odómetro y combustible", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = odoText,
                        onValueChange = { odoText = it.filter(Char::isDigit) },
                        label = { Text("Odómetro (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = fuelText,
                        onValueChange = { fuelText = it },
                        label = { Text("Combustible (Litros)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val odo = odoText.toLongOrNull()
                    val fuel = fuelText.replace(',', '.').toFloatOrNull()
                    onUpdateVehicle(odo, fuel)
                    showEditDialog = false
                }) {
                    Text("Enviar al radio")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showFuelDialog) {
        var usdText by remember { mutableStateOf("") }
        var qtyText by remember { mutableStateOf("") }
        var useGallons by remember { mutableStateOf(true) }
        var odoText by remember { mutableStateOf(if (status.odoKm > 0) status.odoKm.toString() else "") }
        var fullTank by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showFuelDialog = false },
            containerColor = Color(0xFF0D1526),
            title = { Text("Registrar tanqueada", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = usdText,
                        onValueChange = { usdText = it },
                        label = { Text("Monto pagado (USD)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it },
                            label = { Text(if (useGallons) "Galones" else "Litros") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { useGallons = !useGallons },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (useGallons) "GAL" else "L", fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedTextField(
                        value = odoText,
                        onValueChange = { odoText = it.filter(Char::isDigit) },
                        label = { Text("Odómetro actual (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = fullTank, onCheckedChange = { fullTank = it })
                        Text("Tanque lleno (mayor precisión)", color = KazevelColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val usd = usdText.replace(',', '.').toFloatOrNull() ?: 0f
                    val qty = qtyText.replace(',', '.').toFloatOrNull() ?: 0f
                    val liters = if (useGallons) qty * FuelIntelligence.LITERS_PER_GALLON else qty
                    val odo = odoText.toIntOrNull() ?: status.odoKm.toInt()
                    onRecordFuelFill(usd, liters, odo, fullTank)
                    showFuelDialog = false
                }) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFuelDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun FuelSparklineChart(
    samples: List<Float>,
    avgValue: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF070D19),
        border = BorderStroke(1.dp, KazevelColors.BorderSubtle)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            val minV = (samples.minOrNull() ?: 0f).coerceAtMost(avgValue) * 0.85f
            val maxV = ((samples.maxOrNull() ?: 1f).coerceAtLeast(avgValue) * 1.1f).coerceAtLeast(minV + 1f)
            val range = maxV - minV
            val count = samples.size
            val slotW = size.width / count.coerceAtLeast(1)
            val barW = (slotW * 0.45f).coerceAtMost(22f)

            // Línea de promedio aprendido
            val avgY = size.height - ((avgValue - minV) / range) * size.height
            drawLine(
                color = Color(0x6638BDF8),
                start = Offset(0f, avgY),
                end = Offset(size.width, avgY),
                strokeWidth = 2f
            )

            // Barras + línea de tendencia
            val linePath = Path()
            samples.forEachIndexed { i, v ->
                val cx = slotW * i + slotW / 2f
                val frac = ((v - minV) / range).coerceIn(0.08f, 1f)
                val barH = frac * size.height
                val topY = size.height - barH
                drawRoundRect(
                    color = if (v >= avgValue) Color(0x5510B981) else Color(0x55F59E0B),
                    topLeft = Offset(cx - barW / 2f, topY),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                if (i == 0) linePath.moveTo(cx, topY) else linePath.lineTo(cx, topY)
                drawCircle(
                    color = if (v >= avgValue) Color(0xFF10B981) else Color(0xFFF59E0B),
                    radius = 4.5f,
                    center = Offset(cx, topY)
                )
            }
            drawPath(
                path = linePath,
                color = Color(0xFF38BDF8),
                style = Stroke(width = 3f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun ObdMiniStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = KazevelColors.TextMuted, fontSize = 10.sp)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}
