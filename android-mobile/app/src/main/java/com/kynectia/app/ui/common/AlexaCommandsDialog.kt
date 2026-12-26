package com.kynectia.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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

private sealed interface MobileAlexaListItem {
    data class Header(val title: String, val icon: ImageVector, val accent: Color) : MobileAlexaListItem
    data class Command(val phrase: String, val description: String, val accent: Color) : MobileAlexaListItem
}

private val MOBILE_ALEXA_ITEMS: List<MobileAlexaListItem> = buildList {
    fun addCategory(title: String, icon: ImageVector, accent: Color, commands: List<Pair<String, String>>) {
        add(MobileAlexaListItem.Header(title, icon, accent))
        commands.forEach { (p, d) -> add(MobileAlexaListItem.Command(p, d, accent)) }
    }
    addCategory(
        title = "Iniciar y Finalizar Rutina",
        icon = Icons.Default.PlayArrow,
        accent = Color(0xFF10B981),
        commands = listOf(
            "\"empieza rutina [nombre]\"" to "Inicia una rutina por su nombre (ej. pecho y tríceps)",
            "\"inicia entrenamiento [nombre]\"" to "Comienza automáticamente esa rutina",
            "\"qué rutina toca hoy\"" to "Consulta tu rutina cíclica del día y ofrece iniciarla",
            "\"termina el entrenamiento\"" to "Finaliza y guarda la sesión actual",
            "\"termina entrenamiento sin guardar\"" to "Termina la sesión actual sin guardarla en el historial",
            "\"finaliza la rutina\"" to "Cierra el entrenamiento en curso"
        )
    )
    addCategory(
        title = "Ejercicios y Agua",
        icon = Icons.Default.WaterDrop,
        accent = Color(0xFF38BDF8),
        commands = listOf(
            "\"muéstrame el ejercicio [nombre]\"" to "Abre la ficha y video del ejercicio en TV y móvil",
            "\"muéstrame ejercicios de [músculo]\"" to "Filtra y muestra ejercicios del grupo muscular en ambas apps",
            "\"tomé [N] ml de agua\"" to "Registra automáticamente tu consumo de agua del día",
            "\"tomé [N] mililitros de agua\"" to "También acepta litros y vasos (ej. 1 litro, 2 vasos)"
        )
    )
    addCategory(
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
    )
    addCategory(
        title = "Peso y Repeticiones",
        icon = Icons.Default.FitnessCenter,
        accent = Color(0xFFF59E0B),
        commands = listOf(
            "\"pon [N] kilos\" / \"carga [N] kilos\"" to "Establece el peso exacto de la serie",
            "\"sube / baja [N] kilos\"" to "Suma o resta kilos a la carga actual",
            "\"sube el peso\" / \"baja el peso\"" to "Ajusta el peso en el incremento estándar",
            "\"pon [N] repeticiones\" / \"[N] reps\"" to "Cambia el número de repeticiones"
        )
    )
    addCategory(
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
    )
    addCategory(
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
}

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
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, AlexaCyan.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(AlexaCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = AlexaCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Comandos de Voz Alexa",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "Di: \"Alexa, dile a mi entrenador [comando]\"",
                                fontSize = 11.sp,
                                color = AlexaCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    contentPadding = PaddingValues(bottom = 6.dp)
                ) {
                    items(MOBILE_ALEXA_ITEMS) { item ->
                        when (item) {
                            is MobileAlexaListItem.Header -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp, start = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = item.accent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = item.title.uppercase(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = item.accent,
                                        letterSpacing = 0.7.sp
                                    )
                                }
                            }
                            is MobileAlexaListItem.Command -> {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = DarkSurfaceVariant,
                                    border = BorderStroke(0.8.dp, item.accent.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = item.phrase,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = item.description,
                                            fontSize = 10.5.sp,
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
