package com.kynectia.tv.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import kotlinx.coroutines.delay

val AlexaAccentCyan = Color(0xFF00CAFF)

private sealed interface TvAlexaListItem {
    data class Header(
        val title: String,
        val icon: ImageVector,
        val accent: Color
    ) : TvAlexaListItem

    data class CommandRow(
        val phrase: String,
        val description: String,
        val accent: Color
    ) : TvAlexaListItem
}

private val TV_ALEXA_FLAT_ITEMS: List<TvAlexaListItem> = buildList {
    fun addCategory(title: String, icon: ImageVector, accent: Color, commands: List<Pair<String, String>>) {
        add(TvAlexaListItem.Header(title, icon, accent))
        commands.forEach { (p, d) -> add(TvAlexaListItem.CommandRow(p, d, accent)) }
    }

    addCategory(
        title = "Iniciar y Finalizar Rutina",
        icon = Icons.Default.PlayArrow,
        accent = Color(0xFF10B981),
        commands = listOf(
            "\"empieza rutina [nombre]\"" to "Inicia una rutina por nombre (ej. pecho y tríceps)",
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
            "\"sube / baja [N] segundos de descanso\"" to "Ajusta el tiempo de descanso",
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
fun TvAlexaCommandsDialog(
    onDismiss: () -> Unit
) {
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val closeFocus = remember { FocusRequester() }
    val firstCommandFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val firstCommandIndex = remember {
        TV_ALEXA_FLAT_ITEMS.indexOfFirst { it is TvAlexaListItem.CommandRow }.coerceAtLeast(0)
    }

    LaunchedEffect(Unit) {
        delay(110)
        try { firstCommandFocus.requestFocus() } catch (_: Exception) {
            try { closeFocus.requestFocus() } catch (_: Exception) {}
        }
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.8.dp, AlexaAccentCyan.copy(alpha = 0.8f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.78f)
                .fillMaxHeight(if (isVertical) 0.88f else 0.90f)
                .widthIn(max = 820.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isVertical) 14.dp else 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header compacto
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
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(AlexaAccentCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = AlexaAccentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "COMANDOS COMPATIBLES CON ALEXA",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "Di: \"Alexa, dile a mi entrenador [comando]\" • ↑/↓ desplaza suavemente comando por comando",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AlexaAccentCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                            .tvDirFocus(down = firstCommandFocus)
                    )
                }

                // Lista plana comando por comando: paso suave y pequeño por cada pulsación de ↑ / ↓
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(TV_ALEXA_FLAT_ITEMS) { idx, item ->
                        when (item) {
                            is TvAlexaListItem.Header -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (idx == 0) 2.dp else 8.dp, bottom = 2.dp, start = 4.dp),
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
                                        letterSpacing = 0.8.sp
                                    )
                                }
                            }
                            is TvAlexaListItem.CommandRow -> {
                                var isFocused by remember { mutableStateOf(false) }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isFocused) Color(0xFF153459) else DarkSurfaceVariant.copy(alpha = 0.82f),
                                    border = BorderStroke(
                                        width = if (isFocused) 2.dp else 0.8.dp,
                                        color = if (isFocused) Color.White else item.accent.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (idx == firstCommandIndex) Modifier.focusRequester(firstCommandFocus) else Modifier)
                                        .then(if (idx == firstCommandIndex) Modifier.tvDirFocus(up = closeFocus) else Modifier)
                                        .onFocusChanged { isFocused = it.isFocused }
                                        .clickable { /* fila seleccionable para scroll suave */ }
                                ) {
                                    if (isVertical) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = item.phrase,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isFocused) Blanco else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.description,
                                                fontSize = 10.sp,
                                                color = if (isFocused) AlexaAccentCyan else TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isFocused) Color.White else item.accent)
                                            )
                                            Text(
                                                text = item.phrase,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isFocused) Blanco else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(0.47f)
                                            )
                                            Text(
                                                text = item.description,
                                                fontSize = 10.5.sp,
                                                color = if (isFocused) AlexaAccentCyan else TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(0.53f)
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
