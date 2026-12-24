package com.kynectia.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.model.NotificationPreferencesDto
import com.kynectia.app.notifications.KynectiaNotificationHelper
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.music.MusicControlManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import com.kynectia.app.ui.common.SubscriptionPlanBadge
import com.kynectia.app.ui.common.UserAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    sessionManager: SessionManager,
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
    onEditPhysicalProfile: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf(sessionManager.baseUrl) }
    var connectionStatus by remember { mutableStateOf<String?>(null) }
    var isTestingConnection by remember { mutableStateOf(false) }

    val userProfile = remember { sessionManager.getUserProfile() }
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
    val isDeveloper by TrainingRepository.isDeveloperAccount.collectAsState()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val allowCustomThemes = subscription.features.allowCustomThemes
    val allowCyclicRoutines = subscription.features.allowCyclicRoutines
    var settingsPlanNotice by remember { mutableStateOf<String?>(null) }
    val myRoutinesState by TrainingRepository.myRoutinesState.collectAsState()
    val context = LocalContext.current
    val repository = remember { TrainingRepository(context.applicationContext) }

    if (!settingsPlanNotice.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { settingsPlanNotice = null },
            containerColor = DarkSurface,
            title = { Text("Función no incluida", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(settingsPlanNotice!!, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = { settingsPlanNotice = null },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                expandedHeight = 52.dp,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KynectiaBrandLogo(size = 28.dp, showText = true, horizontal = true)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "AJUSTES",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            color = CianTech,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextPrimary)
                    }
                },
                actions = {
                    SubscriptionPlanBadge(modifier = Modifier.padding(end = 6.dp))
                    if (isTvConnected) {
                        IconButton(onClick = { TvCastManager.rotateTvScreen(context) }) {
                            Icon(
                                Icons.Default.ScreenRotation,
                                contentDescription = "Girar Pantalla TV",
                                tint = CianTech
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Tarjeta de Perfil de Atleta
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            avatarUrl = userProfile.avatarUrl,
                            fullName = userProfile.fullName,
                            size = 54.dp,
                            borderWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = userProfile.fullName ?: "Atleta Kynectia",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                if (isDeveloper) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = CianTech.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = "DESARROLLADOR",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = CianTech,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = userProfile.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onEditPhysicalProfile,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            Icons.Default.FitnessCenter,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mi perfil físico y objetivos",
                            color = CianTech,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = DarkBorder)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Objetivo:", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(userProfile.fitnessGoal ?: "General", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = KynectiaLime)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Métricas:", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("${userProfile.heightCm ?: 175.0} cm | ${userProfile.weightKg ?: 75.0} kg", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }

            // Tarjeta de Apariencia (Modo Claro / Modo Oscuro sincronizado con TV)
            val isDark = ThemeManager.isDarkTheme
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, DarkBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Apariencia de la Aplicación",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isTvConnected) {
                                    "Al cambiar el tema, tu pantalla Android TV vinculada adoptará el mismo modo."
                                } else {
                                    "Elige entre Modo Claro (fondo blanco) o Modo Oscuro."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Opción Modo Claro
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    ThemeManager.setDarkTheme(context, false)
                                    TvCastManager.syncThemeMode(context, "light")
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (!isDark) AzulElectrico else DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (!isDark) 2.dp else 1.dp,
                                color = if (!isDark) CianTech else DarkBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.LightMode,
                                    contentDescription = null,
                                    tint = if (!isDark) Blanco else TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Modo Claro",
                                    fontWeight = FontWeight.Bold,
                                    color = if (!isDark) Blanco else TextPrimary,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        // Opción Modo Oscuro
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    ThemeManager.setDarkTheme(context, true)
                                    TvCastManager.syncThemeMode(context, "dark")
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) AzulElectrico else DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (isDark) 2.dp else 1.dp,
                                color = if (isDark) CianTech else DarkBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.DarkMode,
                                    contentDescription = null,
                                    tint = if (isDark) Blanco else TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Modo Oscuro",
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Blanco else TextPrimary,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = DarkBorder)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Selector de Tema Visual por cuenta (sincronizado con Android TV)
                    val selectedTheme = ThemeManager.selectedVisualTheme
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tema Visual de la Interfaz",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Cambia solo colores y estilos sin afectar funcionalidades. Se guarda en tu cuenta y se sincroniza entre Mobile y TV.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppVisualTheme.entries.forEach { theme ->
                            val isSelected = selectedTheme == theme
                            val isLocked = !theme.isDefault && !allowCustomThemes
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isLocked) {
                                            settingsPlanNotice = "Tu plan \"${subscription.planName}\" no incluye temas visuales personalizados."
                                        } else {
                                            ThemeManager.setVisualTheme(context, theme)
                                        }
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) AzulElectrico.copy(alpha = 0.14f) else DarkSurfaceVariant,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) CianTech else DarkBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Muestras de color del tema
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Surface(
                                            modifier = Modifier.size(18.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            color = theme.previewSurface,
                                            border = BorderStroke(1.dp, DarkBorder)
                                        ) {}
                                        Surface(
                                            modifier = Modifier.size(18.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            color = theme.previewPrimary
                                        ) {}
                                        Surface(
                                            modifier = Modifier.size(18.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            color = theme.previewAccent
                                        ) {}
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = theme.displayName,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                fontSize = 13.sp
                                            )
                                            if (theme.isDefault) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = CianTech.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = "POR DEFECTO",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Black,
                                                        color = CianTech,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = theme.subtitle,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }

                                    Icon(
                                        imageVector = when {
                                            isLocked -> Icons.Default.Lock
                                            isSelected -> Icons.Default.CheckCircle
                                            else -> Icons.Default.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            isLocked -> CalorieOrange
                                            isSelected -> CianTech
                                            else -> TextMuted
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tarjeta de Preferencias de Notificaciones Push (FCM)
            var notifPrefs by remember { mutableStateOf(NotificationPreferencesDto()) }
            LaunchedEffect(Unit) {
                try {
                    val res = withContext(Dispatchers.IO) {
                        ApiClient.getService(context).getNotificationPreferences()
                    }
                    if (res.success && res.data != null) {
                        notifPrefs = res.data
                    }
                } catch (_: Exception) {}
            }
            val saveNotifPrefs: (NotificationPreferencesDto) -> Unit = { updated ->
                notifPrefs = updated
                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            ApiClient.getService(context).updateNotificationPreferences(updated)
                        }
                    } catch (_: Exception) {}
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, DarkBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Notificaciones Push",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Elige qué avisos deseas recibir en tu celular.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    HorizontalDivider(color = DarkBorder)
                    listOf(
                        Triple("Nuevas rutinas", "Cuando se publique un nuevo programa", notifPrefs.new_routines) to { v: Boolean -> saveNotifPrefs(notifPrefs.copy(new_routines = v)) },
                        Triple("Nuevos ejercicios", "Actualizaciones del catálogo técnico", notifPrefs.new_exercises) to { v: Boolean -> saveNotifPrefs(notifPrefs.copy(new_exercises = v)) },
                        Triple("Promociones y ofertas", "Descuentos y novedades comerciales", notifPrefs.promotions) to { v: Boolean -> saveNotifPrefs(notifPrefs.copy(promotions = v)) },
                        Triple("Avisos de tu plan", "Vencimientos, renovaciones y cambios", notifPrefs.plan_alerts) to { v: Boolean -> saveNotifPrefs(notifPrefs.copy(plan_alerts = v)) }
                    ).forEach { (meta, onToggle) ->
                        val (label, desc, checked) = meta
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(desc, color = TextSecondary, fontSize = 11.sp)
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = onToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Blanco,
                                    checkedTrackColor = CianTech,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = DarkSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }

            // Tarjeta de Rutinas Cíclicas
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, if (myRoutinesState.cyclicRoutinesEnabled) CianTech.copy(alpha = 0.6f) else DarkBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (myRoutinesState.cyclicRoutinesEnabled) CianTech.copy(alpha = 0.16f) else DarkSurfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Autorenew,
                                contentDescription = null,
                                tint = CianTech,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rutinas cíclicas",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                append("Recuerda la última rutina terminada y registrada, y al abrir la app te sugiere la siguiente según tu orden en Mis Rutinas.")
                                if (myRoutinesState.cyclicRoutinesEnabled && !myRoutinesState.suggestedNextRoutineName.isNullOrBlank()) {
                                    append("\nSiguiente sugerida: #${myRoutinesState.suggestedNextPosition ?: 1} ${myRoutinesState.suggestedNextRoutineName}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = myRoutinesState.cyclicRoutinesEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !allowCyclicRoutines) {
                                settingsPlanNotice = "Tu plan \"${subscription.planName}\" no incluye rutinas cíclicas automáticas."
                            } else {
                                coroutineScope.launch {
                                    repository.setCyclicRoutinesEnabled(enabled)
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Blanco,
                            checkedTrackColor = CianTech,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = DarkSurfaceVariant
                        )
                    )
                }
            }

            // Tarjeta de Conexión al Backend API (SOLO VISIBLE PARA USUARIOS TIPO DESARROLLADOR)
            if (isDeveloper) {
            var useInternetConnection by remember { mutableStateOf(sessionManager.isInternetMode) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, if (useInternetConnection) CianTech.copy(alpha = 0.55f) else DarkBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = if (useInternetConnection) CianTech.copy(alpha = 0.16f) else WarningAmber.copy(alpha = 0.16f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (useInternetConnection) Icons.Default.Public else Icons.Default.Lan,
                                    contentDescription = null,
                                    tint = if (useInternetConnection) CianTech else WarningAmber,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (useInternetConnection) "Conexión por Internet" else "Conexión por Red Local (LAN)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (useInternetConnection) {
                                    "Funciona desde cualquier red Wi-Fi o datos móviles (https://kynectia.maldo.uk)."
                                } else {
                                    "Solo dentro de tu red local Wi-Fi (http://192.168.20.8:4000)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = useInternetConnection,
                            onCheckedChange = { useInternet ->
                                useInternetConnection = useInternet
                                sessionManager.isInternetMode = useInternet
                                urlInput = sessionManager.baseUrl
                                isTestingConnection = true
                                connectionStatus = null
                                coroutineScope.launch {
                                    val status = testHealthConnection(sessionManager.baseUrl)
                                    connectionStatus = status
                                    isTestingConnection = false
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Blanco,
                                checkedTrackColor = CianTech,
                                uncheckedThumbColor = Blanco,
                                uncheckedTrackColor = WarningAmber.copy(alpha = 0.7f)
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = DarkBorder)
                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL Base del API", color = TextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KynectiaLime,
                            unfocusedBorderColor = DarkBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Botones de presets rápidos
                    Text("Presets rápidos:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = urlInput == SessionManager.INTERNET_URL,
                            onClick = {
                                useInternetConnection = true
                                sessionManager.isInternetMode = true
                                urlInput = SessionManager.INTERNET_URL
                            },
                            label = { Text("Internet (HTTPS)", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Blanco,
                                containerColor = DarkSurfaceVariant,
                                labelColor = TextSecondary
                            )
                        )
                        FilterChip(
                            selected = urlInput == SessionManager.HOST_LAN_URL,
                            onClick = {
                                useInternetConnection = false
                                sessionManager.isInternetMode = false
                                urlInput = SessionManager.HOST_LAN_URL
                            },
                            label = { Text("LAN (192.168.20.8)", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Blanco,
                                containerColor = DarkSurfaceVariant,
                                labelColor = TextSecondary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                sessionManager.baseUrl = urlInput.trim()
                                useInternetConnection = sessionManager.isInternetMode
                                isTestingConnection = true
                                connectionStatus = null

                                coroutineScope.launch {
                                    val status = testHealthConnection(sessionManager.baseUrl)
                                    connectionStatus = status
                                    isTestingConnection = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isTestingConnection) {
                                CircularProgressIndicator(color = Blanco, modifier = Modifier.size(20.dp))
                            } else {
                                Text("Guardar y Probar Conexión", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (connectionStatus != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = if (connectionStatus!!.startsWith("✅")) Color(0x3310B981) else Color(0x33EF4444),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = connectionStatus!!,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (connectionStatus!!.startsWith("✅")) SuccessGreen else Color(0xFFFFB4A1)
                            )
                        }
                    }
                }
            }
            }

            // Botón Cerrar Sesión
            OutlinedButton(
                onClick = {
                    coroutineScope.launch {
                        repository.logoutMobileAndTv(context)
                        KynectiaNotificationHelper.unregisterCurrentToken(context)
                        onLogout()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF6B6B)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x66FF6B6B))
            ) {
                Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("CERRAR SESIÓN", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

suspend fun testHealthConnection(baseUrl: String): String = withContext(Dispatchers.IO) {
    try {
        val healthUrl = if (baseUrl.endsWith("/api/v1/")) {
            baseUrl.replace("/api/v1/", "/api/health")
        } else {
            "${baseUrl.trimEnd('/')}/health"
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(8000, TimeUnit.MILLISECONDS)
            .readTimeout(8000, TimeUnit.MILLISECONDS)
            .build()

        val request = Request.Builder().url(healthUrl).build()
        val response = client.newCall(request).execute()

        if (response.isSuccessful) {
            com.kynectia.app.data.repository.TrainingRepository.setOfflineMode(false)
            "✅ Conexión exitosa con el Backend de Kynectia (${response.code})"
        } else {
            com.kynectia.app.data.repository.TrainingRepository.setOfflineMode(true)
            "⚠️ Servidor respondió con código ${response.code}"
        }
    } catch (e: Exception) {
        com.kynectia.app.data.repository.TrainingRepository.setOfflineMode(true)
        "❌ Servidor no alcanzable: ${e.localizedMessage ?: "Error de conexión"}. La app continúa en modo local offline ultrarrápido."
    }
}
