package com.kynectia.app.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.data.model.OnboardingRequest
import com.kynectia.app.data.model.UserProfile
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import kotlinx.coroutines.launch

private data class ChoiceOption(
    val value: String,
    val label: String,
    val subtitle: String = "",
    val icon: ImageVector = Icons.Default.CheckCircle
)

private val GENDER_OPTIONS = listOf(
    ChoiceOption("male", "Masculino", icon = Icons.Default.Male),
    ChoiceOption("female", "Femenino", icon = Icons.Default.Female),
    ChoiceOption("other", "Otro", icon = Icons.Default.Transgender),
    ChoiceOption("unspecified", "Prefiero no decir", icon = Icons.Default.PersonOutline),
)

private val GOAL_OPTIONS = listOf(
    ChoiceOption("hypertrophy", "Hipertrofia Muscular", "Ganar masa muscular y volumen", Icons.Default.FitnessCenter),
    ChoiceOption("strength", "Fuerza y Potencia", "Aumentar cargas y fuerza máxima", Icons.Default.Bolt),
    ChoiceOption("fat_loss", "Pérdida de Grasa", "Definición y gasto calórico", Icons.Default.LocalFireDepartment),
    ChoiceOption("endurance", "Resistencia", "Capacidad aeróbica y aguante", Icons.AutoMirrored.Filled.DirectionsRun),
    ChoiceOption("mobility", "Movilidad y Salud", "Flexibilidad, postura y bienestar", Icons.Default.SelfImprovement),
)

private val LEVEL_OPTIONS = listOf(
    ChoiceOption("beginner", "Principiante", "Menos de 6 meses entrenando", Icons.Default.Spa),
    ChoiceOption("intermediate", "Intermedio", "6 meses a 2 años de experiencia", Icons.Default.TrendingUp),
    ChoiceOption("advanced", "Avanzado", "Más de 2 años entrenando constante", Icons.Default.EmojiEvents),
)

private val ACTIVITY_OPTIONS = listOf(
    ChoiceOption("sedentary", "Sedentario", "Trabajo sentado, poco movimiento", Icons.Default.EventSeat),
    ChoiceOption("light", "Ligero", "Caminatas ocasionales", Icons.AutoMirrored.Filled.DirectionsWalk),
    ChoiceOption("moderate", "Moderado", "Activo varios días a la semana", Icons.AutoMirrored.Filled.DirectionsRun),
    ChoiceOption("high", "Alto", "Trabajo físico o deporte frecuente", Icons.Default.FlashOn),
)

