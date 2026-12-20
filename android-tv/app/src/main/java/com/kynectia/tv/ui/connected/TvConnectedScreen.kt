package com.kynectia.tv.ui.connected

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.common.TvBrandLogo
import com.kynectia.tv.ui.workout.TvRemoteActionButton

@Composable
fun TvConnectedScreen(
    athleteName: String,
    pinCode: String,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenCatalog: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "connected_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val badgeAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "badge_alpha"
    )

    val rotateFocusRequester = remember { FocusRequester() }
    var keepRotateFocusTick by remember { mutableIntStateOf(0) }
    val handleRotateClick: () -> Unit = {
        keepRotateFocusTick++
        onRotateScreen()
    }
    LaunchedEffect(orientationMode, keepRotateFocusTick) {
        if (keepRotateFocusTick > 0) {
            kotlinx.coroutines.delay(90)
            try { rotateFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    if (orientationMode.isVerticalLayout) {
        // DISEÑO EN MODO VERTICAL
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvBrandLogo(
                    size = 40.dp,
                    showText = true,
                    subtitle = "PANTALLA CONECTADA"
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvRemoteActionButton(
                        icon = Icons.Default.FitnessCenter,
                        label = "Catálogo",
                        isPrimary = true,
                        compact = true,
                        onClick = onOpenCatalog
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.ScreenRotation,
                        label = "Girar",
                        compact = true,
                        onClick = handleRotateClick,
                        modifier = Modifier.focusRequester(rotateFocusRequester)
                    )
                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Mute",
                        compact = true,
                        onClick = onToggleSound
                    )
                }
            }

            // Contenido Central
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, KynectiaLime.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Badge Conectado en Vivo
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0x1F00E5A3),
                        border = androidx.compose.foundation.BorderStroke(1.dp, SuccessGreen.copy(alpha = badgeAlpha))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(SuccessGreen.copy(alpha = badgeAlpha))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "VINCULADO Y SINCRONIZADO",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                                color = SuccessGreen,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    // Icono Gigante con efecto de Pulso
                    Box(
                        modifier = Modifier
                            .scale(pulseScale)
                            .size(112.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A2438))
                            .border(2.5.dp, CianTech, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(60.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "¡PANTALLA CONECTADA!",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Atleta: $athleteName",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = KynectiaLime,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "PIN de sesión: $pinCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    // Tarjeta de Instrucciones
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DarkSurfaceVariant.copy(alpha = 0.7f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.FitnessCenter,
                                    contentDescription = null,
                                    tint = KynectiaLime,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Listo para Entrenar",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Elige tu rutina en la app de tu teléfono móvil y presiona \"Iniciar Entrenamiento\". Esta pantalla mostrará en directo tus ejercicios, series y temporizadores.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = KynectiaLime,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Esperando que inicies la rutina en tu teléfono...",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            // Footer con atajos
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvRemoteActionButton(
                    icon = Icons.Default.FitnessCenter,
                    label = "Entrenar en TV",
                    isPrimary = true,
                    onClick = onOpenCatalog,
                    modifier = Modifier.weight(1f)
                )
                TvRemoteActionButton(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    label = "Cerrar Sesión",
                    contentColor = KynectiaOrange,
                    onClick = onSignOut
                )
            }
        }
    } else {
        // DISEÑO EN MODO HORIZONTAL (16:9 Estándar TV sin desbordamientos)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header equilibrado
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvBrandLogo(
                    size = 44.dp,
                    showText = true,
                    subtitle = "MODO MONITOR • EN ESPERA"
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.FitnessCenter,
                        label = "Catálogo TV",
                        isPrimary = true,
                        onClick = onOpenCatalog
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.ScreenRotation,
                        label = "Girar",
                        onClick = handleRotateClick,
                        modifier = Modifier.focusRequester(rotateFocusRequester)
                    )
                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Mute",
                        onClick = onToggleSound
                    )
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        label = "Cerrar Sesión",
                        contentColor = KynectiaOrange,
                        onClick = onSignOut
                    )
                }
            }

            // Contenido Principal Dividido en 2 Columnas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Columna Izquierda: Icono y Estado
                Card(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, CianTech.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0x1F00E5A3),
                            border = androidx.compose.foundation.BorderStroke(1.dp, SuccessGreen.copy(alpha = badgeAlpha))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(SuccessGreen.copy(alpha = badgeAlpha))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "CONECTADO EN VIVO",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = SuccessGreen,
                                    letterSpacing = 1.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Box(
                            modifier = Modifier
                                .scale(pulseScale)
                                .size(112.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A2438))
                                .border(2.5.dp, CianTech, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(60.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "¡PANTALLA VINCULADA!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Atleta: $athleteName",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CianTech,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "PIN de sesión: $pinCode",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                // Columna Derecha: Tarjeta de Espera y Próximos Pasos
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(40.dp),
                                    shape = CircleShape,
                                    color = KynectiaLime.copy(alpha = 0.15f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.FitnessCenter,
                                            contentDescription = null,
                                            tint = KynectiaLime,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text(
                                        text = "Listo para Entrenar",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Esperando señal de inicio",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Text(
                                text = "1. Abre tu lista de rutinas en la app móvil.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "2. Selecciona la rutina que deseas realizar hoy.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "3. Presiona 'Iniciar Entrenamiento' en el teléfono.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "La pantalla grande se activará automáticamente con los videos de los ejercicios, repeticiones y descansos sincronizados en tiempo real.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                lineHeight = 18.sp
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DarkBackground,
                            border = androidx.compose.foundation.BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = KynectiaLime,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Esperando que inicies el entrenamiento...",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = KynectiaLime
                                )
                            }
                        }
                    }
                }
            }

            // Footer limpio sin atajos ocultos
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Orientación: ${orientationMode.label}  •  Usa el D-Pad y OK del control remoto para navegar",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                Text(
                    text = "Kynectia TV Live Engine",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
    }
}
