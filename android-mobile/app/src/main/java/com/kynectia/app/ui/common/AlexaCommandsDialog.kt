package com.kynectia.app.ui.common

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kynectia.app.theme.*

private val AlexaCyan = Color(0xFF00CAFF)

private data class AlexaCommandCategory(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val commands: List<Pair<String, String>>
)

private val ALEXA_COMMAND_CATEGORIES = listOf(
    AlexaCommandCategory(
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
    AlexaCommandCategory(
        title = "Series y Descansos",
        icon = Icons.Default.Timer,
        accent = Color(0xFF00CAFF),
        commands = listOf(
            "\"siguiente serie\" / \"listo\"" to "Registra la serie actual e inicia el descanso",
            "\"registra la serie\" / \"terminé la serie\"" to "Marca la serie como completada",
            "\"salta el descanso\" / \"ya descansé\"" to "Omite la cuenta regresiva del descanso",
            "\"agrega una serie\" / \"una serie más\"" to "Añade una serie extra al ejercicio actual",
            "\"repite la serie [número]\"" to "Vuelve a seleccionar la serie indicada (ej. serie 2)",
            "\"sube / baja [N] segundos de descanso\"" to "Ajusta el tiempo de descanso activo o planificado",
            "\"pon descanso de [N] segundos\"" to "Fija el descanso exacto en segundos"
        )
    ),
    AlexaCommandCategory(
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
    AlexaCommandCategory(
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
    AlexaCommandCategory(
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
fun AlexaCommandsDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, AlexaCyan.copy(alpha = 0.7f))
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
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(AlexaCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = AlexaCyan,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Comandos de Voz Alexa",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "Skill Kynectia • \"Mi Entrenador\"",
                                fontSize = 11.sp,
                                color = AlexaCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }

                // Banner de cómo invocar
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AlexaCyan.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AlexaCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "CÓMO USARLO",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = AlexaCyan,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "Di: \"Alexa, dile a mi entrenador [comando]\"",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "O abre la sesión continua con: \"Alexa, abre mi entrenador\" y luego di cualquier comando directo.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                // Lista desplazable de categorías
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ALEXA_COMMAND_CATEGORIES.forEach { cat ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DarkSurfaceVariant,
                            border = BorderStroke(1.dp, DarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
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
                                        letterSpacing = 0.6.sp
                                    )
                                }

                                cat.commands.forEach { (phrase, desc) ->
                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            text = phrase,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = desc,
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AlexaCyan, contentColor = Color(0xFF04141F))
                ) {
                    Text("Entendido", fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
        }
    }
}
