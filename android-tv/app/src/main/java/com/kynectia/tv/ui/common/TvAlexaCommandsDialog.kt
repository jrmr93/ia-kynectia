package com.kynectia.tv.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import kotlinx.coroutines.delay

val AlexaAccentCyan = Color(0xFF00CAFF)

private data class TvAlexaCommandCategory(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val commands: List<Pair<String, String>>
)

private val TV_ALEXA_CATEGORIES = listOf(
    TvAlexaCommandCategory(
        title = "Iniciar y Finalizar Rutina",
        icon = Icons.Default.PlayArrow,
        accent = Color(0xFF10B981),
        commands = listOf(
            "\"empieza rutina [nombre]\"" to "Inicia una rutina por su nombre (ej. pecho y tríceps)",
            "\"inicia entrenamiento [nombre]\"" to "Comienza automáticamente esa rutina",
            "\"termina el entrenamiento\"" to "Finaliza y guarda la sesión actual",
            "\"finaliza la rutina\"" to "Cierra el entrenamiento en curso"
        )
    ),
    TvAlexaCommandCategory(
        title = "Series y Descansos",
        icon = Icons.Default.Timer,
        accent = Color(0xFF00CAFF),
        commands = listOf(
            "\"siguiente serie\" / \"listo\"" to "Registra la serie actual e inicia el descanso",
            "\"registra la serie\" / \"terminé la serie\"" to "Marca la serie como completada",
            "\"salta el descanso\" / \"ya descansé\"" to "Omite la cuenta regresiva del descanso",
            "\"agrega una serie\" / \"una serie más\"" to "Añade una serie extra al ejercicio actual",
            "\"repite la serie [número]\"" to "Vuelve a seleccionar la serie indicada (ej. serie 2)",
            "\"sube / baja [N] segundos de descanso\"" to "Ajusta el tiempo de descanso",
            "\"pon descanso de [N] segundos\"" to "Fija el descanso exacto en segundos"
        )
    ),
    TvAlexaCommandCategory(
        title = "Peso y Repeticiones",
        icon = Icons.Default.FitnessCenter,
        accent = Color(0xFFF59E0B),
        commands = listOf(
            "\"pon [N] kilos\" / \"carga [N] kilos\"" to "Establece el peso exacto de la serie",
            "\"sube / baja [N] kilos\"" to "Suma o resta kilos a la carga actual",
            "\"sube el peso\" / \"baja el peso\"" to "Ajusta el peso en el incremento estándar",
            "\"pon [N] repeticiones\" / \"[N] reps\"" to "Cambia el número de repeticiones"
        )
    ),
    TvAlexaCommandCategory(
        title = "Navegación y Estado",
        icon = Icons.Default.SwapHoriz,
        accent = Color(0xFF38BDF8),
        commands = listOf(
            "\"siguiente ejercicio\" / \"cambia de ejercicio\"" to "Avanza al próximo ejercicio de la rutina",
            "\"ejercicio anterior\"" to "Regresa al ejercicio previo",
            "\"pausa el entrenamiento\" / \"pausa\"" to "Pausa el cronómetro y el descanso",
            "\"reanuda el entrenamiento\" / \"continúa\"" to "Continúa el entrenamiento pausado",
            "\"cómo voy\" / \"en qué serie voy\"" to "Informa ejercicio, serie actual y progreso",
            "\"qué ejercicio toca\" / \"cuánto descanso queda\"" to "Consulta ejercicio activo o descanso restante"
        )
    ),
    TvAlexaCommandCategory(
        title = "Pantalla TV y Música",
        icon = Icons.Default.MusicNote,
        accent = Color(0xFF1DB954),
        commands = listOf(
            "\"gira la pantalla\" / \"rota la tv\"" to "Cambia la orientación de Android TV",
            "\"pausa la música\" / \"pon la música\"" to "Pausa o reanuda la reproducción musical",
            "\"siguiente canción\" / \"anterior canción\"" to "Cambia de pista musical",
            "\"sube el volumen\" / \"baja el volumen\"" to "Ajusta el volumen de la música"
        )
    )
)

@Composable
fun TvAlexaCommandsDialog(
    onDismiss: () -> Unit
) {
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val closeFocus = remember { FocusRequester() }
    val firstCategoryFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(110)
        try { closeFocus.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.8.dp, AlexaAccentCyan.copy(alpha = 0.8f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.72f)
                .fillMaxHeight(if (isVertical) 0.86f else 0.88f)
                .widthIn(max = 760.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isVertical) 16.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(AlexaAccentCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = AlexaAccentCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "COMANDOS COMPATIBLES CON ALEXA",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                            Text(
                                text = "Skill Kynectia • \"Alexa, dile a mi entrenador [comando]\"",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AlexaAccentCyan
                            )
                        }
                    }

                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cerrar",
                        isPrimary = true,
                        compact = true,
                        onClick = onDismiss,
                        modifier = Modifier
                            .focusRequester(closeFocus)
                            .tvDirFocus(down = firstCategoryFocus)
                    )
                }

                // Aviso de invocación rápida
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AlexaAccentCyan.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AlexaAccentCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = AlexaAccentCyan, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Di \"Alexa, dile a mi entrenador...\" o abre sesión continua con \"Alexa, abre mi entrenador\". Usa ↑/↓ para recorrer todos los comandos.",
                            fontSize = 11.sp,
                            color = TextPrimary,
                            lineHeight = 15.sp
                        )
                    }
                }

                // Categorías desplazables con D-Pad
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(TV_ALEXA_CATEGORIES) { idx, cat ->
                        var isFocused by remember { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isFocused) Color(0xFF13263A) else DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) Color.White else cat.accent.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (idx == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier)
                                .then(if (idx == 0) Modifier.tvDirFocus(up = closeFocus) else Modifier)
                                .onFocusChanged { isFocused = it.isFocused }
                                .clickable { /* desplazable con D-Pad */ }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = null,
                                        tint = cat.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = cat.title.uppercase(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = cat.accent,
                                        letterSpacing = 0.7.sp
                                    )
                                }

                                cat.commands.forEach { (phrase, desc) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Black,
                                            color = cat.accent
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = phrase,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = desc,
                                                fontSize = 10.5.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
