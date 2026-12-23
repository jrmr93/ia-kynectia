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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.bluetooth.TvOkokScaleBleManager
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
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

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
                    TvApiClient.getService().getBodyProgress(userId = activeUserId, limit = 80)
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

    LaunchedEffect(liveReading?.weightKg, liveReading?.isStable) {
        val r = liveReading
        if (r != null && r.isStable && r.weightKg >= 0.5) {
            weightKg = round2(r.weightKg)
            weightSource = "ble_scale"
        }
    }

    fun saveEntry(includeWeight: Boolean) {
        val activeUserId = resolveActiveUserId()
        if (activeUserId <= 0) {
            statusMsg = "Vincula tu cuenta desde el móvil para guardar pesajes."
            isError = true
            return
        }
        if (isSaving) return
        scope.launch {
            isSaving = true
            statusMsg = null
            try {
                val req = TvCreateBodyMeasurementRequest(
                    user_id = activeUserId,
                    weight_kg = if (includeWeight) round2(weightKg) else null,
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
                    source = if (includeWeight && weightSource == "ble_scale") "ble_scale" else "manual",
                    scale_name = if (weightSource == "ble_scale") (liveReading?.scaleName ?: pairedScale?.name) else null,
                    scale_mac = if (weightSource == "ble_scale") (liveReading?.macAddress ?: pairedScale?.macAddress) else null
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
                                            Column {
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
                                                        liveReading != null -> "Estabilizando lectura..."
                                                        isScanning -> "Esperando señal... súbete a la báscula"
                                                        weightSource == "ble_scale" -> "Origen: Báscula BLE"
                                                        else -> "Origen: Manual"
                                                    },
                                                    color = if (!bleError.isNullOrBlank()) Color(0xFFFF8A80) else TextSecondary,
                                                    fontSize = 11.sp
                                                )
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
                                                label = if (isScanning) "Detener escaneo" else "Leer báscula",
                                                selected = !isScanning,
                                                onClick = {
                                                    if (isScanning) TvOkokScaleBleManager.stopScan(context)
                                                    else requestBle(forPairing = false)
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
                                                label = if (pairedScale == null) "Emparejar" else "Cambiar báscula",
                                                onClick = {
                                                    showPairingModal = true
                                                    requestBle(forPairing = true)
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
                        val pts = entries.filter { it.weight_kg != null }.take(15).reversed()
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                            } else if (entries.isEmpty()) {
                                item {
                                    Text("No hay registros todavía.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(entries, key = { it.id }) { e ->
                                    Surface(
                                        color = DarkSurface,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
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
