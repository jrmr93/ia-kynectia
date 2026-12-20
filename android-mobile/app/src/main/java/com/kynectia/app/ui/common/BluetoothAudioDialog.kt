package com.kynectia.app.ui.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kynectia.app.music.BluetoothAudioManager
import com.kynectia.app.music.BtAudioDeviceItem
import com.kynectia.app.theme.*

/**
 * Panel completo de gestión Bluetooth de audio para Android Mobile:
 * - Escanear dispositivos cercanos
 * - Vincular nuevos audífonos / parlantes
 * - Forzar conexión directa y elegir el dispositivo predeterminado
 */
@Composable
fun MobileBluetoothAudioDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val btState by BluetoothAudioManager.state.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        BluetoothAudioManager.refreshState(context)
        if (BluetoothAudioManager.hasPermissions(context)) {
            BluetoothAudioManager.startScan(context)
        }
    }

    LaunchedEffect(Unit) {
        BluetoothAudioManager.refreshState(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            BluetoothAudioManager.stopScan(context)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.2.dp, CianTech.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (btState.connectedDeviceName != null) SuccessGreen.copy(alpha = 0.18f)
                                    else CianTech.copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (btState.connectedDeviceName != null) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = if (btState.connectedDeviceName != null) SuccessGreen else CianTech,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Audio Bluetooth",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = when {
                                    btState.connectedDeviceName != null -> "Conectado: ${btState.connectedDeviceName}"
                                    btState.defaultDeviceName != null -> "Predeterminado: ${btState.defaultDeviceName}"
                                    else -> "Escanea, vincula y elige tu predeterminado"
                                },
                                fontSize = 11.sp,
                                color = if (btState.connectedDeviceName != null) SuccessGreen else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }

                // Banner de estado en vivo
                if (!btState.statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CianTech.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (btState.isScanning || btState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = CianTech
                                )
                            } else {
                                Icon(Icons.Default.Info, contentDescription = null, tint = CianTech, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                text = btState.statusMessage!!,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 2
                            )
                        }
                    }
                }

                // Acciones principales
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!BluetoothAudioManager.hasPermissions(context)) {
                                permissionLauncher.launch(BluetoothAudioManager.requiredPermissions())
                            } else if (btState.isScanning) {
                                BluetoothAudioManager.stopScan(context)
                            } else {
                                BluetoothAudioManager.startScan(context)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(
                            imageVector = if (btState.isScanning) Icons.Default.Stop else Icons.Default.BluetoothSearching,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (btState.isScanning) "Detener" else "Escanear",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = { BluetoothAudioManager.openBluetoothSettings(context) },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, DarkBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(0.95f)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Ajustes BT", fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Aviso si faltan permisos o Bluetooth apagado
                if (!btState.hasPermissions) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Concede permisos de Bluetooth para escanear, vincular y conectar tu audio desde Kynectia.",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            Button(
                                onClick = { permissionLauncher.launch(BluetoothAudioManager.requiredPermissions()) },
                                colors = ButtonDefaults.buttonColors(containerColor = CalorieOrange, contentColor = Blanco),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Conceder permisos", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else if (!btState.isEnabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "El Bluetooth está apagado.",
                                fontSize = 12.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { BluetoothAudioManager.openBluetoothSettings(context) }) {
                                Text("Activar", color = CalorieOrange, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Dispositivo predeterminado guardado
                if (!btState.defaultDeviceAddress.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkBackground,
                        border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "PREDETERMINADO (TOQUE CORTO)",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CalorieOrange,
                                        letterSpacing = 0.6.sp
                                    )
                                    Text(
                                        text = btState.defaultDeviceName ?: btState.defaultDeviceAddress!!,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { BluetoothAudioManager.forceConnectDefault(context) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.BluetoothConnected, contentDescription = "Conectar", tint = SuccessGreen, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { BluetoothAudioManager.clearDefaultDevice(context) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Quitar", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Listas desplazables
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "VINCULADOS (${btState.pairedDevices.size})",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.8.sp
                    )

                    if (btState.pairedDevices.isEmpty()) {
                        Text(
                            text = "No hay dispositivos vinculados todavía. Toca 'Escanear' para buscar audífonos o parlantes.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    } else {
                        btState.pairedDevices.forEach { dev ->
                            MobileBtDeviceCard(
                                device = dev,
                                onConnect = { BluetoothAudioManager.connectToDevice(context, dev.address, dev.name) },
                                onPair = { BluetoothAudioManager.pairAndConnect(context, dev.address, dev.name) },
                                onSetDefault = { BluetoothAudioManager.setDefaultDevice(context, dev.address, dev.name) }
                            )
                        }
                    }

                    HorizontalDivider(color = DarkBorder)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "DISPONIBLES CERCANOS (${btState.discoveredDevices.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = CalorieOrange,
                            letterSpacing = 0.8.sp
                        )
                        if (btState.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = CalorieOrange
                            )
                        }
                    }

                    if (btState.discoveredDevices.isEmpty()) {
                        Text(
                            text = if (btState.isScanning) {
                                "Buscando dispositivos Bluetooth cercanos en modo emparejamiento..."
                            } else {
                                "Toca 'Escanear' para encontrar nuevos dispositivos de audio."
                            },
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    } else {
                        btState.discoveredDevices.forEach { dev ->
                            MobileBtDeviceCard(
                                device = dev,
                                onConnect = { BluetoothAudioManager.connectToDevice(context, dev.address, dev.name) },
                                onPair = { BluetoothAudioManager.pairAndConnect(context, dev.address, dev.name) },
                                onSetDefault = { BluetoothAudioManager.setDefaultDevice(context, dev.address, dev.name) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileBtDeviceCard(
    device: BtAudioDeviceItem,
    onConnect: () -> Unit,
    onPair: () -> Unit,
    onSetDefault: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DarkBackground,
        border = BorderStroke(
            1.dp,
            when {
                device.isConnected -> SuccessGreen.copy(alpha = 0.7f)
                device.isDefault -> CalorieOrange.copy(alpha = 0.65f)
                else -> DarkBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                device.isConnected -> SuccessGreen.copy(alpha = 0.18f)
                                device.isAudioDevice -> CianTech.copy(alpha = 0.16f)
                                else -> DarkSurfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            device.isAudioDevice -> Icons.Default.Headphones
                            device.isBonded -> Icons.Default.Bluetooth
                            else -> Icons.Default.BluetoothSearching
                        },
                        contentDescription = null,
                        tint = when {
                            device.isConnected -> SuccessGreen
                            device.isAudioDevice -> CianTech
                            else -> TextSecondary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = device.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (device.isConnected) {
                            Surface(shape = RoundedCornerShape(999.dp), color = SuccessGreen.copy(alpha = 0.2f)) {
                                Text(
                                    text = "CONECTADO",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = SuccessGreen,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (device.isDefault) {
                            Surface(shape = RoundedCornerShape(999.dp), color = CalorieOrange.copy(alpha = 0.2f)) {
                                Text(
                                    text = "PREDET.",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CalorieOrange,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = buildString {
                            append(device.address)
                            if (device.isAudioDevice) append(" • Audio")
                            if (device.isBonding) append(" • Vinculando...")
                        },
                        fontSize = 10.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (device.isBonded) {
                    Button(
                        onClick = onConnect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (device.isConnected) DarkSurfaceVariant else KynectiaLime,
                            contentColor = if (device.isConnected) TextPrimary else Blanco
                        ),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Icon(Icons.Default.BluetoothConnected, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(if (device.isConnected) "Reconectar" else "Conectar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onSetDefault,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, if (device.isDefault) CalorieOrange else DarkBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Icon(
                            imageVector = if (device.isDefault) Icons.Default.Star else Icons.Default.StarOutline,
                            contentDescription = null,
                            tint = if (device.isDefault) CalorieOrange else TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (device.isDefault) "Predeterminado" else "Predet.",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (device.isDefault) CalorieOrange else TextPrimary
                        )
                    }
                } else {
                    Button(
                        onClick = onPair,
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                    ) {
                        Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (device.isBonding) "Vinculando..." else "Vincular y Conectar",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
