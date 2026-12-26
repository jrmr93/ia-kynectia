package com.kynectia.app.ui.progress

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.kynectia.app.bluetooth.OkokScaleBleManager
import com.kynectia.app.bluetooth.ScaleLiveReading
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.BodyMeasurementEntry
import com.kynectia.app.data.model.BodyProgressSummary
import com.kynectia.app.data.model.CreateBodyMeasurementRequest
import com.kynectia.app.data.model.SavePairedBleScaleRequest
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as JavaTextStyle
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
private fun AnimatedBleScaleVisual(
    isScanning: Boolean,
    isWeighing: Boolean,
    isStable: Boolean,
    stabilityProgress: Float,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "ble_scale_anim")
    val radarPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_pulse"
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )
    val weighBounce by infinite.animateFloat(
        initialValue = -1.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "weigh_bounce"
    )
    val animatedStability by animateFloatAsState(
        targetValue = if (isStable) 1f else stabilityProgress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 110f),
        label = "stability_arc"
    )

    val accent = when {
        isStable -> SuccessGreen
        isWeighing -> CianTech
        isScanning -> KynectiaLime
        else -> Color(0xFF64748B)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (isWeighing) weighBounce else 0f
                }
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            // Ondas de radar Bluetooth mientras busca señal o está pesando
            if (isScanning && !isStable) {
                listOf(0f, 0.5f).forEach { offset ->
                    val p = (radarPulse + offset) % 1f
                    val radius = w * (0.30f + p * 0.24f)
                    drawCircle(
                        color = accent.copy(alpha = (1f - p) * 0.55f),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Aro de estabilización progresiva alrededor de la báscula
            if (isWeighing || isStable) {
                drawArc(
                    color = accent.copy(alpha = 0.20f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(w * 0.04f, h * 0.04f),
                    size = Size(w * 0.92f, h * 0.92f),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = animatedStability * 360f,
                    useCenter = false,
                    topLeft = Offset(w * 0.04f, h * 0.04f),
                    size = Size(w * 0.92f, h * 0.92f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Cuerpo de vidrio templado de la báscula inteligente
            val padLeft = w * 0.17f
            val padTop = h * 0.17f
            val padSize = w * 0.66f
            val cornerR = CornerRadius(w * 0.12f, w * 0.12f)

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E293B), Color(0xFF090F1D)),
                    startY = padTop,
                    endY = padTop + padSize
                ),
                topLeft = Offset(padLeft, padTop),
                size = Size(padSize, padSize),
                cornerRadius = cornerR
            )

            // Contorno de la plataforma
            drawRoundRect(
                color = accent.copy(alpha = if (isScanning || isWeighing || isStable) 0.85f else 0.45f),
                topLeft = Offset(padLeft, padTop),
                size = Size(padSize, padSize),
                cornerRadius = cornerR,
                style = Stroke(width = 1.6.dp.toPx())
            )

            // 4 electrodos metálicos de bioimpedancia en las esquinas
            val elecAlpha = if (isWeighing) glowPulse else if (isStable) 1f else 0.72f
            val elecBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFE2E8F0).copy(alpha = elecAlpha),
                    Color(0xFF94A3B8).copy(alpha = elecAlpha)
                )
            )
            val eW = padSize * 0.18f
            val eH = padSize * 0.25f
            val eOffX = padSize * 0.08f
            val eOffY = padSize * 0.24f
            listOf(
                Offset(padLeft + eOffX, padTop + eOffY),
                Offset(padLeft + padSize - eOffX - eW, padTop + eOffY),
                Offset(padLeft + eOffX, padTop + padSize - eOffY - eH),
                Offset(padLeft + padSize - eOffX - eW, padTop + padSize - eOffY - eH)
            ).forEach { pos ->
                drawRoundRect(
                    brush = elecBrush,
                    topLeft = pos,
                    size = Size(eW, eH),
                    cornerRadius = CornerRadius(eW * 0.45f, eW * 0.45f)
                )
            }

            // Líneas curvas deportivas centrales
            val curveL = Path().apply {
                moveTo(padLeft + padSize * 0.30f, padTop + padSize * 0.06f)
                quadraticTo(padLeft + padSize * 0.40f, cy, padLeft + padSize * 0.30f, padTop + padSize * 0.94f)
            }
            val curveR = Path().apply {
                moveTo(padLeft + padSize * 0.70f, padTop + padSize * 0.06f)
                quadraticTo(padLeft + padSize * 0.60f, cy, padLeft + padSize * 0.70f, padTop + padSize * 0.94f)
            }
            drawPath(curveL, Color.White.copy(alpha = 0.28f), style = Stroke(width = 1.dp.toPx()))
            drawPath(curveR, Color.White.copy(alpha = 0.28f), style = Stroke(width = 1.dp.toPx()))

            // Pantalla LCD superior iluminada
            val lcdW = padSize * 0.44f
            val lcdH = padSize * 0.19f
            val lcdLeft = cx - lcdW / 2f
            val lcdTop = padTop + padSize * 0.09f
            val lcdColor = when {
                isStable -> SuccessGreen
                isWeighing -> Color(0xFF0EA5E9)
                isScanning -> Color(0xFF0284C7).copy(alpha = 0.55f + 0.45f * glowPulse)
                else -> Color(0xFF1E3A5F)
            }
            drawRoundRect(
                color = lcdColor,
                topLeft = Offset(lcdLeft, lcdTop),
                size = Size(lcdW, lcdH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            // Segmentos luminosos en la pantalla LCD
            val segAlpha = if (isScanning || isWeighing || isStable) 0.92f else 0.38f
            val segW = lcdW * 0.14f
            val segH = lcdH * 0.46f
            val segTop = lcdTop + (lcdH - segH) / 2f
            val segGap = lcdW * 0.055f
            var sx = lcdLeft + lcdW * 0.14f
            repeat(3) { idx ->
                val lit = when {
                    isStable -> true
                    isWeighing -> idx <= ((radarPulse * 3f).toInt())
                    isScanning -> idx == ((radarPulse * 3f).toInt() % 3)
                    else -> false
                }
                drawRoundRect(
                    color = if (lit) Color.White.copy(alpha = segAlpha) else Color.White.copy(alpha = 0.25f),
                    topLeft = Offset(sx, segTop),
                    size = Size(segW, segH),
                    cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                )
                sx += segW + segGap
            }
        }
    }
}

