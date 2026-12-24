package com.kynectia.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.data.model.UserSubscriptionEntitlements
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*

/**
 * Distintivo superior que identifica en tiempo real el tipo de suscripción del usuario
 * (VIP / Pro / Starter) y permite tocarlo para consultar las características y límites activos.
 */
@Composable
fun SubscriptionPlanBadge(
    modifier: Modifier = Modifier,
    subscription: UserSubscriptionEntitlements = TrainingRepository.userSubscription.collectAsState().value
) {
    var showDetailsDialog by remember { mutableStateOf(false) }

    val tier = subscription.badgeTier.lowercase()
    val (shortLabel, badgeBg, badgeBorder, badgeText, badgeIcon) = when (tier) {
        "vip" -> Quintuple(
            "VIP",
            Color(0x2EF59E0B),
            Color(0x99F59E0B),
            Color(0xFFF59E0B),
            Icons.Default.WorkspacePremium
        )
        "pro" -> Quintuple(
            "PRO",
            Color(0x2E2563EB),
            Color(0x9960A5FA),
            CianTech,
            Icons.Default.Verified
        )
        else -> Quintuple(
            "FREE",
            DarkSurfaceVariant,
            DarkBorder,
            TextSecondary,
            Icons.Default.Shield
        )
    }

    Surface(
        modifier = modifier.clickable { showDetailsDialog = true },
        shape = RoundedCornerShape(999.dp),
        color = badgeBg,
        border = BorderStroke(1.dp, badgeBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = subscription.planName,
                tint = badgeText,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = shortLabel,
                color = badgeText,
                fontFamily = Exo2,
                fontWeight = FontWeight.Black,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showDetailsDialog) {
        val f = subscription.features
        val weeklyText = if (f.maxWeeklyWorkouts != null) {
            "${subscription.usage.weeklyWorkoutsUsed} / ${f.maxWeeklyWorkouts} esta semana"
        } else {
            "Ilimitados (${subscription.usage.weeklyWorkoutsUsed} esta semana)"
        }
        val routinesText = when {
            !f.allowCustomRoutines -> "No incluido"
            f.maxCustomRoutines != null -> "Máximo ${f.maxCustomRoutines} rutinas propias"
            else -> "Ilimitadas"
        }

        AlertDialog(
            onDismissRequest = { showDetailsDialog = false },
            containerColor = DarkSurface,
            icon = {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = badgeText,
                    modifier = Modifier.size(30.dp)
                )
            },
            title = {
                Text(
                    text = subscription.planName,
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Beneficios y límites activos en tu cuenta:",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    PlanFeatureRow("Videos demostrativos", f.allowVideoPlayback)
                    PlanFeatureRow("Instrucciones paso a paso", f.allowInstructions)
                    PlanFeatureRow("Recomendaciones de seguridad", f.allowSafetyRecommendations)
                    PlanFeatureRow("Historial y calendario", f.allowWorkoutHistory)
                    PlanFeatureRow("Peso y medidas corporales", f.allowBodyMeasurements)
                    PlanFeatureRow("Báscula Bluetooth (OKOK)", f.allowBleScale)
                    PlanFeatureRow("Fotografías de progreso", f.allowProgressPhotos)
                    PlanFeatureRow("Módulo de alimentación", f.allowNutritionModule)
                    PlanFeatureRow(
                        if (f.maxReminders != null) "Recordatorios y alarmas (máx. ${f.maxReminders})" else "Recordatorios y alarmas (ilimitados)",
                        f.allowReminders
                    )
                    PlanFeatureRow("Rutinas cíclicas automáticas", f.allowCyclicRoutines)
                    PlanFeatureRow("Reproductor de música", f.allowMusicPlayer)
                    PlanFeatureRow("Temas visuales personalizados", f.allowCustomThemes)
                    PlanFeatureRow("Sin publicidad", f.allowAdFreeExperience)
                    PlanFeatureRow("Modo Monitor Android TV", f.allowTvMonitor)
                    PlanFeatureRow("Mapeo de control remoto TV", f.allowTvRemoteMapping)
                    HorizontalDivider(color = DarkBorder, modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Entrenamientos semanales: $weeklyText",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Rutinas personalizadas: $routinesText",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showDetailsDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun PlanFeatureRow(label: String, enabled: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (enabled) Icons.Default.CheckCircle else Icons.Default.Lock,
            contentDescription = null,
            tint = if (enabled) SuccessGreen else CalorieOrange,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) TextPrimary else TextMuted
        )
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
