package com.kynectia.tv.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import kotlinx.coroutines.delay

/**
 * Modal informativo para la futura sección de Recordatorios en Android TV.
 * Respeta la orientación configurada (0°/90°/180°/270°) y foco D-Pad.
 */
@Composable
fun TvRemindersDialog(
    onDismiss: () -> Unit
) {
    val closeFocus = remember { FocusRequester() }
    var closeFocused by remember { mutableStateOf(false) }

    TvOrientedDialog(
        onDismissRequest = onDismiss,
        dismissOnClickOutside = false
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 1..8) {
                delay(if (attempt == 1) 80L else 100L)
                if (closeFocus.safeRequestFocus()) break
            }
        }

        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, Color(0x5500E5FF)),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = KynectiaLime.copy(alpha = 0.14f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.45f)),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = KynectiaLime,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Surface(
                    color = CianTech.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "PRÓXIMAMENTE",
                        color = CianTech,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                Text(
                    text = "Recordatorios",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Esta sección estará disponible en una futura actualización para gestionar tus alertas de entrenamiento, hidratación, pesaje y comidas.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    onClick = onDismiss,
                    color = if (closeFocused) KynectiaLime else DarkSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(if (closeFocused) 2.5.dp else 1.dp, if (closeFocused) Color.White else Color(0x44FFFFFF)),
                    modifier = Modifier
                        .focusRequester(closeFocus)
                        .onFocusChanged { closeFocused = it.isFocused }
                ) {
                    Text(
                        text = "Cerrar",
                        color = if (closeFocused) Color.White else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}