private val LOCATION_OPTIONS = listOf(
    ChoiceOption("gym", "Gimnasio", icon = Icons.Default.FitnessCenter),
    ChoiceOption("home", "Casa", icon = Icons.Default.Home),
    ChoiceOption("outdoor", "Aire libre", icon = Icons.Default.Park),
    ChoiceOption("mixed", "Mixto", icon = Icons.Default.SwapHoriz),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    repository: TrainingRepository,
    isEditing: Boolean = false,
    onCompleted: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val existing: UserProfile = remember { repository.getSessionManager().getUserProfile() }
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Paso 1: Datos básicos
    var fullName by remember { mutableStateOf(existing.fullName ?: "") }
    var phone by remember { mutableStateOf(existing.phone ?: "") }
    var birthDate by remember { mutableStateOf(existing.birthDate?.take(10) ?: "") }
    var gender by remember { mutableStateOf(existing.gender.ifBlank { "unspecified" }) }
    var heightText by remember { mutableStateOf(existing.heightCm?.let { if (it > 0) it.toString().removeSuffix(".0") else "" } ?: "") }
    var weightText by remember { mutableStateOf(existing.weightKg?.let { if (it > 0) it.toString().removeSuffix(".0") else "" } ?: "") }

    // Paso 2: Objetivo
    var fitnessGoal by remember { mutableStateOf(existing.fitnessGoal?.ifBlank { "hypertrophy" } ?: "hypertrophy") }
    var targetWeightText by remember { mutableStateOf(existing.targetWeightKg?.let { if (it > 0) it.toString().removeSuffix(".0") else "" } ?: "") }

    // Paso 3: Estado físico y rutina
    var fitnessLevel by remember { mutableStateOf(existing.fitnessLevel ?: "beginner") }
    var activityLevel by remember { mutableStateOf(existing.activityLevel ?: "moderate") }
    var daysPerWeek by remember { mutableIntStateOf(existing.trainingDaysPerWeek ?: 4) }
    var sessionMinutes by remember { mutableIntStateOf(existing.preferredSessionMinutes ?: 60) }
    var trainingLocation by remember { mutableStateOf(existing.trainingLocation ?: "gym") }

    // Paso 4: Salud y lesiones
    var injuriesNotes by remember { mutableStateOf(existing.injuriesNotes ?: "") }
    var healthNotes by remember { mutableStateOf(existing.healthNotes ?: "") }

    val stepTitles = listOf(
        "Datos Básicos",
        "Tu Objetivo",
        "Estado Físico",
        "Salud y Notas"
    )
    val stepIcons = listOf(
        Icons.Default.Person,
        Icons.Default.TrackChanges,
        Icons.Default.FitnessCenter,
        Icons.Default.HealthAndSafety
    )

    fun saveProfile() {
        val heightVal = heightText.replace(',', '.').toDoubleOrNull()
        val weightVal = weightText.replace(',', '.').toDoubleOrNull()
        val targetWeightVal = targetWeightText.replace(',', '.').toDoubleOrNull()

        if (heightVal == null || heightVal < 80.0 || heightVal > 250.0) {
            errorMsg = "Ingresa una estatura válida en centímetros (80 - 250)."
            step = 0
            return
        }
        if (weightVal == null || weightVal < 25.0 || weightVal > 300.0) {
            errorMsg = "Ingresa un peso actual válido en kg (25 - 300)."
            step = 0
            return
        }

        isSaving = true
        errorMsg = null
        scope.launch {
            val req = OnboardingRequest(
                fullName = fullName.trim().ifBlank { null },
                phone = phone.trim().ifBlank { null },
                birthDate = birthDate.trim().ifBlank { null },
                gender = gender,
                heightCm = heightVal,
                weightKg = weightVal,
                targetWeightKg = targetWeightVal,
                fitnessGoal = fitnessGoal,
                fitnessLevel = fitnessLevel,
                activityLevel = activityLevel,
                trainingDaysPerWeek = daysPerWeek,
                preferredSessionMinutes = sessionMinutes,
                trainingLocation = trainingLocation,
                injuriesNotes = injuriesNotes.trim().ifBlank { null },
                healthNotes = healthNotes.trim().ifBlank { null }
            )
            val result = repository.saveOnboarding(req)
            isSaving = false
            result.onSuccess {
                onCompleted()
            }.onFailure { err ->
                errorMsg = err.message ?: "No se pudo guardar tu perfil."
            }
        }
    }

    Scaffold(
        containerColor = DarkBackground,
        topBar = {
            TopAppBar(
                expandedHeight = 52.dp,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground),
                navigationIcon = {
                    if (isEditing && onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextPrimary)
                        }
                    } else if (step > 0) {
                        IconButton(onClick = { step -= 1 }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás", tint = TextPrimary)
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isEditing) "MI PERFIL FÍSICO" else "CONFIGURA TU PERFIL",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            color = KynectiaLime,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Paso ${step + 1} de 4 • ${stepTitles[step]}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LinearProgressIndicator(
                    progress = { (step + 1) / 4f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = KynectiaLime,
                    trackColor = DarkSurfaceVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = CianTech.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(stepIcons[step], contentDescription = null, tint = CianTech)
                        }
                    }
                    Column {
                        Text(
                            text = stepTitles[step],
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                        Text(
                            text = when (step) {
                                0 -> "Estos datos nos ayudan a personalizar tu perfil y calcular tu IMC."
                                1 -> "Selecciona tu meta principal de entrenamiento."
                                2 -> "Indica tu nivel actual, disponibilidad y dónde entrenas."
                                else -> "Opcional: cuéntanos si tienes molestias o consideraciones médicas."
                            },
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                when (step) {
                    0 -> {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Nombre completo") },
                            leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null, tint = CianTech, modifier = Modifier.size(19.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = onboardingFieldColors()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = heightText,
                                onValueChange = { heightText = it; errorMsg = null },
                                label = { Text("Estatura (cm) *") },
                                leadingIcon = { Icon(Icons.Default.Straighten, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(19.dp)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                colors = onboardingFieldColors()
                            )
                            OutlinedTextField(
                                value = weightText,
                                onValueChange = { weightText = it; errorMsg = null },
                                label = { Text("Peso actual (kg) *") },
                                leadingIcon = { Icon(Icons.Default.MonitorWeight, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(19.dp)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                colors = onboardingFieldColors()
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = birthDate,
                                onValueChange = { birthDate = it },
                                label = { Text("Nacimiento (AAAA-MM-DD)") },
                                placeholder = { Text("1995-08-20") },
                                leadingIcon = { Icon(Icons.Default.Cake, contentDescription = null, tint = CianTech, modifier = Modifier.size(19.dp)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = onboardingFieldColors()
                            )
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text("Teléfono (opcional)") },
                                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null, tint = CianTech, modifier = Modifier.size(19.dp)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                shape = RoundedCornerShape(12.dp),
                                colors = onboardingFieldColors()
                            )
                        }
                        OnboardingSectionTitle(Icons.Default.Wc, "Género")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GENDER_OPTIONS.forEach { opt ->
                                FilterChip(
                                    selected = gender == opt.value,
                                    onClick = { gender = opt.value },
                                    leadingIcon = { Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(opt.label) },
                                    colors = onboardingChipColors()
                                )
                            }
                        }
                    }

                    1 -> {
                        GOAL_OPTIONS.forEach { opt ->
                            SelectableOptionCard(
                                title = opt.label,
                                subtitle = opt.subtitle,
                                icon = opt.icon,
                                selected = fitnessGoal == opt.value,
                                onClick = { fitnessGoal = opt.value }
                            )
                        }
                        OutlinedTextField(
                            value = targetWeightText,
                            onValueChange = { targetWeightText = it },
                            label = { Text("Peso objetivo en kg (opcional)") },
                            placeholder = { Text("Ej. 72") },
                            leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(19.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            colors = onboardingFieldColors()
                        )
                    }

                    2 -> {
                        OnboardingSectionTitle(Icons.Default.MilitaryTech, "Nivel de experiencia")
                        LEVEL_OPTIONS.forEach { opt ->
                            SelectableOptionCard(
                                title = opt.label,
                                subtitle = opt.subtitle,
                                icon = opt.icon,
                                selected = fitnessLevel == opt.value,
                                onClick = { fitnessLevel = opt.value }
                            )
                        }

                        OnboardingSectionTitle(Icons.AutoMirrored.Filled.DirectionsRun, "Nivel de actividad diaria")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ACTIVITY_OPTIONS.forEach { opt ->
                                FilterChip(
                                    selected = activityLevel == opt.value,
                                    onClick = { activityLevel = opt.value },
                                    leadingIcon = { Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(opt.label) },
                                    colors = onboardingChipColors()
                                )
                            }
                        }

                        OnboardingSectionTitle(Icons.Default.CalendarMonth, "¿Cuántos días por semana entrenas? ($daysPerWeek días)")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            (1..7).forEach { d ->
                                FilterChip(
                                    selected = daysPerWeek == d,
                                    onClick = { daysPerWeek = d },
                                    label = { Text("$d") },
                                    colors = onboardingChipColors(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        OnboardingSectionTitle(Icons.Default.Timer, "Duración preferida por sesión")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(30, 45, 60, 75, 90).forEach { mins ->
                                FilterChip(
                                    selected = sessionMinutes == mins,
                                    onClick = { sessionMinutes = mins },
                                    label = { Text("$mins min") },
                                    colors = onboardingChipColors()
                                )
                            }
                        }

                        OnboardingSectionTitle(Icons.Default.Place, "¿Dónde entrenas normalmente?")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LOCATION_OPTIONS.forEach { opt ->
                                FilterChip(
                                    selected = trainingLocation == opt.value,
                                    onClick = { trainingLocation = opt.value },
                                    leadingIcon = { Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(opt.label) },
                                    colors = onboardingChipColors()
                                )
                            }
                        }
                    }

                    3 -> {
                        OutlinedTextField(
                            value = injuriesNotes,
                            onValueChange = { injuriesNotes = it },
                            label = { Text("Lesiones o molestias articulares (opcional)") },
                            placeholder = { Text("Ej. Molestia leve en hombro derecho o rodilla...") },
                            leadingIcon = { Icon(Icons.Default.Healing, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(19.dp)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = onboardingFieldColors()
                        )
                        OutlinedTextField(
                            value = healthNotes,
                            onValueChange = { healthNotes = it },
                            label = { Text("Otras notas de salud (opcional)") },
                            placeholder = { Text("Ej. Asma, hipertensión controlada, recomendaciones médicas...") },
                            leadingIcon = { Icon(Icons.Default.MedicalInformation, contentDescription = null, tint = CianTech, modifier = Modifier.size(19.dp)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = onboardingFieldColors()
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CianTech.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Toda esta información se sincroniza de forma segura con tu cuenta Kynectia y podrás actualizarla en cualquier momento desde Ajustes.",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Surface(
                        color = Color(0x33EF4444),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMsg!!,
                            color = Color(0xFFFFB4A1),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1; errorMsg = null },
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(0.45f)
                            .height(50.dp),
                        shape = RoundedCornerShape(25.dp),
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Text("ATRÁS", color = TextPrimary, fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = {
                        if (step == 0) {
                            val h = heightText.replace(',', '.').toDoubleOrNull()
                            val w = weightText.replace(',', '.').toDoubleOrNull()
                            if (h == null || h < 80.0 || h > 250.0) {
                                errorMsg = "Ingresa una estatura válida (80 - 250 cm)."
                                return@Button
                            }
                            if (w == null || w < 25.0 || w > 300.0) {
                                errorMsg = "Ingresa un peso válido (25 - 300 kg)."
                                return@Button
                            }
                            errorMsg = null
                        }
                        if (step < 3) {
                            step += 1
                        } else {
                            saveProfile()
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AzulElectrico,
                        contentColor = Blanco
                    )
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Blanco, modifier = Modifier.size(22.dp))
                    } else {
                        if (step == 3) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = if (step < 3) "SIGUIENTE" else if (isEditing) "GUARDAR CAMBIOS" else "FINALIZAR",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingSectionTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    }
}

@Composable
private fun SelectableOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) AzulElectrico.copy(alpha = 0.18f) else DarkSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) CianTech else DarkBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) CianTech.copy(alpha = 0.2f) else Color(0x18FFFFFF),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) KynectiaLime else CianTech,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Color.White else TextPrimary,
                    fontSize = 14.sp
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = CianTech)
            }
        }
    }
}

@Composable
private fun onboardingFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = KynectiaLime,
    unfocusedBorderColor = DarkBorder,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = DarkSurface,
    unfocusedContainerColor = DarkSurface
)

@Composable
private fun onboardingChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = AzulElectrico,
    selectedLabelColor = Blanco,
    containerColor = DarkSurface,
    labelColor = TextSecondary
)
