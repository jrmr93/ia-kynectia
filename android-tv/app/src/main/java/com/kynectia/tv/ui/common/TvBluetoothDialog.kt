package com.kynectia.tv.ui.common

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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.music.TvBluetoothAudioManager
import com.kynectia.tv.music.TvBtAudioDeviceItem
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import kotlinx.coroutines.delay

/**
 * Panel modal orientado (respeta todas las rotaciones de pantalla TV) para:
 * - Escanear dispositivos Bluetooth de audio cercanos
 * - Vincular nuevos parlantes / audífonos
 * - Conectar directamente y elegir el dispositivo de audio predeterminado
 */
@Composable
fun TvBluetoothAudioDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val orientation = LocalTvOrientation.current
    val isVertical = orientation.isVerticalLayout
    val btState by TvBluetoothAudioManager.state.collectAsState()
    val scanFocusRequester = remember { FocusRequester() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        TvBluetoothAudioManager.refreshState(context)
        if (TvBluetoothAudioManager.hasPermissions(context)) {
            TvBluetoothAudioManager.startScan(context)
        }
    }

    LaunchedEffect(Unit) {
        TvBluetoothAudioManager.refreshState(context)
        delay(120)
        try { scanFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    DisposableEffect(Unit) {
        onDispose {
            TvBluetoothAudioManager.stopScan(context)
        }
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.76f)
                .widthIn(max = 720.dp)
                .fillMaxHeight(if (isVertical) 0.86f else 0.86f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isVertical) 16.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Encabezado
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (btState.connectedDeviceName != null) SuccessGreen.copy(alpha = 0.2f)
                                    else CianTech.copy(alpha = 0.18f)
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
                                text = "AUDIO BLUETOOTH TV",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    btState.connectedDeviceName != null -> "Conectado: ${btState.connectedDeviceName}"
                                    btState.defaultDeviceName != null -> "Predeterminado: ${btState.defaultDeviceName}"
                                    else -> "Escanea, vincula y elige tu parlante o audífono predeterminado"
                                },
                                fontSize = 11.sp,
                                color = if (btState.connectedDeviceName != null) SuccessGreen else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = if (isVertical) "" else "Cerrar",
                        compact = true,
                        onClick = onDismiss
                    )
                }

                // Banner de estado en vivo
                if (!btState.statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CianTech.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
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
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Barra de acciones rápidas (Escanear, Conectar Predet., Ajustes BT)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvRemoteActionButton(
                        icon = if (btState.isScanning) Icons.Default.Stop else Icons.Default.BluetoothSearching,
                        label = if (btState.isScanning) "Detener" else "Escanear",
                        isPrimary = true,
                        compact = isVertical,
                        onClick = {
                            if (!TvBluetoothAudioManager.hasPermissions(context)) {
                                permissionLauncher.launch(TvBluetoothAudioManager.requiredPermissions())
                            } else if (btState.isScanning) {
                                TvBluetoothAudioManager.stopScan(context)
                            } else {
                                TvBluetoothAudioManager.startScan(context)
                            }
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .focusRequester(scanFocusRequester)
                    )

                    if (!btState.defaultDeviceAddress.isNullOrBlank()) {
                        TvRemoteActionButton(
                            icon = Icons.Default.BluetoothConnected,
                            label = if (isVertical) "Conectar" else "Forzar Conexión",
                            compact = isVertical,
                            contentColor = SuccessGreen,
                            onClick = {
                                if (!TvBluetoothAudioManager.hasPermissions(context)) {
                                    permissionLauncher.launch(TvBluetoothAudioManager.requiredPermissions())
                                } else {
                                    TvBluetoothAudioManager.forceConnectDefault(context)
                                }
                            },
                            modifier = Modifier.weight(1.1f)
                        )
                    }

                    TvRemoteActionButton(
                        icon = Icons.Default.Settings,
                        label = "Ajustes BT",
                        compact = isVertical,
                        onClick = { TvBluetoothAudioManager.openBluetoothSettings(context) },
                        modifier = Modifier.weight(0.95f)
                    )
                }

                // Aviso de permisos o Bluetooth apagado
                if (!btState.hasPermissions) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Necesitas conceder permiso de Bluetooth para escanear y conectar dispositivos de audio desde Kynectia TV.",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Security,
                                label = "Conceder permisos Bluetooth",
                                isPrimary = true,
                                compact = true,
                                onClick = { permissionLauncher.launch(TvBluetoothAudioManager.requiredPermissions()) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else if (!btState.isEnabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "El Bluetooth de la TV está desactivado.",
                                fontSize = 12.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.SettingsBluetooth,
                                label = "Activar",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvBluetoothAudioManager.openBluetoothSettings(context) }
                            )
                        }
                    }
                }

                // Tarjeta del dispositivo predeterminado actual
                if (!btState.defaultDeviceAddress.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkBackground,
                        border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.55f))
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
                                Icon(Icons.Default.Star, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "PREDETERMINADO (PULSACIÓN CORTA)",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = KynectiaOrange,
                                        letterSpacing = 0.7.sp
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
                            TvRemoteActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = "Quitar",
                                compact = true,
                                contentColor = TextSecondary,
                                onClick = { TvBluetoothAudioManager.clearDefaultDevice(context) }
                            )
                        }
                    }
                }

                // Listas desplazables: Vinculados + Disponibles (Escaneados)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "DISPOSITIVOS VINCULADOS (${btState.pairedDevices.size})",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.8.sp
                    )

                    if (btState.pairedDevices.isEmpty()) {
                        Text(
                            text = "No hay dispositivos vinculados aún. Pulsa 'Escanear' para buscar parlantes o audífonos cercanos.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    } else {
                        btState.pairedDevices.forEach { dev ->
                            TvBluetoothDeviceRow(
                                device = dev,
                                isVertical = isVertical,
                                onConnect = { TvBluetoothAudioManager.connectToDevice(context, dev.address, dev.name) },
                                onPair = { TvBluetoothAudioManager.pairAndConnect(context, dev.address, dev.name) },
                                onSetDefault = { TvBluetoothAudioManager.setDefaultDevice(context, dev.address, dev.name) }
                            )
                        }
                    }

                    HorizontalDivider(color = DarkBorder, modifier = Modifier.padding(vertical = 2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "DISPONIBLES CERCANOS (${btState.discoveredDevices.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = KynectiaOrange,
                            letterSpacing = 0.8.sp
                        )
                        if (btState.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = KynectiaOrange
                            )
                        }
                    }

                    if (btState.discoveredDevices.isEmpty()) {
                        Text(
                            text = if (btState.isScanning) {
                                "Buscando dispositivos Bluetooth en modo emparejamiento..."
                            } else {
                                "Pulsa 'Escanear' para descubrir nuevos parlantes o audífonos Bluetooth."
                            },
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    } else {
                        btState.discoveredDevices.forEach { dev ->
                            TvBluetoothDeviceRow(
                                device = dev,
                                isVertical = isVertical,
                                onConnect = { TvBluetoothAudioManager.connectToDevice(context, dev.address, dev.name) },
                                onPair = { TvBluetoothAudioManager.pairAndConnect(context, dev.address, dev.name) },
                                onSetDefault = { TvBluetoothAudioManager.setDefaultDevice(context, dev.address, dev.name) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvBluetoothDeviceRow(
    device: TvBtAudioDeviceItem,
    isVertical: Boolean,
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
                device.isDefault -> KynectiaOrange.copy(alpha = 0.65f)
                else -> DarkBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                device.isConnected -> SuccessGreen.copy(alpha = 0.2f)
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (device.isDefault) {
                            Surface(shape = RoundedCornerShape(999.dp), color = KynectiaOrange.copy(alpha = 0.2f)) {
                                Text(
                                    text = "PREDET.",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = KynectiaOrange,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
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

                if (!isVertical) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (device.isBonded) {
                            TvRemoteActionButton(
                                icon = Icons.Default.BluetoothConnected,
                                label = if (device.isConnected) "Reconectar" else "Conectar",
                                isPrimary = !device.isConnected,
                                compact = true,
                                onClick = onConnect
                            )
                            TvRemoteActionButton(
                                icon = if (device.isDefault) Icons.Default.Star else Icons.Default.StarOutline,
                                label = "Predet.",
                                contentColor = if (device.isDefault) KynectiaOrange else TextPrimary,
                                compact = true,
                                onClick = onSetDefault
                            )
                        } else {
                            TvRemoteActionButton(
                                icon = Icons.Default.AddLink,
                                label = if (device.isBonding) "Vinculando..." else "Vincular",
                                isPrimary = true,
                                compact = true,
                                onClick = onPair
                            )
                        }
                    }
                }
            }

            if (isVertical) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (device.isBonded) {
                        TvRemoteActionButton(
                            icon = Icons.Default.BluetoothConnected,
                            label = if (device.isConnected) "Reconectar" else "Conectar",
                            isPrimary = !device.isConnected,
                            compact = true,
                            onClick = onConnect,
                            modifier = Modifier.weight(1f)
                        )
                        TvRemoteActionButton(
                            icon = if (device.isDefault) Icons.Default.Star else Icons.Default.StarOutline,
                            label = if (device.isDefault) "Predeterminado" else "Hacer Predet.",
                            contentColor = if (device.isDefault) KynectiaOrange else TextPrimary,
                            compact = true,
                            onClick = onSetDefault,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TvRemoteActionButton(
                            icon = Icons.Default.AddLink,
                            label = if (device.isBonding) "Vinculando..." else "Vincular y Conectar",
                            isPrimary = true,
                            compact = true,
                            onClick = onPair,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
