package com.kynectia.app.ui.common

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.model.AdItem
import com.kynectia.app.data.model.AdsSettingsDto
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AD_TAG = "KynectiaAds"

@Composable
fun GlobalAdOverlayHost() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val sessionManager = remember(context) { SessionManager.getInstance(context) }

    val allowAdFree = subscription.features.allowAdFreeExperience

    var activeAd by remember { mutableStateOf<AdItem?>(null) }
    var activeSettings by remember { mutableStateOf(AdsSettingsDto()) }
    var remainingSeconds by remember { mutableIntStateOf(0) }
    var nextIndex by remember { mutableIntStateOf(0) }

    // Si el plan pasa a ser sin publicidad o cierra sesión, cerrar inmediatamente cualquier anuncio activo.
    LaunchedEffect(allowAdFree) {
        if (allowAdFree || !sessionManager.isLoggedIn) {
            activeAd = null
            remainingSeconds = 0
        }
    }

    // Ciclo de programación y recarga periódica de configuración desde el backend.
    LaunchedEffect(allowAdFree, activeAd == null) {
        if (allowAdFree || activeAd != null) return@LaunchedEffect

        // Comprobar periódicamente si está logueado antes de programar un anuncio.
        while (!sessionManager.isLoggedIn) {
            delay(2000L)
        }

        val payload = withContext(Dispatchers.IO) {
            try {
                ApiClient.getService(context).getActiveAds().data
            } catch (e: Exception) {
                Log.w(AD_TAG, "No se pudieron obtener anuncios activos: ${e.message}")
                null
            }
        }

        val settings = payload?.settings ?: AdsSettingsDto(enabled = false)
        val ads = payload?.ads.orEmpty()
        activeSettings = settings

        if (!settings.enabled || !settings.showOnMobile || ads.isEmpty()) {
            delay(30_000L)
            return@LaunchedEffect
        }

        val waitMs = settings.intervalSeconds.coerceAtLeast(15) * 1000L
        delay(waitMs)

        // Volver a validar sesión y plan justo antes de mostrar el anuncio.
        if (!sessionManager.isLoggedIn || TrainingRepository.userSubscription.value.features.allowAdFreeExperience) {
            return@LaunchedEffect
        }

        // Refrescar para aplicar cambios recientes hechos desde el panel web.
        val fresh = withContext(Dispatchers.IO) {
            try {
                ApiClient.getService(context).getActiveAds().data
            } catch (_: Exception) {
                payload
            }
        }
        val freshSettings = fresh?.settings ?: settings
        val freshAds = fresh?.ads.orEmpty()
        if (!freshSettings.enabled || !freshSettings.showOnMobile || freshAds.isEmpty()) {
            return@LaunchedEffect
        }

        val chosen = freshAds[nextIndex % freshAds.size]
        nextIndex = (nextIndex + 1) % freshAds.size
        activeSettings = freshSettings
        remainingSeconds = freshSettings.minDisplaySeconds.coerceIn(0, 60)
        activeAd = chosen

        withContext(Dispatchers.IO) {
            try {
                ApiClient.getService(context).recordAdImpression(chosen.id)
            } catch (e: Exception) {
                Log.w(AD_TAG, "Error registrando impresión: ${e.message}")
            }
        }
    }

    val shownAd = activeAd ?: return

    // Cuenta regresiva obligatoria antes de permitir cerrar el anuncio.
    LaunchedEffect(shownAd.id) {
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
        }
    }

    val canClose = remainingSeconds <= 0
    val mediaUrl = remember(shownAd.media_url) {
        ApiClient.resolveMediaUrl(context, shownAd.media_url)
    }

    val onOpenDestination: () -> Unit = {
        val url = shownAd.destination_url?.trim().orEmpty()
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    ApiClient.getService(context).recordAdClick(shownAd.id)
                } catch (_: Exception) {}
            }
        }
        if (url.isNotBlank()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.w(AD_TAG, "No se pudo abrir destino del anuncio: ${e.message}")
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (canClose) {
                activeAd = null
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = canClose,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE0040914))
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                shape = RoundedCornerShape(24.dp),
                color = DarkSurface,
                border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.45f)),
                tonalElevation = 12.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Cabecera superior con etiqueta y contador obligatorio
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0A1426))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Campaign,
                                contentDescription = null,
                                tint = CianTech,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "PUBLICIDAD",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp,
                                color = CianTech
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (canClose) SuccessGreen.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(
                                1.dp,
                                if (canClose) SuccessGreen.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (!canClose) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = if (canClose) "Listo para cerrar" else "Espera ${remainingSeconds} s",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (canClose) SuccessGreen else TextSecondary
                                )
                            }
                        }
                    }

                    // Imagen promocional principal
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(Color(0xFF071020))
                            .clickable { onOpenDestination() }
                    ) {
                        if (!mediaUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = mediaUrl,
                                contentDescription = shownAd.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, DarkSurface)
                                    )
                                )
                        )
                    }

                    // Contenido y acciones
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = shownAd.title,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!shownAd.description.isNullOrBlank()) {
                            Text(
                                text = shownAd.description,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = TextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!activeSettings.enabled) {
                            Spacer(Modifier.height(0.dp))
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!shownAd.destination_url.isNullOrBlank()) {
                                Button(
                                    onClick = onOpenDestination,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = KynectiaBlue,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Ver oferta",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    if (canClose) activeAd = null
                                },
                                enabled = canClose,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (canClose) CianTech.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (canClose) TextPrimary else TextSecondary,
                                    disabledContentColor = TextSecondary.copy(alpha = 0.7f)
                                )
                            ) {
                                if (canClose) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = if (canClose) "Cerrar" else "Cerrar en ${remainingSeconds} s",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        Text(
                            text = "Actualiza a un plan sin publicidad para entrenar sin interrupciones.",
                            fontSize = 11.sp,
                            color = TextSecondary.copy(alpha = 0.75f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
