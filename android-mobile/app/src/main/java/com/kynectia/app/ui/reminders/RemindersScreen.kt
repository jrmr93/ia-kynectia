package com.kynectia.app.ui.reminders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo

/**
 * Pantalla reservada para el módulo futuro de Recordatorios y Alertas.
 */
@Composable
fun RemindersScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Encabezado con logo Kynectia
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KynectiaBrandLogo(size = 36.dp)
            Text(
                text = "RECORDATORIOS",
                color = TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Alertas de entrenamiento, hidratación, pesaje y comidas",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color(0x4400E5FF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = KynectiaLime.copy(alpha = 0.14f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.45f)),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = KynectiaLime,
                                modifier = Modifier.size(30.dp)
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
                        text = "Módulo de Recordatorios en preparación",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Próximamente podrás programar avisos de entrenamientos, toma de peso, hidratación, suplementos y comidas sincronizados entre tu móvil y tu TV.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