private enum class PhotoSlot(val label: String) {
    FRONT("Frontal"),
    SIDE("Lat. Izq."),
    SIDE_RIGHT("Lat. Der."),
    BACK("Espalda")
}

private fun createTempPhotoFile(context: Context, slot: PhotoSlot): File {
    val dir = File(context.cacheDir, "progress_photos").apply { if (!exists()) mkdirs() }
    return File(dir, "${slot.name.lowercase()}_${System.currentTimeMillis()}.jpg")
}

private fun parseDoubleOrNull(raw: String): Double? {
    val cleaned = raw.trim().replace(',', '.')
    if (cleaned.isBlank()) return null
    return cleaned.toDoubleOrNull()
}

private fun formatIsoDate(iso: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val clean = iso.substringBefore('.').substringBefore('Z').substringBefore('+')
        val date = parser.parse(clean) ?: return iso.take(10)
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(date)
    } catch (_: Exception) {
        iso.take(10)
    }
}

private fun formatKg(value: Double): String = String.format(Locale.US, "%.2f", value)

@Composable
fun BodyProgressScreen(
    repository: TrainingRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionManager = remember { repository.getSessionManager() }
    val userId = remember { sessionManager.getUserProfile().id }

    LaunchedEffect(Unit) {
        OkokScaleBleManager.initialize(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            OkokScaleBleManager.stopScan(context)
        }
    }

    val pairedScale by OkokScaleBleManager.pairedScale.collectAsState()
    val isScanning by OkokScaleBleManager.isScanning.collectAsState()
    val discoveredScales by OkokScaleBleManager.discoveredScales.collectAsState()
    val liveReading by OkokScaleBleManager.liveReading.collectAsState()
    val bleError by OkokScaleBleManager.errorMessage.collectAsState()
    val syncRefreshTrigger by TrainingRepository.bodyProgressRefreshTrigger.collectAsState()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val allowBleScale = subscription.features.allowBleScale
    val allowProgressPhotos = subscription.features.allowProgressPhotos

    var entries by remember { mutableStateOf<List<BodyMeasurementEntry>>(emptyList()) }
    var summary by remember { mutableStateOf(BodyProgressSummary()) }
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    var showPairingDialog by remember { mutableStateOf(false) }
    var showMeasurementsForm by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<BodyMeasurementEntry?>(null) }
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }

    // Flujo guiado de pesaje ("Pesarme" -> "Guardar peso" / "Repetir")
    var weighSessionActive by remember { mutableStateOf(false) }
    var weighPromptReading by remember { mutableStateOf<ScaleLiveReading?>(null) }

    // Filtro por calendario de registros (peso, medidas, fotos)
    var displayedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var showCalendar by remember { mutableStateOf(true) }

    // Formulario
    var weightInput by remember { mutableStateOf("") }
    var weightSource by remember { mutableStateOf("manual") }
    var bodyFatInput by remember { mutableStateOf("") }
    var muscleInput by remember { mutableStateOf("") }
    var neckInput by remember { mutableStateOf("") }
    var shouldersInput by remember { mutableStateOf("") }
    var chestInput by remember { mutableStateOf("") }
    var waistInput by remember { mutableStateOf("") }
    var abdomenInput by remember { mutableStateOf("") }
    var hipsInput by remember { mutableStateOf("") }
    var leftArmInput by remember { mutableStateOf("") }
    var rightArmInput by remember { mutableStateOf("") }
    var leftThighInput by remember { mutableStateOf("") }
    var rightThighInput by remember { mutableStateOf("") }
    var leftCalfInput by remember { mutableStateOf("") }
    var rightCalfInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }

    // Fotos opcionales con cámara (EXCLUSIVO Mobile)
    var photoFrontFile by remember { mutableStateOf<File?>(null) }
    var photoSideFile by remember { mutableStateOf<File?>(null) }
    var photoSideRightFile by remember { mutableStateOf<File?>(null) }
    var photoBackFile by remember { mutableStateOf<File?>(null) }
    var activePhotoSlot by remember { mutableStateOf<PhotoSlot?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    var pendingScanForPairing by remember { mutableStateOf(false) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) {
            OkokScaleBleManager.startScan(context, forPairing = pendingScanForPairing)
        } else {
            feedbackMsg = "Permiso de Bluetooth denegado. No se puede leer la báscula."
            isErrorFeedback = true
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val slot = activePhotoSlot
        val file = pendingCameraFile
        if (success && slot != null && file != null && file.exists() && file.length() > 0L) {
            when (slot) {
                PhotoSlot.FRONT -> photoFrontFile = file
                PhotoSlot.SIDE -> photoSideFile = file
                PhotoSlot.SIDE_RIGHT -> photoSideRightFile = file
                PhotoSlot.BACK -> photoBackFile = file
            }
        }
        activePhotoSlot = null
        pendingCameraFile = null
    }

    fun launchCamera(slot: PhotoSlot) {
        val file = createTempPhotoFile(context, slot)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        activePhotoSlot = slot
        pendingCameraFile = file
        takePictureLauncher.launch(uri)
    }

    var slotPendingPermission by remember { mutableStateOf<PhotoSlot?>(null) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val slot = slotPendingPermission
        slotPendingPermission = null
        if (granted && slot != null) {
            launchCamera(slot)
        } else {
            feedbackMsg = "Permiso de cámara denegado."
            isErrorFeedback = true
        }
    }

    fun requestCameraFor(slot: PhotoSlot) {
        if (!allowProgressPhotos) {
            feedbackMsg = "Tu plan \"${subscription.planName}\" no incluye fotografías de progreso. Actualiza tu plan para subir fotos."
            isErrorFeedback = true
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCamera(slot)
        } else {
            slotPendingPermission = slot
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestBleScan(forPairing: Boolean) {
        pendingScanForPairing = forPairing
        if (OkokScaleBleManager.hasBlePermissions(context)) {
            OkokScaleBleManager.startScan(context, forPairing = forPairing)
        } else {
            blePermissionLauncher.launch(OkokScaleBleManager.requiredPermissions())
        }
    }

    fun loadProgress() {
        if (userId <= 0) {
            isLoading = false
            return
        }
        scope.launch {
            isLoading = true
            try {
                val res = withContext(Dispatchers.IO) {
                    ApiClient.getService(context).getBodyProgress(userId = userId, limit = 100)
                }
                if (res.success && res.data != null) {
                    entries = res.data.items
                    summary = res.data.summary
                    OkokScaleBleManager.applyRemotePairedScale(
                        context = context,
                        macAddress = res.data.paired_scale?.mac_address,
                        name = res.data.paired_scale?.name
                    )
                }
            } catch (e: Exception) {
                feedbackMsg = "No se pudo cargar el historial: ${e.message}"
                isErrorFeedback = true
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(userId, syncRefreshTrigger) {
        loadProgress()
    }

    fun syncScaleToBackend(macAddress: String?, name: String?) {
        if (userId <= 0) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ApiClient.getService(context).savePairedScale(
                        SavePairedBleScaleRequest(
                            user_id = userId,
                            mac_address = macAddress,
                            name = name
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    // Autocompletar peso y preguntar automáticamente Guardar peso / Repetir
    // solo cuando la báscula termine de pesar (estable >= 3.2 s o deje de transmitir tras estabilizar)
    LaunchedEffect(liveReading?.weightKg, liveReading?.isStable, liveReading?.timestampMs, weighSessionActive) {
        val reading = liveReading ?: return@LaunchedEffect
        if (reading.weightKg < 0.5) return@LaunchedEffect
        if (reading.isStable) {
            weightInput = formatKg(reading.weightKg)
            weightSource = "ble_scale"
            if (weighSessionActive) {
                OkokScaleBleManager.stopScan(context)
                weighSessionActive = false
                weighPromptReading = reading
            }
        } else if (weighSessionActive && reading.stableSamples >= 3) {
            val snapshotTs = reading.timestampMs
            delay(2000L)
            val latest = OkokScaleBleManager.liveReading.value
            if (weighSessionActive && latest != null && latest.timestampMs == snapshotTs && latest.weightKg >= 0.5) {
                weightInput = formatKg(latest.weightKg)
                weightSource = "ble_scale"
                OkokScaleBleManager.stopScan(context)
                weighSessionActive = false
                weighPromptReading = latest.copy(isStable = true, stabilityProgress = 1f)
            }
        }
    }

    suspend fun uploadPhotoIfPresent(file: File?): String? {
        if (file == null || !file.exists() || file.length() == 0L) return null
        return withContext(Dispatchers.IO) {
            val part = MultipartBody.Part.createFormData(
                "photo",
                file.name,
                file.asRequestBody("image/jpeg".toMediaType())
            )
            val res = ApiClient.getService(context).uploadProgressPhoto(part)
            if (res.success && res.data != null && res.data.file_path.isNotBlank()) {
                res.data.file_path
            } else {
                throw IllegalStateException(res.message ?: "Error subiendo foto")
            }
        }
    }

    fun saveEntry(overrideReading: ScaleLiveReading? = null) {
        if (userId <= 0 || isSaving) return
        val w = overrideReading?.weightKg?.let { Math.round(it * 100.0) / 100.0 } ?: parseDoubleOrNull(weightInput)
        val effectiveSource = when {
            overrideReading != null -> "ble_scale"
            weightSource == "ble_scale" && w != null -> "ble_scale"
            else -> "manual"
        }
        val reqBody = CreateBodyMeasurementRequest(
            user_id = userId,
            weight_kg = w,
            body_fat_pct = parseDoubleOrNull(bodyFatInput),
            muscle_mass_kg = parseDoubleOrNull(muscleInput),
            neck_cm = parseDoubleOrNull(neckInput),
            shoulders_cm = parseDoubleOrNull(shouldersInput),
            chest_cm = parseDoubleOrNull(chestInput),
            waist_cm = parseDoubleOrNull(waistInput),
            abdomen_cm = parseDoubleOrNull(abdomenInput),
            hips_cm = parseDoubleOrNull(hipsInput),
            left_arm_cm = parseDoubleOrNull(leftArmInput),
            right_arm_cm = parseDoubleOrNull(rightArmInput),
            left_thigh_cm = parseDoubleOrNull(leftThighInput),
            right_thigh_cm = parseDoubleOrNull(rightThighInput),
            left_calf_cm = parseDoubleOrNull(leftCalfInput),
            right_calf_cm = parseDoubleOrNull(rightCalfInput),
            source = effectiveSource,
            scale_name = if (effectiveSource == "ble_scale") (overrideReading?.scaleName ?: liveReading?.scaleName ?: pairedScale?.name) else null,
            scale_mac = if (effectiveSource == "ble_scale") (overrideReading?.macAddress ?: liveReading?.macAddress ?: pairedScale?.macAddress) else null,
            notes = notesInput.trim().takeIf { it.isNotBlank() }
        )

        val hasAny = w != null || reqBody.body_fat_pct != null || reqBody.muscle_mass_kg != null ||
            reqBody.neck_cm != null || reqBody.shoulders_cm != null || reqBody.chest_cm != null ||
            reqBody.waist_cm != null || reqBody.abdomen_cm != null || reqBody.hips_cm != null ||
            reqBody.left_arm_cm != null || reqBody.right_arm_cm != null ||
            reqBody.left_thigh_cm != null || reqBody.right_thigh_cm != null ||
            reqBody.left_calf_cm != null || reqBody.right_calf_cm != null ||
            photoFrontFile != null || photoSideFile != null || photoSideRightFile != null || photoBackFile != null

        if (!hasAny) {
            feedbackMsg = "Ingresa al menos un peso, medida corporal o fotografía."
            isErrorFeedback = true
            return
        }

        scope.launch {
            isSaving = true
            feedbackMsg = null
            try {
                val frontUrl = uploadPhotoIfPresent(photoFrontFile)
                val sideUrl = uploadPhotoIfPresent(photoSideFile)
                val sideRightUrl = uploadPhotoIfPresent(photoSideRightFile)
                val backUrl = uploadPhotoIfPresent(photoBackFile)

                val finalReq = reqBody.copy(
                    photo_front_url = frontUrl,
                    photo_side_url = sideUrl,
                    photo_side_right_url = sideRightUrl,
                    photo_back_url = backUrl
                )
                val res = withContext(Dispatchers.IO) {
                    ApiClient.getService(context).createBodyMeasurement(finalReq)
                }
                if (res.success && res.data != null) {
                    if (w != null) {
                        val cur = sessionManager.getUserProfile()
                        sessionManager.saveUserProfile(cur.copy(weightKg = w))
                    }
                    weightInput = ""
                    weightSource = "manual"
                    bodyFatInput = ""
                    muscleInput = ""
                    neckInput = ""
                    shouldersInput = ""
                    chestInput = ""
                    waistInput = ""
                    abdomenInput = ""
                    hipsInput = ""
                    leftArmInput = ""
                    rightArmInput = ""
                    leftThighInput = ""
                    rightThighInput = ""
                    leftCalfInput = ""
                    rightCalfInput = ""
                    notesInput = ""
                    photoFrontFile = null
                    photoSideFile = null
                    photoSideRightFile = null
                    photoBackFile = null
                    OkokScaleBleManager.clearLiveReading()
                    feedbackMsg = "Registro guardado correctamente."
                    isErrorFeedback = false
                    loadProgress()
                } else {
                    feedbackMsg = res.message ?: "No se pudo guardar el registro."
                    isErrorFeedback = true
                }
            } catch (e: Exception) {
                feedbackMsg = "Error guardando progreso: ${e.message}"
                isErrorFeedback = true
            } finally {
                isSaving = false
            }
        }
    }

    // Datos agrupados por fecha para el calendario de progreso
    val entriesByDate = remember(entries) {
        entries.groupBy { parseEntryLocalDate(it.measured_at) }
            .filterKeys { it != null }
            .mapKeys { it.key!! }
    }
    val filteredEntries = remember(entries, selectedDate) {
        val date = selectedDate
        if (date == null) entries
        else entries.filter { parseEntryLocalDate(it.measured_at) == date }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Cabecera
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    KynectiaBrandLogo(size = 28.dp, showText = true, horizontal = true)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PESO Y MEDIDAS",
                        fontFamily = Exo2,
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp,
                        color = CianTech,
                        letterSpacing = 1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { loadProgress() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = KynectiaLime)
                }
            }
        }

        // Resumen rápido
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryMetricCard(
                    label = "PESO ACTUAL",
                    value = summary.latest_weight_kg?.let { "${formatKg(it)} kg" } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                val delta = summary.weight_delta_kg
                SummaryMetricCard(
                    label = "VARIACIÓN",
                    value = when {
                        delta == null -> "—"
                        delta > 0 -> "+${formatKg(delta)} kg"
                        else -> "${formatKg(delta)} kg"
                    },
                    valueColor = when {
                        delta == null -> TextPrimary
                        delta < 0 -> SuccessGreen
                        delta > 0 -> Color(0xFFFFB74D)
                        else -> TextPrimary
                    },
                    modifier = Modifier.weight(1f)
                )
                SummaryMetricCard(
                    label = "META",
                    value = summary.target_weight_kg?.let { "${formatKg(it)} kg" } ?: "—",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Feedback
        if (!feedbackMsg.isNullOrBlank()) {
            item {
                Surface(
                    color = if (isErrorFeedback) Color(0x33FF5252) else Color(0x2800E676),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isErrorFeedback) Color(0x66FF5252) else Color(0x5500E676)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = feedbackMsg!!,
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { feedbackMsg = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Tarjeta 1: Báscula Bluetooth BLE
        item {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0x3300E5FF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.MonitorWeight, contentDescription = null, tint = KynectiaLime)
                            Column {
                                Text(
                                    text = "Báscula Bluetooth (BLE)",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = pairedScale?.let { "${it.name} • ${it.macAddress}" }
                                        ?: "Sin báscula vinculada (lee la más cercana)",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = KynectiaLime
                            )
                        }
                    }

                    // Lectura en vivo con animación profesional de báscula Bluetooth
                    Surface(
                        color = DarkBackground,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                liveReading?.isStable == true -> SuccessGreen.copy(alpha = 0.55f)
                                isScanning -> CianTech.copy(alpha = 0.4f)
                                else -> Color(0x1FFFFFFF)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedBleScaleVisual(
                                isScanning = isScanning,
                                isWeighing = liveReading != null && liveReading?.isStable != true,
                                isStable = liveReading?.isStable == true,
                                stabilityProgress = liveReading?.stabilityProgress ?: 0f,
                                modifier = Modifier.size(86.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = liveReading?.let { "${formatKg(it.weightKg)} kg" } ?: "--.-- kg",
                                    color = if (liveReading?.isStable == true) SuccessGreen else TextPrimary,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = when {
                                        !bleError.isNullOrBlank() -> bleError!!
                                        liveReading?.isStable == true -> "Peso estable detectado (${liveReading!!.scaleName})"
                                        liveReading != null -> "Pesando... mantente quieto en la báscula (${(liveReading!!.stabilityProgress * 100).toInt()}%)"
                                        isScanning -> "Esperando señal... súbete a la báscula"
                                        else -> "Pulsa Pesarme y súbete"
                                    },
                                    color = if (!bleError.isNullOrBlank()) Color(0xFFFF8A80) else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (isScanning && liveReading != null && !liveReading!!.isStable) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { liveReading!!.stabilityProgress },
                                        color = SuccessGreen,
                                        trackColor = Color(0x28FFFFFF),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                    )
                                }
                            }
                            if (liveReading != null) {
                                TextButton(onClick = {
                                    weightInput = formatKg(liveReading!!.weightKg)
                                    weightSource = "ble_scale"
                                }) {
                                    Text("Usar", color = KynectiaLime, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!allowBleScale) {
                                    feedbackMsg = "Tu plan \"${subscription.planName}\" no incluye báscula Bluetooth. Registra tu peso manualmente o actualiza tu plan."
                                    isErrorFeedback = true
                                } else if (isScanning) {
                                    weighSessionActive = false
                                    OkokScaleBleManager.stopScan(context)
                                } else {
                                    weighPromptReading = null
                                    OkokScaleBleManager.clearLiveReading()
                                    weighSessionActive = true
                                    requestBleScan(forPairing = false)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    !allowBleScale -> Color(0xFF374151)
                                    isScanning -> Color(0xFF455A64)
                                    else -> KynectiaLime
                                },
                                contentColor = Blanco
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                when {
                                    !allowBleScale -> Icons.Default.Lock
                                    isScanning -> Icons.Default.Stop
                                    else -> Icons.Default.BluetoothSearching
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                when {
                                    !allowBleScale -> "Bloqueado"
                                    isScanning -> "Detener"
                                    else -> "Pesarme"
                                },
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (!allowBleScale) {
                                    feedbackMsg = "Tu plan \"${subscription.planName}\" no incluye emparejamiento de báscula Bluetooth."
                                    isErrorFeedback = true
                                } else {
                                    showPairingDialog = true
                                    requestBleScan(forPairing = true)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0x6600E5FF)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (pairedScale == null) "Emparejar" else "Cambiar",
                                color = KynectiaLime,
                                maxLines = 1
                            )
                        }
                    }

                    if (pairedScale != null) {
                        TextButton(
                            onClick = {
                                OkokScaleBleManager.unpairScale(context)
                                syncScaleToBackend(null, null)
                                feedbackMsg = "Báscula desvinculada en móvil y TV."
                                isErrorFeedback = false
                            },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.LinkOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Desvincular báscula actual", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Tarjeta 2: Registro manual / guardado de peso, medidas y fotos
        item {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Nuevo registro",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Surface(
                            color = if (weightSource == "ble_scale") Color(0x3300E676) else Color(0x22FFFFFF),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (weightSource == "ble_scale") "Báscula BLE" else "Manual",
                                color = if (weightSource == "ble_scale") SuccessGreen else TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = {
                            weightInput = it
                            weightSource = "manual"
                        },
                        label = { Text("Peso (kg)") },
                        placeholder = { Text("Ej: 74.50") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        leadingIcon = { Icon(Icons.Default.Scale, contentDescription = null, tint = KynectiaLime) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Botón expandir medidas corporales opcionales
                    OutlinedButton(
                        onClick = { showMeasurementsForm = !showMeasurementsForm },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            if (showMeasurementsForm) Icons.Default.ExpandLess else Icons.Default.Straighten,
                            contentDescription = null,
                            tint = KynectiaLime,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (showMeasurementsForm) "Ocultar medidas corporales" else "Añadir medidas corporales (opcional)",
                            color = TextPrimary
                        )
                    }

                    AnimatedVisibility(visible = showMeasurementsForm) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PairDecimalRow("Grasa (%)", bodyFatInput, { bodyFatInput = it }, BodyMeasureKind.BODY_FAT, "Músculo (kg)", muscleInput, { muscleInput = it }, BodyMeasureKind.MUSCLE)
                            PairDecimalRow("Cuello (cm)", neckInput, { neckInput = it }, BodyMeasureKind.NECK, "Hombros (cm)", shouldersInput, { shouldersInput = it }, BodyMeasureKind.SHOULDERS)
                            PairDecimalRow("Pecho (cm)", chestInput, { chestInput = it }, BodyMeasureKind.CHEST, "Cintura (cm)", waistInput, { waistInput = it }, BodyMeasureKind.WAIST)
                            PairDecimalRow("Abdomen (cm)", abdomenInput, { abdomenInput = it }, BodyMeasureKind.ABDOMEN, "Cadera (cm)", hipsInput, { hipsInput = it }, BodyMeasureKind.HIPS)
                            PairDecimalRow("Brazo Izq (cm)", leftArmInput, { leftArmInput = it }, BodyMeasureKind.LEFT_ARM, "Brazo Der (cm)", rightArmInput, { rightArmInput = it }, BodyMeasureKind.RIGHT_ARM)
                            PairDecimalRow("Muslo Izq (cm)", leftThighInput, { leftThighInput = it }, BodyMeasureKind.LEFT_THIGH, "Muslo Der (cm)", rightThighInput, { rightThighInput = it }, BodyMeasureKind.RIGHT_THIGH)
                            PairDecimalRow("Pantorrilla Izq", leftCalfInput, { leftCalfInput = it }, BodyMeasureKind.LEFT_CALF, "Pantorrilla Der", rightCalfInput, { rightCalfInput = it }, BodyMeasureKind.RIGHT_CALF)
                            OutlinedTextField(
                                value = notesInput,
                                onValueChange = { notesInput = it },
                                label = { Text("Notas (opcional)") },
                                placeholder = { Text("Ej: En ayunas, post entrenamiento...") },
                                leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null, tint = TextSecondary.copy(alpha = 0.75f), modifier = Modifier.size(18.dp)) },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Fotografías de progreso con cámara (SOLO ANDROID MOBILE — 4 ángulos)
                    Text(
                        text = "Fotografías de progreso (4 ángulos opcionales, cámara)",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoSlotCard(
                                slot = PhotoSlot.FRONT,
                                file = photoFrontFile,
                                onCapture = { requestCameraFor(PhotoSlot.FRONT) },
                                onRemove = { photoFrontFile = null },
                                modifier = Modifier.weight(1f)
                            )
                            PhotoSlotCard(
                                slot = PhotoSlot.BACK,
                                file = photoBackFile,
                                onCapture = { requestCameraFor(PhotoSlot.BACK) },
                                onRemove = { photoBackFile = null },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoSlotCard(
                                slot = PhotoSlot.SIDE,
                                file = photoSideFile,
                                onCapture = { requestCameraFor(PhotoSlot.SIDE) },
                                onRemove = { photoSideFile = null },
                                modifier = Modifier.weight(1f)
                            )
                            PhotoSlotCard(
                                slot = PhotoSlot.SIDE_RIGHT,
                                file = photoSideRightFile,
                                onCapture = { requestCameraFor(PhotoSlot.SIDE_RIGHT) },
                                onRemove = { photoSideRightFile = null },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Button(
                        onClick = { saveEntry() },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Blanco)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Guardando...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("GUARDAR REGISTRO", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Gráfica simple de evolución de peso (según filtro activo)
        val weightPoints = filteredEntries.filter { it.weight_kg != null }.take(15).reversed()
        if (weightPoints.size >= 2) {
            item {
                WeightEvolutionChartCard(weightPoints)
            }
        }

        // Título historial + botón mostrar/ocultar calendario
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedDate?.let {
                        "HISTORIAL • ${formatShortLocalDate(it).uppercase()} (${filteredEntries.size})"
                    } ?: "HISTORIAL (${entries.size})",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selectedDate != null) {
                        TextButton(
                            onClick = { selectedDate = null },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Ver todos", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = { showCalendar = !showCalendar },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0x4400E5FF)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(Icons.Default.DateRange, contentDescription = null, tint = CianTech, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showCalendar) "Ocultar" else "Calendario", color = CianTech, fontSize = 11.sp)
                    }
                }
            }
        }

        if (showCalendar) {
            item {
                BodyProgressCalendarCard(
                    displayedMonth = displayedMonth,
                    selectedDate = selectedDate,
                    entriesByDate = entriesByDate,
                    onPreviousMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                    onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                    onTodayClick = {
                        val today = LocalDate.now()
                        displayedMonth = YearMonth.from(today)
                        selectedDate = today
                    },
                    onClearFilter = { selectedDate = null },
                    onSelectDate = { d ->
                        selectedDate = if (selectedDate == d) null else d
                    }
                )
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
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = selectedDate?.let {
                            "Sin registros de peso, medidas ni fotos el ${formatShortLocalDate(it)}."
                        } ?: "Aún no tienes registros de peso o medidas. Usa tu báscula Bluetooth o regístralo manualmente arriba.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredEntries, key = { it.id }) { entry ->
                BodyMeasurementHistoryCard(
                    entry = entry,
                    context = context,
                    onPhotoClick = { url -> previewPhotoUrl = url },
                    onDeleteClick = { pendingDelete = entry }
                )
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    // Diálogo para emparejar / cambiar báscula
    if (showPairingDialog) {
        Dialog(onDismissRequest = {
            showPairingDialog = false
            OkokScaleBleManager.stopScan(context)
        }) {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0x4400E5FF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Emparejar báscula Bluetooth",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = KynectiaLime)
                        }
                    }
                    Text(
                        text = "Súbete o pisa tu báscula Bluetooth para que aparezca en la lista y selecciona la que deseas usar.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!bleError.isNullOrBlank()) {
                        Text(text = bleError!!, color = Color(0xFFFF8A80), style = MaterialTheme.typography.labelSmall)
                    }
                    if (discoveredScales.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Buscando básculas cercanas...",
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            discoveredScales.forEach { dev ->
                                val isCurrent = pairedScale?.macAddress.equals(dev.macAddress, ignoreCase = true)
                                Surface(
                                    color = if (isCurrent) Color(0x2800E676) else DarkBackground,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isCurrent) SuccessGreen else Color(0x22FFFFFF)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            OkokScaleBleManager.pairScale(context, dev.macAddress, dev.name)
                                            syncScaleToBackend(dev.macAddress, dev.name)
                                            OkokScaleBleManager.stopScan(context)
                                            showPairingDialog = false
                                            feedbackMsg = "Báscula vinculada y sincronizada: ${dev.name} (${dev.macAddress})"
                                            isErrorFeedback = false
                                            requestBleScan(forPairing = false)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dev.name, color = TextPrimary, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${dev.macAddress} • ${dev.rssi} dBm",
                                                color = TextSecondary,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Text(
                                            "${formatKg(dev.lastWeightKg)} kg",
                                            color = KynectiaLime,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { requestBleScan(forPairing = true) }) {
                            Text("Reescanear", color = KynectiaLime)
                        }
                        TextButton(onClick = {
                            showPairingDialog = false
                            OkokScaleBleManager.stopScan(context)
                        }) {
                            Text("Cerrar", color = TextSecondary)
                        }
                    }
                }
            }
        }
    }

    // Diálogo automático al finalizar el pesaje: Guardar peso o Repetir
    weighPromptReading?.let { reading ->
        Dialog(onDismissRequest = { weighPromptReading = null }) {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, KynectiaLime.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MonitorWeight,
                        contentDescription = null,
                        tint = KynectiaLime,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Pesaje completado",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${formatKg(reading.weightKg)} kg",
                        color = SuccessGreen,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Lectura estable desde ${reading.scaleName}. ¿Deseas guardar este peso o repetir el pesaje?",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                weighPromptReading = null
                                OkokScaleBleManager.clearLiveReading()
                                weighSessionActive = true
                                requestBleScan(forPairing = false)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0x6600E5FF)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Repetir", color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                val target = reading
                                weighPromptReading = null
                                saveEntry(overrideReading = target)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guardar peso", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    // Confirmación de eliminación
    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminar registro") },
            text = { Text("¿Deseas eliminar el registro del ${formatIsoDate(entry.measured_at)}?") },
            confirmButton = {
                TextButton(onClick = {
                    val target = entry
                    pendingDelete = null
                    scope.launch {
                        try {
                            val res = withContext(Dispatchers.IO) {
                                ApiClient.getService(context).deleteBodyMeasurement(target.id, userId)
                            }
                            if (res.success) {
                                feedbackMsg = "Registro eliminado."
                                isErrorFeedback = false
                                loadProgress()
                            }
                        } catch (e: Exception) {
                            feedbackMsg = "No se pudo eliminar: ${e.message}"
                            isErrorFeedback = true
                        }
                    }
                }) {
                    Text("Eliminar", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Vista previa de foto en pantalla completa
    previewPhotoUrl?.let { url ->
        Dialog(onDismissRequest = { previewPhotoUrl = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "Foto de progreso",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                )
                IconButton(
                    onClick = { previewPhotoUrl = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color(0x99000000), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, color = valueColor, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PairDecimalRow(
    label1: String,
    value1: String,
    onChange1: (String) -> Unit,
    kind1: BodyMeasureKind,
    label2: String,
    value2: String,
    onChange2: (String) -> Unit,
    kind2: BodyMeasureKind
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = value1,
            onValueChange = onChange1,
            label = { Text(label1, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                BodyMeasureIcon(kind = kind1, size = 20.dp)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = value2,
            onValueChange = onChange2,
            label = { Text(label2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                BodyMeasureIcon(kind = kind2, size = 20.dp)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PhotoSlotCard(
    slot: PhotoSlot,
    file: File?,
    onCapture: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DarkBackground)
            .border(1.dp, if (file != null) KynectiaLime else Color(0x33FFFFFF), RoundedCornerShape(10.dp))
            .clickable { onCapture() },
        contentAlignment = Alignment.Center
    ) {
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = slot.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(22.dp)
                    .background(Color(0xAA000000), CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Quitar", tint = Color.White, modifier = Modifier.size(14.dp))
            }
            Surface(
                color = Color(0xAA000000),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Text(
                    slot.label,
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(22.dp))
                Text(slot.label, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun WeightEvolutionChartCard(points: List<BodyMeasurementEntry>) {
    val values = points.mapNotNull { it.weight_kg }
    if (values.size < 2) return
    val minW = (values.minOrNull() ?: 0.0) - 0.5
    val maxW = (values.maxOrNull() ?: 1.0) + 0.5
    val range = (maxW - minW).coerceAtLeast(1.0)

    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Evolución del peso", color = TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${formatKg(values.first())} → ${formatKg(values.last())} kg",
                    color = KynectiaLime,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
            ) {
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
private fun BodyMeasurementHistoryCard(
    entry: BodyMeasurementEntry,
    context: Context,
    onPhotoClick: (String) -> Unit,
    onDeleteClick: () -> Unit
) {
    val chips = buildList {
        entry.body_fat_pct?.let { add("Grasa ${formatKg(it)}%") }
        entry.muscle_mass_kg?.let { add("Músculo ${formatKg(it)}kg") }
        entry.neck_cm?.let { add("Cuello ${it}cm") }
        entry.shoulders_cm?.let { add("Hombros ${it}cm") }
        entry.chest_cm?.let { add("Pecho ${it}cm") }
        entry.waist_cm?.let { add("Cintura ${it}cm") }
        entry.abdomen_cm?.let { add("Abdomen ${it}cm") }
        entry.hips_cm?.let { add("Cadera ${it}cm") }
        entry.left_arm_cm?.let { add("B.Izq ${it}cm") }
        entry.right_arm_cm?.let { add("B.Der ${it}cm") }
        entry.left_thigh_cm?.let { add("M.Izq ${it}cm") }
        entry.right_thigh_cm?.let { add("M.Der ${it}cm") }
        entry.left_calf_cm?.let { add("P.Izq ${it}cm") }
        entry.right_calf_cm?.let { add("P.Der ${it}cm") }
    }
    val photos = listOfNotNull(
        entry.photo_front_url?.let { ApiClient.resolveMediaUrl(context, it)?.let { url -> "Frontal" to url } },
        entry.photo_side_url?.let { ApiClient.resolveMediaUrl(context, it)?.let { url -> "Lat. Izq." to url } },
        entry.photo_side_right_url?.let { ApiClient.resolveMediaUrl(context, it)?.let { url -> "Lat. Der." to url } },
        entry.photo_back_url?.let { ApiClient.resolveMediaUrl(context, it)?.let { url -> "Espalda" to url } }
    )

    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = entry.weight_kg?.let { "${formatKg(it)} kg" } ?: "Medidas corporales",
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = buildString {
                            append(formatIsoDate(entry.measured_at))
                            append(" • ")
                            append(if (entry.source == "ble_scale") "Báscula BLE" else "Manual")
                            if (!entry.scale_name.isNullOrBlank()) append(" (${entry.scale_name})")
                        },
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                IconButton(onClick = onDeleteClick, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar", tint = Color(0xFFFF8A80), modifier = Modifier.size(18.dp))
                }
            }
            if (chips.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chips.forEach { label ->
                        Surface(color = DarkBackground, shape = RoundedCornerShape(999.dp)) {
                            Text(
                                label,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            if (!entry.notes.isNullOrBlank()) {
                Text(entry.notes, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (photos.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.forEach { (label, url) ->
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPhotoClick(url) }
                        ) {
                            AsyncImage(
                                model = url,
                                contentDescription = label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                color = Color(0xAA000000),
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            ) {
                                Text(label, color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseEntryLocalDate(iso: String): LocalDate? {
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

private fun formatShortLocalDate(date: LocalDate): String {
    val month = date.month.getDisplayName(JavaTextStyle.SHORT, Locale("es", "ES"))
    return "${date.dayOfMonth} $month ${date.year}"
}

@Composable
private fun BodyProgressCalendarCard(
    displayedMonth: YearMonth,
    selectedDate: LocalDate?,
    entriesByDate: Map<LocalDate, List<BodyMeasurementEntry>>,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onTodayClick: () -> Unit,
    onClearFilter: () -> Unit,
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
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0x3300E5FF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviousMonth, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Mes anterior", tint = KynectiaLime)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = monthTitle,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (monthRecordDays == 1) "1 día con registros" else "$monthRecordDays días con registros",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
                IconButton(onClick = onNextMonth, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Mes siguiente", tint = KynectiaLime)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onTodayClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0x4400E5FF)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Hoy", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (selectedDate != null) {
                    OutlinedButton(
                        onClick = onClearFilter,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Ver todos", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).background(SuccessGreen, CircleShape))
                    Text("Datos", color = TextSecondary, fontSize = 9.sp)
                    Box(modifier = Modifier.size(6.dp).background(CianTech, CircleShape))
                    Text("Fotos", color = TextSecondary, fontSize = 9.sp)
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                dayLabels.forEach { label ->
                    Text(
                        text = label,
                        color = TextSecondary,
                        fontSize = 11.sp,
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
                                Spacer(modifier = Modifier.weight(1f).height(38.dp))
                            } else {
                                val date = displayedMonth.atDay(dayNum)
                                val dayEntries = entriesByDate[date].orEmpty()
                                val hasEntries = dayEntries.isNotEmpty()
                                val hasPhotos = dayEntries.any {
                                    !it.photo_front_url.isNullOrBlank() ||
                                        !it.photo_side_url.isNullOrBlank() ||
                                        !it.photo_side_right_url.isNullOrBlank() ||
                                        !it.photo_back_url.isNullOrBlank()
                                }
                                val isSelected = selectedDate == date
                                val isToday = date == today

                                val bg = when {
                                    isSelected -> KynectiaLime
                                    hasEntries -> Color(0x2200E676)
                                    else -> DarkBackground
                                }
                                val border = when {
                                    isSelected -> KynectiaLime
                                    isToday -> CianTech
                                    hasEntries -> Color(0x5500E676)
                                    else -> Color(0x18FFFFFF)
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bg)
                                        .border(if (isToday || isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(8.dp))
                                        .clickable { onSelectDate(date) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            color = when {
                                                isSelected -> Blanco
                                                hasEntries -> TextPrimary
                                                else -> TextSecondary
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected || hasEntries || isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (hasEntries) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.padding(top = 1.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .background(if (isSelected) Color.White else SuccessGreen, CircleShape)
                                                )
                                                if (hasPhotos) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(4.dp)
                                                            .background(if (isSelected) Color.White else CianTech, CircleShape)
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
