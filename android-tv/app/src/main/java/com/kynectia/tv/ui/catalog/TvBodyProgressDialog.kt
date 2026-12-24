package com.kynectia.tv.ui.catalog

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.bluetooth.TvOkokScaleBleManager
import com.kynectia.tv.bluetooth.TvScaleLiveReading
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvBodyMeasurementEntry
import com.kynectia.tv.data.TvBodyProgressSummary
import com.kynectia.tv.data.TvCreateBodyMeasurementRequest
import com.kynectia.tv.data.TvSavePairedBleScaleRequest
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import com.kynectia.tv.ui.common.tvDirFocus
import com.kynectia.tv.ui.common.tvDirKeyJump
import com.kynectia.tv.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private fun parseTvEntryLocalDate(iso: String): LocalDate? {
    val raw = iso.trim()
    if (raw.isEmpty()) return null
    return try {
        Instant.parse(raw).atZone(ZoneId.systemDefault()).toLocalDate()
    } catch (_: Exception) {
        try {
            LocalDate.parse(raw.take(10))
        } catch (_: Exception) {
            null
        }
    }
}

private fun formatTvShortDate(date: LocalDate): String {
    val month = date.month.getDisplayName(JavaTextStyle.SHORT, Locale("es", "ES"))
    return "${date.dayOfMonth} $month ${date.year}"
}

private fun fmtKg(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmtCm(v: Double): String = String.format(Locale.US, "%.1f", v)
private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

private fun fmtIsoDateTv(iso: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val clean = iso.substringBefore('.').substringBefore('Z').substringBefore('+')
        val d = parser.parse(clean) ?: return iso.take(10)
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(d)
    } catch (_: Exception) {
        iso.take(10)
    }
}

private enum class TvProgressSection {
    SCALE,
    MEASUREMENTS,
    HISTORY
}

/**
 * Modal de Peso, Báscula Bluetooth OKOK y Medidas Corporales para Android TV.
 * 100% navegable con D-Pad y respetuoso de la orientación configurada (0°/90°/180°/270°).
 * NO incluye cámara ni fotos (exclusivo de la app móvil).
 */
