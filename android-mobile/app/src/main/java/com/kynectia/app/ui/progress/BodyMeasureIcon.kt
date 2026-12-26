package com.kynectia.app.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Iconos anatómicos minimalistas que representan exactamente cada medida corporal o muscular.
 */
enum class BodyMeasureKind {
    BODY_FAT,
    MUSCLE,
    NECK,
    SHOULDERS,
    CHEST,
    WAIST,
    ABDOMEN,
    HIPS,
    LEFT_ARM,
    RIGHT_ARM,
    LEFT_THIGH,
    RIGHT_THIGH,
    LEFT_CALF,
    RIGHT_CALF
}

@Composable
fun BodyMeasureIcon(
    kind: BodyMeasureKind,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    bodyColor: Color = Color(0xFF94A3B8),
    accentColor: Color = Color(0xFFA3E635)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val a = Stroke(width = w * 0.115f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            BodyMeasureKind.BODY_FAT -> {
                val drop = Path().apply {
                    moveTo(w * 0.50f, h * 0.10f)
                    cubicTo(w * 0.80f, h * 0.44f, w * 0.84f, h * 0.88f, w * 0.50f, h * 0.90f)
                    cubicTo(w * 0.16f, h * 0.88f, w * 0.20f, h * 0.44f, w * 0.50f, h * 0.10f)
                    close()
                }
                drawPath(drop, accentColor.copy(alpha = 0.22f))
                drawPath(drop, accentColor, style = s)
                drawLine(Color.White, Offset(w * 0.37f, h * 0.72f), Offset(w * 0.63f, h * 0.48f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
                drawCircle(Color.White, radius = w * 0.06f, center = Offset(w * 0.39f, h * 0.51f))
                drawCircle(Color.White, radius = w * 0.06f, center = Offset(w * 0.61f, h * 0.70f))
            }

            BodyMeasureKind.MUSCLE -> {
                // Silueta de brazo / bíceps flexionado
                val arm = Path().apply {
                    moveTo(w * 0.20f, h * 0.78f)
                    lineTo(w * 0.74f, h * 0.78f)
                    cubicTo(w * 0.86f, h * 0.76f, w * 0.88f, h * 0.50f, w * 0.68f, h * 0.48f)
                    cubicTo(w * 0.60f, h * 0.36f, w * 0.42f, h * 0.38f, w * 0.38f, h * 0.54f)
                    lineTo(w * 0.30f, h * 0.30f)
                    lineTo(w * 0.20f, h * 0.36f)
                    lineTo(w * 0.20f, h * 0.78f)
                    close()
                }
                drawPath(arm, accentColor.copy(alpha = 0.20f))
                drawPath(arm, accentColor, style = s)
                drawLine(Color.White, Offset(w * 0.44f, h * 0.42f), Offset(w * 0.60f, h * 0.42f), strokeWidth = w * 0.07f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.NECK -> {
                drawCircle(bodyColor, radius = w * 0.16f, center = Offset(w * 0.50f, h * 0.26f), style = s)
                drawLine(bodyColor, Offset(w * 0.40f, h * 0.41f), Offset(w * 0.36f, h * 0.64f), strokeWidth = w * 0.085f, cap = StrokeCap.Round)
                drawLine(bodyColor, Offset(w * 0.60f, h * 0.41f), Offset(w * 0.64f, h * 0.64f), strokeWidth = w * 0.085f, cap = StrokeCap.Round)
                val shoulders = Path().apply {
                    moveTo(w * 0.14f, h * 0.86f)
                    quadraticTo(w * 0.22f, h * 0.64f, w * 0.36f, h * 0.64f)
                    lineTo(w * 0.64f, h * 0.64f)
                    quadraticTo(w * 0.78f, h * 0.64f, w * 0.86f, h * 0.86f)
                }
                drawPath(shoulders, bodyColor, style = s)
                // Cinta de medición en el cuello
                drawLine(accentColor, Offset(w * 0.28f, h * 0.52f), Offset(w * 0.72f, h * 0.52f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.SHOULDERS -> {
                drawCircle(bodyColor, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.20f), style = s)
                val torso = Path().apply {
                    moveTo(w * 0.18f, h * 0.84f)
                    lineTo(w * 0.18f, h * 0.48f)
                    quadraticTo(w * 0.20f, h * 0.38f, w * 0.38f, h * 0.38f)
                    lineTo(w * 0.62f, h * 0.38f)
                    quadraticTo(w * 0.80f, h * 0.38f, w * 0.82f, h * 0.48f)
                    lineTo(w * 0.82f, h * 0.84f)
                }
                drawPath(torso, bodyColor, style = s)
                drawLine(accentColor, Offset(w * 0.10f, h * 0.50f), Offset(w * 0.90f, h * 0.50f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
                drawCircle(accentColor, radius = w * 0.065f, center = Offset(w * 0.10f, h * 0.50f))
                drawCircle(accentColor, radius = w * 0.065f, center = Offset(w * 0.90f, h * 0.50f))
            }

            BodyMeasureKind.CHEST -> {
                val chest = Path().apply {
                    moveTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.78f, h * 0.18f)
                    lineTo(w * 0.74f, h * 0.86f)
                    lineTo(w * 0.26f, h * 0.86f)
                    close()
                }
                drawPath(chest, bodyColor, style = s)
                // Curvas pectorales
                drawArc(bodyColor, 0f, 180f, false, Offset(w * 0.25f, h * 0.28f), Size(w * 0.24f, h * 0.18f), style = Stroke(width = w * 0.06f))
                drawArc(bodyColor, 0f, 180f, false, Offset(w * 0.51f, h * 0.28f), Size(w * 0.24f, h * 0.18f), style = Stroke(width = w * 0.06f))
                // Cinta horizontal en pecho
                drawLine(accentColor, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.WAIST -> {
                // Silueta de reloj de arena (cintura)
                val waist = Path().apply {
                    moveTo(w * 0.22f, h * 0.14f)
                    cubicTo(w * 0.24f, h * 0.36f, w * 0.34f, h * 0.44f, w * 0.34f, h * 0.52f)
                    cubicTo(w * 0.34f, h * 0.60f, w * 0.22f, h * 0.70f, w * 0.20f, h * 0.88f)
                    moveTo(w * 0.78f, h * 0.14f)
                    cubicTo(w * 0.76f, h * 0.36f, w * 0.66f, h * 0.44f, w * 0.66f, h * 0.52f)
                    cubicTo(w * 0.66f, h * 0.60f, w * 0.78f, h * 0.70f, w * 0.80f, h * 0.88f)
                }
                drawPath(waist, bodyColor, style = s)
                drawLine(accentColor, Offset(w * 0.20f, h * 0.52f), Offset(w * 0.80f, h * 0.52f), strokeWidth = w * 0.115f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.ABDOMEN -> {
                val torso = Path().apply {
                    moveTo(w * 0.24f, h * 0.16f)
                    lineTo(w * 0.24f, h * 0.84f)
                    moveTo(w * 0.76f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.84f)
                }
                drawPath(torso, bodyColor, style = s)
                // Recto abdominal / zona media
                drawLine(accentColor, Offset(w * 0.16f, h * 0.60f), Offset(w * 0.84f, h * 0.60f), strokeWidth = w * 0.115f, cap = StrokeCap.Round)
                drawCircle(bodyColor, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.60f))
                drawLine(bodyColor.copy(alpha = 0.7f), Offset(w * 0.50f, h * 0.28f), Offset(w * 0.50f, h * 0.50f), strokeWidth = w * 0.055f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.HIPS -> {
                val hips = Path().apply {
                    moveTo(w * 0.32f, h * 0.16f)
                    cubicTo(w * 0.30f, h * 0.36f, w * 0.18f, h * 0.44f, w * 0.18f, h * 0.62f)
                    lineTo(w * 0.24f, h * 0.88f)
                    moveTo(w * 0.68f, h * 0.16f)
                    cubicTo(w * 0.70f, h * 0.36f, w * 0.82f, h * 0.44f, w * 0.82f, h * 0.62f)
                    lineTo(w * 0.76f, h * 0.88f)
                }
                drawPath(hips, bodyColor, style = s)
                drawLine(accentColor, Offset(w * 0.10f, h * 0.60f), Offset(w * 0.90f, h * 0.60f), strokeWidth = w * 0.115f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.LEFT_ARM, BodyMeasureKind.RIGHT_ARM -> {
                val isLeft = kind == BodyMeasureKind.LEFT_ARM
                val x1 = if (isLeft) w * 0.36f else w * 0.64f
                val x2 = if (isLeft) w * 0.62f else w * 0.38f
                val arm = Path().apply {
                    moveTo(x1, h * 0.14f)
                    lineTo(x1, h * 0.56f)
                    lineTo(x2, h * 0.86f)
                }
                drawPath(arm, bodyColor, style = Stroke(width = w * 0.16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // Línea de medición en bíceps
                val bx = if (isLeft) w * 0.36f else w * 0.64f
                drawLine(accentColor, Offset(bx - w * 0.18f, h * 0.36f), Offset(bx + w * 0.18f, h * 0.36f), strokeWidth = a.width, cap = StrokeCap.Round)
            }

            BodyMeasureKind.LEFT_THIGH, BodyMeasureKind.RIGHT_THIGH -> {
                val isLeft = kind == BodyMeasureKind.LEFT_THIGH
                // Dos piernas finas, zona resaltada en muslo correspondiente
                drawLine(if (isLeft) accentColor else bodyColor, Offset(w * 0.34f, h * 0.18f), Offset(w * 0.30f, h * 0.56f), strokeWidth = w * 0.16f, cap = StrokeCap.Round)
                drawLine(bodyColor, Offset(w * 0.30f, h * 0.56f), Offset(w * 0.30f, h * 0.88f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                drawLine(if (!isLeft) accentColor else bodyColor, Offset(w * 0.66f, h * 0.18f), Offset(w * 0.70f, h * 0.56f), strokeWidth = w * 0.16f, cap = StrokeCap.Round)
                drawLine(bodyColor, Offset(w * 0.70f, h * 0.56f), Offset(w * 0.70f, h * 0.88f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                val lx = if (isLeft) w * 0.32f else w * 0.68f
                drawLine(Color.White, Offset(lx - w * 0.14f, h * 0.36f), Offset(lx + w * 0.14f, h * 0.36f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }

            BodyMeasureKind.LEFT_CALF, BodyMeasureKind.RIGHT_CALF -> {
                val isLeft = kind == BodyMeasureKind.LEFT_CALF
                drawLine(bodyColor, Offset(w * 0.34f, h * 0.14f), Offset(w * 0.32f, h * 0.48f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
                drawLine(if (isLeft) accentColor else bodyColor, Offset(w * 0.32f, h * 0.48f), Offset(w * 0.32f, h * 0.86f), strokeWidth = w * 0.15f, cap = StrokeCap.Round)
                drawLine(bodyColor, Offset(w * 0.66f, h * 0.14f), Offset(w * 0.68f, h * 0.48f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
                drawLine(if (!isLeft) accentColor else bodyColor, Offset(w * 0.68f, h * 0.48f), Offset(w * 0.68f, h * 0.86f), strokeWidth = w * 0.15f, cap = StrokeCap.Round)
                val cx = if (isLeft) w * 0.32f else w * 0.68f
                drawLine(Color.White, Offset(cx - w * 0.14f, h * 0.66f), Offset(cx + w * 0.14f, h * 0.66f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }
        }
    }
}
