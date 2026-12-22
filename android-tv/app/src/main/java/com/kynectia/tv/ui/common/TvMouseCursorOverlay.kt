package com.kynectia.tv.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.system.TvMouseModeManager
import com.kynectia.tv.system.TvOverlayToastKind
import com.kynectia.tv.theme.CianTech
import com.kynectia.tv.theme.DarkBorder
import com.kynectia.tv.theme.DarkSurface
import com.kynectia.tv.theme.TextPrimary
import com.kynectia.tv.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Capa superpuesta que dibuja el puntero del Modo Mouse y avisos breves (activado / desactivado /
 * tecla asignada) dentro del contenedor rotado de MainActivity, garantizando que la punta de la
 * flecha coincida exactamente con la coordenada de toque en cualquier orientación de la TV.
 */
@Composable
fun TvMouseCursorOverlay(
    modifier: Modifier = Modifier
) {
    val isEnabled by TvMouseModeManager.isEnabled.collectAsState()
    val toast by TvMouseModeManager.toastMessage.collectAsState()
    val cursor by TvMouseModeManager.cursorState.collectAsState()
    val density = LocalDensity.current

    // Onda expansiva breve al hacer clic
    val pulseProgress = remember { Animatable(1f) }
    LaunchedEffect(cursor.clickPulseId) {
        if (cursor.clickPulseId > 0L) {
            pulseProgress.snapTo(0f)
            pulseProgress.animateTo(1f, animationSpec = tween(durationMillis = 280))
        }
    }

    // Aviso breve (se muestra tanto al activar como al desactivar o asignar tecla)
    var showToast by remember { mutableStateOf(false) }
    LaunchedEffect(toast?.id) {
        if (toast != null) {
            showToast = true
            delay(3200L)
            showToast = false
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (cursor.isPressed) 0.88f else 1f,
        animationSpec = tween(durationMillis = 80),
        label = "tv_mouse_scale"
    )

    val holdTransition = rememberInfiniteTransition(label = "tv_mouse_hold")
    val holdRingAlpha by holdTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tv_mouse_hold_alpha"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Indicador flotante breve (visible incluso al desactivar el modo mouse con tecla rápida)
        AnimatedVisibility(
            visible = showToast && toast != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(360)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        ) {
            val activeToast = toast
            val isAccent = activeToast?.isAccent == true
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkSurface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, if (isAccent) CianTech.copy(alpha = 0.85f) else DarkBorder),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (activeToast?.kind == TvOverlayToastKind.PANELS) Icons.Default.VisibilityOff else Icons.Default.Mouse,
                        contentDescription = null,
                        tint = if (isAccent) CianTech else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = activeToast?.message.orEmpty(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        if (isEnabled && cursor.isInitialized) {
            // Anillo de clic y halo de pulsación larga centrados en la punta (hotspot exacto)
            val ringSizePx = with(density) { 46.dp.toPx() }
            Canvas(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (cursor.x - ringSizePx / 2f).roundToInt(),
                            (cursor.y - ringSizePx / 2f).roundToInt()
                        )
                    }
                    .size(46.dp)
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                if (pulseProgress.value < 1f) {
                    val t = pulseProgress.value
                    drawCircle(
                        color = CianTech.copy(alpha = (1f - t) * 0.85f),
                        radius = (5.dp.toPx() + t * 16.dp.toPx()),
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
                if (cursor.isHolding) {
                    drawCircle(
                        color = CianTech.copy(alpha = holdRingAlpha * 0.25f),
                        radius = 15.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = CianTech.copy(alpha = holdRingAlpha),
                        radius = 15.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.2.dp.toPx())
                    )
                } else if (cursor.isPressed) {
                    drawCircle(
                        color = CianTech.copy(alpha = 0.7f),
                        radius = 7.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Flecha del cursor (la punta exacta está en (0, 0) del Canvas = (cursor.x, cursor.y))
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            cursor.x.roundToInt(),
                            cursor.y.roundToInt()
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            ) {
                Canvas(modifier = Modifier.size(30.dp)) {
                    val s = size.width / 24f
                    val pointerPath = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(0f, 20.5f * s)
                        lineTo(5.2f * s, 15.6f * s)
                        lineTo(8.8f * s, 22.8f * s)
                        lineTo(12.2f * s, 21.1f * s)
                        lineTo(8.7f * s, 14.0f * s)
                        lineTo(15.5f * s, 14.0f * s)
                        close()
                    }

                    // Sombra sutil para visibilidad sobre cualquier fondo o video
                    translate(left = 1.6f * s, top = 2.0f * s) {
                        drawPath(
                            path = pointerPath,
                            color = Color.Black.copy(alpha = 0.45f)
                        )
                    }

                    // Relleno principal
                    drawPath(
                        path = pointerPath,
                        color = if (cursor.isHolding) CianTech else Color.White
                    )

                    // Contorno nítido oscuro
                    drawPath(
                        path = pointerPath,
                        color = Color(0xFF0A0F1D),
                        style = Stroke(
                            width = 1.6f * s,
                            join = StrokeJoin.Round,
                            cap = StrokeCap.Round
                        )
                    )
                }

                // Etiqueta compacta cuando se mantiene pulsado
                if (cursor.isHolding) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CianTech,
                        shadowElevation = 4.dp,
                        modifier = Modifier.offset(x = 18.dp, y = 18.dp)
                    ) {
                        Text(
                            text = "PULSADO",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF06101C),
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
