package com.gresoft.remote.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gresoft.remote.ui.theme.GreSoftColors

@Composable
fun GuidanceBanner(
    icon: ImageVector,
    accent: Color,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = accent.copy(alpha = 0.45f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = GreSoftColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    color = GreSoftColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onAction,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color(0xFF061018)
            )
        ) {
            Text(text = actionLabel, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
fun MissingPermissionBanner(onRequestPermissions: () -> Unit) {
    GuidanceBanner(
        icon = Icons.Rounded.Security,
        accent = GreSoftColors.Amber,
        title = "Permisos de Bluetooth requeridos",
        description = "Concede acceso a dispositivos cercanos para conectarte por SPP a GreSoft Launcher en tu radio.",
        actionLabel = "Conceder permisos",
        onAction = onRequestPermissions
    )
}

@Composable
fun BluetoothOffBanner(onEnableBluetooth: () -> Unit) {
    GuidanceBanner(
        icon = Icons.Rounded.BluetoothDisabled,
        accent = GreSoftColors.Pink,
        title = "Bluetooth desactivado",
        description = "Activa el Bluetooth del teléfono para conectarte automáticamente a tu auto.",
        actionLabel = "Activar Bluetooth",
        onAction = onEnableBluetooth
    )
}

@Composable
fun NoFavoriteBanner(onOpenConnectionTab: () -> Unit) {
    GuidanceBanner(
        icon = Icons.Rounded.DirectionsCar,
        accent = GreSoftColors.Cyan,
        title = "Selecciona tu auto",
        description = "Elige el Bluetooth de tu radio en la pestaña Conexión para habilitar la auto-reconexión.",
        actionLabel = "Elegir Bluetooth del auto",
        onAction = onOpenConnectionTab
    )
}