@Composable
fun TvBodyProgressDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncRefreshTrigger by TvTrainingRepository.bodyProgressRefreshTrigger.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()
    val allowBleScale = isLocalOnly || subscription.features.allowBleScale
    val allowProgressPhotos = isLocalOnly || subscription.features.allowProgressPhotos
    val allowBodyMeasurements = isLocalOnly || subscription.features.allowBodyMeasurements
    val userId = remember(syncRefreshTrigger) { TvSessionStorage.getAthleteId() ?: 0 }

    LaunchedEffect(Unit) {
        TvOkokScaleBleManager.initialize(context)
    }
    DisposableEffect(Unit) {
        onDispose {
            TvOkokScaleBleManager.stopScan(context)
        }
    }

    val pairedScale by TvOkokScaleBleManager.pairedScale.collectAsState()
    val isScanning by TvOkokScaleBleManager.isScanning.collectAsState()
    val discoveredScales by TvOkokScaleBleManager.discoveredScales.collectAsState()
    val liveReading by TvOkokScaleBleManager.liveReading.collectAsState()
    val bleError by TvOkokScaleBleManager.errorMessage.collectAsState()

    var section by remember { mutableStateOf(TvProgressSection.SCALE) }
    var showPairingModal by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<TvBodyMeasurementEntry>>(emptyList()) }
    var summary by remember { mutableStateOf(TvBodyProgressSummary()) }
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<TvBodyMeasurementEntry?>(null) }
    var photoViewerItems by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var photoViewerIndex by remember { mutableIntStateOf(0) }
    var photoViewerSubtitle by remember { mutableStateOf("") }

    // Flujo guiado "Pesarme" -> "Guardar peso" / "Repetir"
    var weighSessionActive by remember { mutableStateOf(false) }
    var weighPromptReading by remember { mutableStateOf<TvScaleLiveReading?>(null) }

    // Filtro por calendario dentro de la pestaña Historial
    var displayedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }

    // Controles numéricos amigables para control remoto D-Pad
    var weightKg by remember { mutableDoubleStateOf(70.0) }
    var weightSource by remember { mutableStateOf("manual") }
    var bodyFatPct by remember { mutableStateOf<Double?>(null) }
    var muscleKg by remember { mutableStateOf<Double?>(null) }
    var neckCm by remember { mutableStateOf<Double?>(null) }
    var shouldersCm by remember { mutableStateOf<Double?>(null) }
    var chestCm by remember { mutableStateOf<Double?>(null) }
    var waistCm by remember { mutableStateOf<Double?>(null) }
    var abdomenCm by remember { mutableStateOf<Double?>(null) }
    var hipsCm by remember { mutableStateOf<Double?>(null) }
    var leftArmCm by remember { mutableStateOf<Double?>(null) }
    var rightArmCm by remember { mutableStateOf<Double?>(null) }
    var leftThighCm by remember { mutableStateOf<Double?>(null) }
    var rightThighCm by remember { mutableStateOf<Double?>(null) }
    var leftCalfCm by remember { mutableStateOf<Double?>(null) }
    var rightCalfCm by remember { mutableStateOf<Double?>(null) }

    var pendingForPairing by remember { mutableStateOf(false) }
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            TvOkokScaleBleManager.startScan(context, forPairing = pendingForPairing)
        } else {
            statusMsg = "Permiso de Bluetooth denegado en la TV."
            isError = true
        }
    }

    fun requestBle(forPairing: Boolean) {
        pendingForPairing = forPairing
        if (TvOkokScaleBleManager.hasBlePermissions(context)) {
            TvOkokScaleBleManager.startScan(context, forPairing = forPairing)
        } else {
            blePermLauncher.launch(TvOkokScaleBleManager.requiredPermissions())
        }
    }

    fun resolveActiveUserId(): Int = TvSessionStorage.getAthleteId() ?: userId

    fun loadProgress() {
        val activeUserId = resolveActiveUserId()
        if (activeUserId <= 0) {
            isLoading = false
            return
        }
        scope.launch {
            isLoading = true
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().getBodyProgress(userId = activeUserId, limit = 100)
                }
                if (res.success && res.data != null) {
                    entries = res.data.items
                    summary = res.data.summary
                    TvOkokScaleBleManager.applyRemotePairedScale(
                        context = context,
                        macAddress = res.data.paired_scale?.mac_address,
                        name = res.data.paired_scale?.name
                    )
                    res.data.summary.latest_weight_kg?.let { latest ->
                        if (weightSource == "manual" && liveReading == null) {
                            weightKg = round2(latest)
                        }
                    }
                }
            } catch (e: Exception) {
                statusMsg = "Error cargando historial: ${e.message}"
                isError = true
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(userId, syncRefreshTrigger) {
        loadProgress()
    }

    fun syncScaleToBackend(macAddress: String?, name: String?) {
        val activeUserId = resolveActiveUserId()
        if (activeUserId <= 0) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    TvApiClient.getService().savePairedScale(
                        TvSavePairedBleScaleRequest(
                            user_id = activeUserId,
                            mac_address = macAddress,
                            name = name
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(liveReading?.weightKg, liveReading?.isStable, liveReading?.timestampMs, weighSessionActive) {
        val r = liveReading ?: return@LaunchedEffect
        if (r.weightKg < 0.5) return@LaunchedEffect
        if (r.isStable) {
            weightKg = round2(r.weightKg)
            weightSource = "ble_scale"
            if (weighSessionActive) {
                TvOkokScaleBleManager.stopScan(context)
                weighSessionActive = false
                weighPromptReading = r
            }
        } else if (weighSessionActive && r.stableSamples >= 3) {
            val snapshotTs = r.timestampMs
            delay(2000L)
            val latest = TvOkokScaleBleManager.liveReading.value
            if (weighSessionActive && latest != null && latest.timestampMs == snapshotTs && latest.weightKg >= 0.5) {
                weightKg = round2(latest.weightKg)
                weightSource = "ble_scale"
                TvOkokScaleBleManager.stopScan(context)
                weighSessionActive = false
                weighPromptReading = latest.copy(isStable = true, stabilityProgress = 1f)
            }
        }
    }

    fun saveEntry(includeWeight: Boolean, overrideReading: TvScaleLiveReading? = null) {
        val activeUserId = resolveActiveUserId()
        if (activeUserId <= 0) {
            statusMsg = "Vincula tu cuenta desde el móvil para guardar pesajes."
            isError = true
            return
        }
        if (isSaving) return
        if (!allowBodyMeasurements) {
            statusMsg = "Tu plan \"${subscription.planName}\" no incluye registro de peso y medidas corporales."
            isError = true
            return
        }
        val effectiveWeight = overrideReading?.let { round2(it.weightKg) } ?: round2(weightKg)
        val effectiveSource = when {
            overrideReading != null -> "ble_scale"
            includeWeight && weightSource == "ble_scale" -> "ble_scale"
            else -> "manual"
        }
        scope.launch {
            isSaving = true
            statusMsg = null
            try {
                val req = TvCreateBodyMeasurementRequest(
                    user_id = activeUserId,
                    weight_kg = if (includeWeight || overrideReading != null) effectiveWeight else null,
                    body_fat_pct = bodyFatPct?.let { round1(it) },
                    muscle_mass_kg = muscleKg?.let { round1(it) },
                    neck_cm = neckCm?.let { round1(it) },
                    shoulders_cm = shouldersCm?.let { round1(it) },
                    chest_cm = chestCm?.let { round1(it) },
                    waist_cm = waistCm?.let { round1(it) },
                    abdomen_cm = abdomenCm?.let { round1(it) },
                    hips_cm = hipsCm?.let { round1(it) },
                    left_arm_cm = leftArmCm?.let { round1(it) },
                    right_arm_cm = rightArmCm?.let { round1(it) },
                    left_thigh_cm = leftThighCm?.let { round1(it) },
                    right_thigh_cm = rightThighCm?.let { round1(it) },
                    left_calf_cm = leftCalfCm?.let { round1(it) },
                    right_calf_cm = rightCalfCm?.let { round1(it) },
                    source = effectiveSource,
                    scale_name = if (effectiveSource == "ble_scale") (overrideReading?.scaleName ?: liveReading?.scaleName ?: pairedScale?.name) else null,
                    scale_mac = if (effectiveSource == "ble_scale") (overrideReading?.macAddress ?: liveReading?.macAddress ?: pairedScale?.macAddress) else null
                )
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().createBodyMeasurement(req)
                }
                if (res.success) {
                    statusMsg = "Registro guardado correctamente."
                    isError = false
                    weightSource = "manual"
                    TvOkokScaleBleManager.clearLiveReading()
                    bodyFatPct = null; muscleKg = null
                    neckCm = null; shouldersCm = null; chestCm = null
                    waistCm = null; abdomenCm = null; hipsCm = null
                    leftArmCm = null; rightArmCm = null
                    leftThighCm = null; rightThighCm = null
                    leftCalfCm = null; rightCalfCm = null
                    loadProgress()
                } else {
                    statusMsg = res.message ?: "No se pudo guardar."
                    isError = true
                }
            } catch (e: Exception) {
                statusMsg = "Error guardando: ${e.message}"
                isError = true
            } finally {
                isSaving = false
            }
        }
    }

    val scaleTabFocus = remember { FocusRequester() }
    val measurementsTabFocus = remember { FocusRequester() }
    val historyTabFocus = remember { FocusRequester() }
    val readScaleFocus = remember { FocusRequester() }
    val changeScaleFocus = remember { FocusRequester() }
    val unpairScaleFocus = remember { FocusRequester() }
    val closeBtnFocus = remember { FocusRequester() }
    val pairingCloseFocus = remember { FocusRequester() }
    val deleteCancelFocus = remember { FocusRequester() }
    val weighSaveFocus = remember { FocusRequester() }
    val weighRepeatFocus = remember { FocusRequester() }

    TvOrientedDialog(
        onDismissRequest = {
            TvOkokScaleBleManager.stopScan(context)
            onDismiss()
        },
        dismissOnClickOutside = false
    ) {
        LaunchedEffect(Unit) {
            // Reintentar hasta que TvModalOverlayHost termine de montar e insertar el nodo en la ventana
            for (attempt in 1..10) {
                delay(if (attempt == 1) 80L else 100L)
                if (scaleTabFocus.safeRequestFocus()) break
            }
        }
        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, Color(0x5500E5FF)),
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.MonitorWeight, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(24.dp))
                        Column {
                            Text("Peso y Medidas", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                summary.latest_weight_kg?.let { "Último peso: ${fmtKg(it)} kg" } ?: "Sin registros aún",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    TvFocusablePillButton(
                        label = "Cerrar",
                        onClick = {
                            TvOkokScaleBleManager.stopScan(context)
                            onDismiss()
                        },
                        modifier = Modifier
                            .focusRequester(closeBtnFocus)
                            .tvDirFocus(down = historyTabFocus, left = scaleTabFocus)
                            .tvDirKeyJump(
                                onUp = { closeBtnFocus.safeRequestFocus() },
                                onDown = { historyTabFocus.safeRequestFocus() },
                                onLeft = { scaleTabFocus.safeRequestFocus() },
                                onRight = { closeBtnFocus.safeRequestFocus() }
                            )
                    )
                }

                // Tabs D-Pad (navegación lógica determinista en todas las orientaciones 0°/90°/180°/270°)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvFocusablePillButton(
                        label = "Báscula / Peso",
                        selected = section == TvProgressSection.SCALE,
                        onClick = { section = TvProgressSection.SCALE },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(scaleTabFocus)
                            .tvDirFocus(
                                up = closeBtnFocus,
                                right = measurementsTabFocus,
                                down = if (section == TvProgressSection.SCALE) readScaleFocus else null
                            )
                            .tvDirKeyJump(
                                onUp = { closeBtnFocus.safeRequestFocus() },
                                onRight = { measurementsTabFocus.safeRequestFocus() },
                                onDown = if (section == TvProgressSection.SCALE) {
                                    { readScaleFocus.safeRequestFocus() }
                                } else null
                            )
                    )
                    TvFocusablePillButton(
                        label = "Medidas",
                        selected = section == TvProgressSection.MEASUREMENTS,
                        onClick = { section = TvProgressSection.MEASUREMENTS },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(measurementsTabFocus)
                            .tvDirFocus(
                                up = closeBtnFocus,
                                left = scaleTabFocus,
                                right = historyTabFocus,
                                down = if (section == TvProgressSection.SCALE) changeScaleFocus else null
                            )
                            .tvDirKeyJump(
                                onUp = { closeBtnFocus.safeRequestFocus() },
                                onLeft = { scaleTabFocus.safeRequestFocus() },
                                onRight = { historyTabFocus.safeRequestFocus() },
                                onDown = if (section == TvProgressSection.SCALE) {
                                    { changeScaleFocus.safeRequestFocus() }
                                } else null
                            )
                    )
                    TvFocusablePillButton(
                        label = "Historial (${entries.size})",
                        selected = section == TvProgressSection.HISTORY,
                        onClick = { section = TvProgressSection.HISTORY },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(historyTabFocus)
                            .tvDirFocus(
                                up = closeBtnFocus,
                                left = measurementsTabFocus,
                                down = if (section == TvProgressSection.SCALE) {
                                    if (pairedScale != null) unpairScaleFocus else changeScaleFocus
                                } else null
                            )
                            .tvDirKeyJump(
                                onUp = { closeBtnFocus.safeRequestFocus() },
                                onLeft = { measurementsTabFocus.safeRequestFocus() },
                                onDown = if (section == TvProgressSection.SCALE) {
                                    {
                                        if (pairedScale != null) unpairScaleFocus.safeRequestFocus()
                                        else changeScaleFocus.safeRequestFocus()
                                    }
                                } else null
                            )
                    )
                }

                if (!statusMsg.isNullOrBlank()) {
                    Surface(
                        color = if (isError) Color(0x33FF5252) else Color(0x2800E676),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            statusMsg!!,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                when (section) {
                    TvProgressSection.SCALE -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = pairedScale?.let { "Báscula vinculada: ${it.name} (${it.macAddress})" }
                                                ?: "Báscula OKOK sin vincular (lee la más cercana)",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                                Text(
                                                    text = liveReading?.let { "${fmtKg(it.weightKg)} kg" } ?: "${fmtKg(weightKg)} kg",
                                                    color = if (liveReading?.isStable == true) SuccessGreen else TextPrimary,
                                                    fontSize = 32.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                                Text(
                                                    text = when {
                                                        !bleError.isNullOrBlank() -> bleError!!
                                                        liveReading?.isStable == true -> "Estable (báscula BLE)"
                                                        liveReading != null -> "Pesando... mantente quieto (${(liveReading!!.stabilityProgress * 100).toInt()}%)"
                                                        isScanning -> "Esperando señal... súbete a la báscula"
                                                        weightSource == "ble_scale" -> "Origen: Báscula BLE"
                                                        else -> "Origen: Manual"
                                                    },
                                                    color = if (!bleError.isNullOrBlank()) Color(0xFFFF8A80) else TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                                if (isScanning && liveReading != null && !liveReading!!.isStable) {
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    LinearProgressIndicator(
                                                        progress = { liveReading!!.stabilityProgress },
                                                        color = SuccessGreen,
                                                        trackColor = Color(0x2864748B),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                    )
                                                }
                                            }
                                            if (isScanning) {
                                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = KynectiaLime)
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            TvFocusablePillButton(
                                                label = when {
                                                    !allowBleScale -> "Báscula bloqueada"
                                                    isScanning -> "Detener escaneo"
                                                    else -> "Pesarme"
                                                },
                                                selected = allowBleScale && !isScanning,
                                                onClick = {
                                                    if (!allowBleScale) {
                                                        statusMsg = "Tu plan \"${subscription.planName}\" no incluye báscula Bluetooth. Registra tu peso manualmente o actualiza tu plan."
                                                        isError = true
                                                    } else if (isScanning) {
                                                        weighSessionActive = false
                                                        TvOkokScaleBleManager.stopScan(context)
                                                    } else {
                                                        weighPromptReading = null
                                                        TvOkokScaleBleManager.clearLiveReading()
                                                        weighSessionActive = true
                                                        requestBle(forPairing = false)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .focusRequester(readScaleFocus)
                                                    .tvDirFocus(up = scaleTabFocus, right = changeScaleFocus)
                                                    .tvDirKeyJump(
                                                        onUp = { scaleTabFocus.safeRequestFocus() },
                                                        onRight = { changeScaleFocus.safeRequestFocus() }
                                                    )
                                            )
                                            TvFocusablePillButton(
                                                label = when {
                                                    !allowBleScale -> "Plan superior"
                                                    pairedScale == null -> "Emparejar"
                                                    else -> "Cambiar báscula"
                                                },
                                                onClick = {
                                                    if (!allowBleScale) {
                                                        statusMsg = "Tu plan \"${subscription.planName}\" no incluye emparejamiento de báscula Bluetooth."
                                                        isError = true
                                                    } else {
                                                        showPairingModal = true
                                                        requestBle(forPairing = true)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .focusRequester(changeScaleFocus)
                                                    .tvDirFocus(
                                                        up = measurementsTabFocus,
                                                        left = readScaleFocus,
                                                        right = if (pairedScale != null) unpairScaleFocus else null
                                                    )
                                                    .tvDirKeyJump(
                                                        onUp = { measurementsTabFocus.safeRequestFocus() },
                                                        onLeft = { readScaleFocus.safeRequestFocus() },
                                                        onRight = if (pairedScale != null) {
                                                            { unpairScaleFocus.safeRequestFocus() }
                                                        } else null
                                                    )
                                            )
                                            if (pairedScale != null) {
                                                TvFocusablePillButton(
                                                    label = "Desvincular",
                                                    onClick = {
                                                        TvOkokScaleBleManager.unpairScale(context)
                                                        syncScaleToBackend(null, null)
                                                        statusMsg = "Báscula desvinculada en TV y móvil."
                                                        isError = false
                                                    },
                                                    modifier = Modifier
                                                        .focusRequester(unpairScaleFocus)
                                                        .tvDirFocus(up = historyTabFocus, left = changeScaleFocus)
                                                        .tvDirKeyJump(
                                                            onUp = { historyTabFocus.safeRequestFocus() },
                                                            onLeft = { changeScaleFocus.safeRequestFocus() }
                                                        )
                                                )
                                            }
                                        }
                                    }
                                }

                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Ajuste manual de peso (kg)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TvFocusablePillButton(label = "−1.0", onClick = { weightKg = round2((weightKg - 1.0).coerceAtLeast(1.0)); weightSource = "manual" })
                                            TvFocusablePillButton(label = "−0.1", onClick = { weightKg = round2((weightKg - 0.1).coerceAtLeast(1.0)); weightSource = "manual" })
                                            Text(
                                                "${fmtKg(weightKg)} kg",
                                                color = KynectiaLime,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 18.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TvFocusablePillButton(label = "+0.1", onClick = { weightKg = round2((weightKg + 0.1).coerceAtMost(350.0)); weightSource = "manual" })
                                            TvFocusablePillButton(label = "+1.0", onClick = { weightKg = round2((weightKg + 1.0).coerceAtMost(350.0)); weightSource = "manual" })
                                        }
                                        TvFocusablePillButton(
                                            label = if (isSaving) "Guardando..." else "Guardar peso",
                                            selected = true,
                                            onClick = { saveEntry(includeWeight = true) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                        }
                    }

                    TvProgressSection.MEASUREMENTS -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item { TvStepperRow("Grasa corporal (%)", bodyFatPct, "%", 18.0, 0.5) { bodyFatPct = it } }
                            item { TvStepperRow("Masa muscular (kg)", muscleKg, "kg", 35.0, 0.5) { muscleKg = it } }
                            item { TvStepperRow("Cuello (cm)", neckCm, "cm", 38.0, 0.5) { neckCm = it } }
                            item { TvStepperRow("Hombros (cm)", shouldersCm, "cm", 115.0, 0.5) { shouldersCm = it } }
                            item { TvStepperRow("Pecho (cm)", chestCm, "cm", 98.0, 0.5) { chestCm = it } }
                            item { TvStepperRow("Cintura (cm)", waistCm, "cm", 82.0, 0.5) { waistCm = it } }
                            item { TvStepperRow("Abdomen (cm)", abdomenCm, "cm", 85.0, 0.5) { abdomenCm = it } }
                            item { TvStepperRow("Cadera (cm)", hipsCm, "cm", 96.0, 0.5) { hipsCm = it } }
                            item { TvStepperRow("Brazo Izquierdo (cm)", leftArmCm, "cm", 34.0, 0.5) { leftArmCm = it } }
                            item { TvStepperRow("Brazo Derecho (cm)", rightArmCm, "cm", 34.0, 0.5) { rightArmCm = it } }
                            item { TvStepperRow("Muslo Izquierdo (cm)", leftThighCm, "cm", 56.0, 0.5) { leftThighCm = it } }
                            item { TvStepperRow("Muslo Derecho (cm)", rightThighCm, "cm", 56.0, 0.5) { rightThighCm = it } }
                            item { TvStepperRow("Pantorrilla Izq. (cm)", leftCalfCm, "cm", 37.0, 0.5) { leftCalfCm = it } }
                            item { TvStepperRow("Pantorrilla Der. (cm)", rightCalfCm, "cm", 37.0, 0.5) { rightCalfCm = it } }
                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                                TvFocusablePillButton(
                                    label = if (isSaving) "Guardando..." else "Guardar peso + medidas",
                                    selected = true,
                                    onClick = { saveEntry(includeWeight = true) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    TvProgressSection.HISTORY -> {
                        val entriesByDate = remember(entries) {
                            entries.groupBy { parseTvEntryLocalDate(it.measured_at) }
                                .filterKeys { it != null }
                                .mapKeys { it.key!! }
                        }
                        val filteredEntries = remember(entries, selectedDate) {
                            val d = selectedDate
                            if (d == null) entries
                            else entries.filter { parseTvEntryLocalDate(it.measured_at) == d }
                        }
                        val pts = filteredEntries.filter { it.weight_kg != null }.take(15).reversed()
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                TvBodyProgressCalendarCard(
                                    displayedMonth = displayedMonth,
                                    selectedDate = selectedDate,
                                    entriesByDate = entriesByDate,
                                    onPreviousMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                                    onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                                    onToday = {
                                        val today = LocalDate.now()
                                        displayedMonth = YearMonth.from(today)
                                        selectedDate = today
                                    },
                                    onClear = { selectedDate = null },
                                    onSelectDate = { d -> selectedDate = if (selectedDate == d) null else d }
                                )
                            }
                            if (pts.size >= 2) {
                                item {
                                    TvWeightChart(pts)
                                }
                            }
                            if (isLoading) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = KynectiaLime)
                                    }
                                }
                            } else if (filteredEntries.isEmpty()) {
                                item {
                                    Text(
                                        selectedDate?.let { "Sin registros el ${formatTvShortDate(it)}." }
                                            ?: "No hay registros todavía.",
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                items(filteredEntries, key = { it.id }) { e ->
                                    Surface(
                                        color = DarkSurface,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        e.weight_kg?.let { "${fmtKg(it)} kg" } ?: "Medidas corporales",
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 15.sp
                                                    )
                                                    Text(
                                                        "${fmtIsoDateTv(e.measured_at)} • ${if (e.source == "ble_scale") "Báscula BLE" else "Manual"}",
                                                        color = TextSecondary,
                                                        fontSize = 11.sp
                                                    )
                                                    val details = buildList {
                                                        e.body_fat_pct?.let { add("Grasa ${fmtCm(it)}%") }
                                                        e.muscle_mass_kg?.let { add("Músculo ${fmtCm(it)}kg") }
                                                        e.chest_cm?.let { add("Pecho ${fmtCm(it)}cm") }
                                                        e.waist_cm?.let { add("Cintura ${fmtCm(it)}cm") }
                                                        e.hips_cm?.let { add("Cadera ${fmtCm(it)}cm") }
                                                        e.left_arm_cm?.let { add("B.Izq ${fmtCm(it)}cm") }
                                                        e.right_arm_cm?.let { add("B.Der ${fmtCm(it)}cm") }
                                                    }
                                                    if (details.isNotEmpty()) {
                                                        Text(details.joinToString(" • "), color = CianTech, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                                TvFocusablePillButton(
                                                    label = "Eliminar",
                                                    onClick = { pendingDelete = e }
                                                )
                                            }
                                            val entryPhotos = buildList {
                                                e.photo_front_url?.takeIf { it.isNotBlank() }?.let { raw ->
                                                    TvApiClient.resolveRemoteMediaUrl(raw)?.let { url -> add("Frontal" to url) }
                                                }
                                                e.photo_side_url?.takeIf { it.isNotBlank() }?.let { raw ->
                                                    TvApiClient.resolveRemoteMediaUrl(raw)?.let { url -> add("Lateral" to url) }
                                                }
                                                e.photo_back_url?.takeIf { it.isNotBlank() }?.let { raw ->
                                                    TvApiClient.resolveRemoteMediaUrl(raw)?.let { url -> add("Espalda" to url) }
                                                }
                                            }
                                            if (entryPhotos.isNotEmpty()) {
                                                if (allowProgressPhotos) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        entryPhotos.forEachIndexed { idx, (label, url) ->
                                                            var thumbFocused by remember { mutableStateOf(false) }
                                                            Surface(
                                                                onClick = {
                                                                    photoViewerItems = entryPhotos
                                                                    photoViewerIndex = idx
                                                                    photoViewerSubtitle = "${fmtIsoDateTv(e.measured_at)}${e.weight_kg?.let { " • ${fmtKg(it)} kg" } ?: ""}"
                                                                },
                                                                shape = RoundedCornerShape(10.dp),
                                                                color = DarkBackground,
                                                                border = BorderStroke(
                                                                    if (thumbFocused) 2.5.dp else 1.dp,
                                                                    if (thumbFocused) Color.White else CianTech.copy(alpha = 0.45f)
                                                                ),
                                                                modifier = Modifier
                                                                    .width(88.dp)
                                                                    .height(104.dp)
                                                                    .onFocusChanged { thumbFocused = it.isFocused }
                                                            ) {
                                                                Box(modifier = Modifier.fillMaxSize()) {
                                                                    AsyncImage(
                                                                        model = url,
                                                                        contentDescription = label,
                                                                        contentScale = ContentScale.Crop,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .align(Alignment.BottomCenter)
                                                                            .background(Color(0xB8000000))
                                                                            .padding(vertical = 3.dp),
                                                                        contentAlignment = Alignment.Center
                                                                    ) {
                                                                        Text(
                                                                            text = label,
                                                                            color = Color.White,
                                                                            fontSize = 10.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                            maxLines = 1
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    Surface(
                                                        color = Color(0x28F59E0B),
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(1.dp, Color(0x55F59E0B))
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Icon(Icons.Default.Lock, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(14.dp))
                                                            Text(
                                                                "${entryPhotos.size} foto(s) de progreso • Incluido en planes superiores",
                                                                color = KynectiaOrange,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold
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
            }
        }
    }

    if (showPairingModal) {
        TvOrientedDialog(
            onDismissRequest = {
                showPairingModal = false
                TvOkokScaleBleManager.stopScan(context)
            },
            dismissOnClickOutside = false
        ) {
            LaunchedEffect(Unit) {
                delay(100)
                pairingCloseFocus.safeRequestFocus()
            }
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, Color(0x6600E5FF)),
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Emparejar báscula Bluetooth", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Pisa la báscula OKOK y selecciónala con OK en el control remoto.", color = TextSecondary, fontSize = 12.sp)
                    if (!bleError.isNullOrBlank()) {
                        Text(bleError!!, color = Color(0xFFFF8A80), fontSize = 11.sp)
                    }
                    if (discoveredScales.isEmpty()) {
                        Text("Buscando básculas cercanas...", color = TextSecondary, fontSize = 12.sp)
                    } else {
                        discoveredScales.forEach { dev ->
                            TvFocusablePillButton(
                                label = "${dev.name} • ${dev.macAddress} • ${fmtKg(dev.lastWeightKg)} kg",
                                selected = pairedScale?.macAddress.equals(dev.macAddress, ignoreCase = true),
                                onClick = {
                                    TvOkokScaleBleManager.pairScale(context, dev.macAddress, dev.name)
                                    syncScaleToBackend(dev.macAddress, dev.name)
                                    TvOkokScaleBleManager.stopScan(context)
                                    showPairingModal = false
                                    statusMsg = "Báscula vinculada y sincronizada: ${dev.name}"
                                    isError = false
                                    requestBle(forPairing = false)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFocusablePillButton(label = "Reescanear", onClick = { requestBle(forPairing = true) }, modifier = Modifier.weight(1f))
                        TvFocusablePillButton(
                            label = "Cerrar",
                            onClick = {
                                showPairingModal = false
                                TvOkokScaleBleManager.stopScan(context)
                            },
                            modifier = Modifier.weight(1f).focusRequester(pairingCloseFocus)
                        )
                    }
                }
            }
        }
    }

    weighPromptReading?.let { reading ->
        TvOrientedDialog(
            onDismissRequest = { weighPromptReading = null },
            dismissOnClickOutside = false
        ) {
            LaunchedEffect(reading.timestampMs) {
                for (attempt in 1..8) {
                    delay(if (attempt == 1) 80L else 100L)
                    if (weighSaveFocus.safeRequestFocus()) break
                }
            }
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, KynectiaLime.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.MonitorWeight, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(32.dp))
                    Text("Pesaje completado", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${fmtKg(reading.weightKg)} kg", color = SuccessGreen, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Lectura estable desde ${reading.scaleName}. ¿Deseas guardar este peso o repetir?",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvFocusablePillButton(
                            label = "Repetir",
                            onClick = {
                                weighPromptReading = null
                                TvOkokScaleBleManager.clearLiveReading()
                                weighSessionActive = true
                                requestBle(forPairing = false)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(weighRepeatFocus)
                                .tvDirFocus(right = weighSaveFocus)
                                .tvDirKeyJump(onRight = { weighSaveFocus.safeRequestFocus() })
                        )
                        TvFocusablePillButton(
                            label = "Guardar peso",
                            selected = true,
                            onClick = {
                                val target = reading
                                weighPromptReading = null
                                saveEntry(includeWeight = true, overrideReading = target)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(weighSaveFocus)
                                .tvDirFocus(left = weighRepeatFocus)
                                .tvDirKeyJump(onLeft = { weighRepeatFocus.safeRequestFocus() })
                        )
                    }
                }
            }
        }
    }

    if (photoViewerItems.isNotEmpty()) {
        val safeIdx = photoViewerIndex.coerceIn(0, photoViewerItems.lastIndex)
        val (photoLabel, photoUrl) = photoViewerItems[safeIdx]
        val viewerCloseFocus = remember { FocusRequester() }
        TvOrientedDialog(
            onDismissRequest = { photoViewerItems = emptyList() },
            dismissOnClickOutside = true
        ) {
            LaunchedEffect(Unit) {
                for (attempt in 1..6) {
                    delay(if (attempt == 1) 80L else 100L)
                    if (viewerCloseFocus.safeRequestFocus()) break
                }
            }
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.9f)
                    .padding(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Foto $photoLabel (${safeIdx + 1}/${photoViewerItems.size})",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black
                            )
                            if (photoViewerSubtitle.isNotBlank()) {
                                Text(
                                    text = photoViewerSubtitle,
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        TvFocusablePillButton(
                            label = "Cerrar",
                            selected = true,
                            onClick = { photoViewerItems = emptyList() },
                            modifier = Modifier.focusRequester(viewerCloseFocus)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF060B16)),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = photoLabel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (photoViewerItems.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            TvFocusablePillButton(
                                label = "← Anterior",
                                onClick = {
                                    photoViewerIndex = if (safeIdx > 0) safeIdx - 1 else photoViewerItems.lastIndex
                                }
                            )
                            TvFocusablePillButton(
                                label = "Siguiente →",
                                onClick = {
                                    photoViewerIndex = (safeIdx + 1) % photoViewerItems.size
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        TvOrientedDialog(
            onDismissRequest = { pendingDelete = null },
            dismissOnClickOutside = false
        ) {
            LaunchedEffect(Unit) {
                delay(100)
                deleteCancelFocus.safeRequestFocus()
            }
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0x66FF5252)),
                modifier = Modifier.padding(24.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("¿Eliminar este registro?", color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(fmtIsoDateTv(target.measured_at), color = TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFocusablePillButton(
                            label = "Cancelar",
                            onClick = { pendingDelete = null },
                            modifier = Modifier.focusRequester(deleteCancelFocus)
                        )
                        TvFocusablePillButton(label = "Eliminar", selected = true, onClick = {
                            val delId = target.id
                            pendingDelete = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        TvApiClient.getService().deleteBodyMeasurement(delId, resolveActiveUserId())
                                    }
                                    statusMsg = "Registro eliminado."
                                    isError = false
                                    loadProgress()
                                } catch (e: Exception) {
                                    statusMsg = "Error eliminando: ${e.message}"
                                    isError = true
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun TvStepperRow(
    label: String,
    value: Double?,
    unit: String,
    defaultStart: Double,
    step: Double,
    onValueChange: (Double?) -> Unit
) {
    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(label, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TvFocusablePillButton(
                label = "−",
                onClick = {
                    val base = value ?: defaultStart
                    onValueChange(round1((base - step).coerceAtLeast(1.0)))
                }
            )
            Text(
                text = value?.let { "${fmtCm(it)} $unit" } ?: "—",
                color = if (value != null) KynectiaLime else TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.widthIn(min = 64.dp)
            )
            TvFocusablePillButton(
                label = "+",
                onClick = {
                    val base = value ?: defaultStart
                    onValueChange(round1(base + step))
                }
            )
            if (value != null) {
                TvFocusablePillButton(label = "×", onClick = { onValueChange(null) })
            }
        }
    }
}

@Composable
private fun TvWeightChart(points: List<TvBodyMeasurementEntry>) {
    val values = points.mapNotNull { it.weight_kg }
    if (values.size < 2) return
    val minW = (values.minOrNull() ?: 0.0) - 0.5
    val maxW = (values.maxOrNull() ?: 1.0) + 0.5
    val range = (maxW - minW).coerceAtLeast(1.0)
    Surface(color = DarkSurface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Evolución del peso", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("${fmtKg(values.first())} → ${fmtKg(values.last())} kg", color = KynectiaLime, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(90.dp)) {
                val path = Path()
                val stepX = if (values.size > 1) size.width / (values.size - 1) else size.width
                values.forEachIndexed { i, w ->
                    val x = stepX * i
                    val y = size.height - (((w - minW) / range).toFloat() * size.height)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = KynectiaLime, style = Stroke(width = 4f, cap = StrokeCap.Round))
                values.forEachIndexed { i, w ->
                    val x = stepX * i
                    val y = size.height - (((w - minW) / range).toFloat() * size.height)
                    drawCircle(color = KynectiaLime, radius = 6f, center = Offset(x, y))
                }
            }
        }
    }
}

@Composable
private fun TvBodyProgressCalendarCard(
    displayedMonth: YearMonth,
    selectedDate: LocalDate?,
    entriesByDate: Map<LocalDate, List<TvBodyMeasurementEntry>>,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToday: () -> Unit,
    onClear: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val today = remember { LocalDate.now() }
    val monthTitle = remember(displayedMonth) {
        val name = displayedMonth.month.getDisplayName(JavaTextStyle.FULL, Locale("es", "ES"))
        name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("es", "ES")) else it.toString() } +
            " ${displayedMonth.year}"
    }
    val dayLabels = remember { listOf("L", "M", "X", "J", "V", "S", "D") }
    val firstDayOffset = remember(displayedMonth) {
        displayedMonth.atDay(1).dayOfWeek.value - 1
    }
    val daysInMonth = displayedMonth.lengthOfMonth()
    val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
    val monthRecordDays = remember(entriesByDate, displayedMonth) {
        entriesByDate.keys.count { YearMonth.from(it) == displayedMonth }
    }

    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0x3300E5FF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFocusablePillButton(label = "◄", onClick = onPreviousMonth)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(monthTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        text = buildString {
                            append(if (monthRecordDays == 1) "1 día con datos" else "$monthRecordDays días con datos")
                            selectedDate?.let { append(" • Filtro: ${formatTvShortDate(it)}") }
                        },
                        color = if (selectedDate != null) CianTech else TextSecondary,
                        fontSize = 10.sp
                    )
                }
                TvFocusablePillButton(label = "►", onClick = onNextMonth)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFocusablePillButton(label = "Hoy", onClick = onToday, modifier = Modifier.weight(1f))
                TvFocusablePillButton(
                    label = if (selectedDate == null) "Mostrando todos" else "Ver todos",
                    selected = selectedDate == null,
                    onClick = onClear,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(6.dp).background(SuccessGreen, RoundedCornerShape(50)))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Datos", color = TextSecondary, fontSize = 9.sp)
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.size(6.dp).background(CianTech, RoundedCornerShape(50)))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Fotos", color = TextSecondary, fontSize = 9.sp)
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                dayLabels.forEach { label ->
                    Text(
                        text = label,
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in 0 until totalCells / 7) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val dayNum = cellIndex - firstDayOffset + 1
                            if (dayNum < 1 || dayNum > daysInMonth) {
                                Spacer(modifier = Modifier.weight(1f).height(34.dp))
                            } else {
                                val date = displayedMonth.atDay(dayNum)
                                val dayEntries = entriesByDate[date].orEmpty()
                                val hasEntries = dayEntries.isNotEmpty()
                                val hasPhotos = dayEntries.any {
                                    !it.photo_front_url.isNullOrBlank() ||
                                        !it.photo_side_url.isNullOrBlank() ||
                                        !it.photo_back_url.isNullOrBlank()
                                }
                                var focused by remember(date) { mutableStateOf(false) }
                                val isSelected = selectedDate == date
                                val isToday = date == today

                                val bg = when {
                                    isSelected -> KynectiaLime
                                    focused -> Color(0xFF284259)
                                    hasEntries -> Color(0x2800E676)
                                    else -> DarkBackground
                                }
                                val borderColor = when {
                                    focused -> Color(0xFF0F172A)
                                    isSelected -> KynectiaLime
                                    isToday -> CianTech
                                    hasEntries -> Color(0xAA00C853)
                                    else -> Color(0x3364748B)
                                }

                                Surface(
                                    onClick = { onSelectDate(date) },
                                    color = bg,
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(if (focused) 2.5.dp else 1.dp, borderColor),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .onFocusChanged { focused = it.isFocused }
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            color = when {
                                                isSelected || focused -> Color.White
                                                hasEntries || isToday -> TextPrimary
                                                else -> TextSecondary
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected || focused || hasEntries || isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (hasEntries) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .background(
                                                            if (isSelected || focused) Color.White else SuccessGreen,
                                                            RoundedCornerShape(50)
                                                        )
                                                )
                                                if (hasPhotos) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(4.dp)
                                                            .background(
                                                                if (isSelected || focused) Color.White else CianTech,
                                                                RoundedCornerShape(50)
                                                            )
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
    }
}

@Composable
private fun TvFocusablePillButton(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        selected -> KynectiaLime
        focused -> Color(0xFF284259)
        else -> DarkSurface
    }
    val borderColor = when {
        focused -> Color.White
        selected -> KynectiaLime
        else -> Color(0x33FFFFFF)
    }
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (focused) 2.5.dp else 1.dp, borderColor),
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected || focused) Color.White else TextPrimary,
                fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
