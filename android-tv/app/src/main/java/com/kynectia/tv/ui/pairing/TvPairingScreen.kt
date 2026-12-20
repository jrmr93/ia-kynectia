package com.kynectia.tv.ui.pairing

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.common.TvBrandLogo
import com.kynectia.tv.ui.workout.TvRemoteActionButton

@Composable
fun TvPairingScreen(
    pinCode: String,
    qrPayload: String,
    isLoading: Boolean,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    onRefreshCode: () -> Unit,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTheme: () -> Unit = {},
    onOpenCatalog: () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    val qrBitmap = remember(qrPayload) {
        generateRealQrBitmap(qrPayload, 512)
    }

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
        // DISEÑO VERTICAL PARA VINCULACIÓN
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(horizontal = 24.dp, vertical = 18.dp),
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
                    subtitle = "MODO SALA VERTICAL"
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TvRemoteActionButton(
                        icon = Icons.Default.FitnessCenter,
                        label = "Local",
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
                        icon = if (TvThemeManager.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        label = if (TvThemeManager.isDarkTheme) "Claro" else "Oscuro",
                        compact = true,
                        onClick = onToggleTheme
                    )
                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Mute",
                        compact = true,
                        onClick = onToggleSound
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // PIN y QR en el centro ocupando el espacio principal
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(22.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    Text(
                        text = "CÓDIGO PIN DE VINCULACIÓN",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = KynectiaLime,
                        letterSpacing = 1.5.sp
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val digits = if (pinCode.isNotBlank()) pinCode.toCharArray() else "------".toCharArray()
                        digits.forEach { char ->
                            Box(
                                modifier = Modifier
                                    .size(width = 46.dp, height = 64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DarkSurfaceVariant)
                                    .border(2.dp, KynectiaLime, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = char.toString(),
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR de Vinculación",
                                modifier = Modifier.fillMaxSize(),
                                filterQuality = FilterQuality.None
                            )
                        } else {
                            CircularProgressIndicator(color = Color(0xFF090D12), modifier = Modifier.size(36.dp))
                        }
                    }

                    Text(
                        text = "Escanea el código QR con tu móvil para iniciar sesión",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Indicador inferior
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(KynectiaLime.copy(alpha = alphaAnim))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Esperando que inicies entrenamiento en el móvil...",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                TvRemoteActionButton(
                    icon = Icons.Default.Refresh,
                    label = "Generar nuevo PIN",
                    onClick = onRefreshCode
                )
            }
        }
    } else {
        // DISEÑO HORIZONTAL ESTÁNDAR (Header a todo lo ancho + 2 columnas equilibradas sin desbordamientos)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(horizontal = 28.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Barra Superior a todo lo ancho: Logo + Acciones limpias
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvBrandLogo(
                    size = 46.dp,
                    showText = true,
                    subtitle = "INICIAR SESIÓN • ANDROID TV"
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.FitnessCenter,
                        label = "Modo Local",
                        isPrimary = true,
                        onClick = onOpenCatalog
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Refresh,
                        label = "Nuevo PIN",
                        onClick = onRefreshCode
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.ScreenRotation,
                        label = "Girar",
                        onClick = handleRotateClick,
                        modifier = Modifier.focusRequester(rotateFocusRequester)
                    )
                    TvRemoteActionButton(
                        icon = if (TvThemeManager.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        label = if (TvThemeManager.isDarkTheme) "Claro" else "Oscuro",
                        onClick = onToggleTheme
                    )
                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Mute",
                        onClick = onToggleSound
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Contenido Principal en 2 Columnas Simétricas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Columna Izquierda: Instrucciones claras
                Card(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(26.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Vincula tu cuenta móvil",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            val steps = listOf(
                                "Abre la app Kynectia en tu teléfono móvil.",
                                "Pulsa el ícono de TV ('Iniciar Sesión en TV').",
                                "Escanea el código QR o escribe el PIN de 6 dígitos.",
                                "Tus rutinas y entrenamientos se sincronizarán al instante."
                            )
                            steps.forEachIndexed { idx, stepText ->
                                Row(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(IconBadgeBg)
                                            .border(1.dp, CianTech.copy(alpha = 0.6f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            color = CianTech,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = stepText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DarkSurfaceVariant,
                            border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(CianTech.copy(alpha = alphaAnim))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Esperando vinculación desde tu teléfono...",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }

                // Columna Derecha: Tarjeta de PIN y QR
                Card(
                    modifier = Modifier
                        .weight(1.0f)
                        .fillMaxHeight(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, CianTech.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "CÓDIGO PIN DE VINCULACIÓN",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 1.8.sp
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val digits = if (pinCode.isNotBlank()) pinCode.toCharArray() else "------".toCharArray()
                            digits.forEach { char ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DarkSurfaceVariant)
                                        .border(1.5.dp, CianTech, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = char.toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Black,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .size(176.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Código QR de Vinculación",
                                    modifier = Modifier.fillMaxSize(),
                                    filterQuality = FilterQuality.None
                                )
                            } else {
                                CircularProgressIndicator(
                                    color = Color(0xFF090D12),
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Apunta la cámara de tu móvil para escanear",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

private fun generateRealQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
    if (content.isBlank()) return null
    return try {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        bitmap
    } catch (_: Exception) {
        null
    }
}
