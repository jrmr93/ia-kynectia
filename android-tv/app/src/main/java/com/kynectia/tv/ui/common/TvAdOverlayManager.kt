package com.kynectia.tv.ui.common

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.TvAdItem
import com.kynectia.tv.data.TvAdsSettingsDto
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvLocalMediaCache
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TV_AD_TAG = "KynectiaTvAds"

@Composable
fun TvAdOverlayHost(
    uiState: TvUiState,
    isUserDeactivated: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()

    val allowAdFree = subscription.features.allowAdFreeExperience
    val isEligibleScreen = uiState !is TvUiState.Loading &&
        uiState !is TvUiState.Pairing &&
        uiState !is TvUiState.Error &&
        !isUserDeactivated &&
        !isLocalOnly

    var activeAd by remember { mutableStateOf<TvAdItem?>(null) }
    var nextIndex by remember { mutableIntStateOf(0) }
    var remainingSeconds by remember { mutableIntStateOf(0) }

    // Si cambia el plan a sin publicidad o sale de una sesión elegible, cerrar inmediatamente.
    LaunchedEffect(allowAdFree, isEligibleScreen) {
        if (allowAdFree || !isEligibleScreen) {
            activeAd = null
            remainingSeconds = 0
        }
    }

    // Ciclo de programación de anuncios desde el servidor.
    LaunchedEffect(allowAdFree, isEligibleScreen, activeAd == null) {
        if (allowAdFree || !isEligibleScreen || activeAd != null) return@LaunchedEffect

        val payload = withContext(Dispatchers.IO) {
            try {
                TvApiClient.getService().getActiveAds().data
            } catch (e: Exception) {
                Log.w(TV_AD_TAG, "No se pudieron obtener anuncios activos en TV: ${e.message}")
                null
            }
        }

        val settings = payload?.settings ?: TvAdsSettingsDto(enabled = false)
        val ads = payload?.ads.orEmpty()

        if (!settings.enabled || !settings.showOnTv || ads.isEmpty()) {
            delay(30_000L)
            return@LaunchedEffect
        }

        val waitMs = settings.intervalSeconds.coerceAtLeast(15) * 1000L
        delay(waitMs)

        // Validar plan actual antes de mostrar.
        if (TvTrainingRepository.userSubscription.value.features.allowAdFreeExperience) {
            return@LaunchedEffect
        }

        // Reconsultar para aplicar cambios recientes hechos desde el panel web.
        val fresh = withContext(Dispatchers.IO) {
            try {
                TvApiClient.getService().getActiveAds().data
            } catch (_: Exception) {
                payload
            }
        }
        val freshSettings = fresh?.settings ?: settings
        val freshAds = fresh?.ads.orEmpty()
        if (!freshSettings.enabled || !freshSettings.showOnTv || freshAds.isEmpty()) {
            return@LaunchedEffect
        }

        val chosen = freshAds[nextIndex % freshAds.size]
        nextIndex = (nextIndex + 1) % freshAds.size
        remainingSeconds = freshSettings.minDisplaySeconds.coerceIn(0, 60)
        activeAd = chosen

        withContext(Dispatchers.IO) {
            try {
                TvApiClient.getService().recordAdImpression(chosen.id)
            } catch (e: Exception) {
                Log.w(TV_AD_TAG, "Error registrando impresión TV: ${e.message}")
            }
        }
    }

    val shownAd = activeAd ?: return
    val canClose = remainingSeconds <= 0
    val closeFocus = remember(shownAd.id) { FocusRequester() }
    var closeFocused by remember { mutableStateOf(false) }
    var ctaFocused by remember { mutableStateOf(false) }

    LaunchedEffect(shownAd.id) {
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
        }
    }

    // Enfocar automáticamente el botón Cerrar en cuanto finaliza el tiempo mínimo obligatorio.
    LaunchedEffect(shownAd.id, canClose) {
        if (canClose) {
            for (attempt in 1..6) {
                delay(if (attempt == 1) 80L else 100L)
                if (closeFocus.safeRequestFocus()) break
            }
        }
    }

    val imageUrl = remember(shownAd.media_url) {
        shownAd.media_url.takeIf { it.isNotBlank() }?.let { raw ->
            TvLocalMediaCache.getLocalUri(raw) ?: TvApiClient.resolveRemoteMediaUrl(raw)
        }
    }

    TvOrientedDialog(
        onDismissRequest = {
            if (canClose) {
                activeAd = null
            }
        },
        dismissOnClickOutside = false
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = DarkSurface,
            border = BorderStroke(2.dp, CianTech.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Cabecera
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A1426))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Campaign,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "PUBLICIDAD",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp,
                            color = CianTech
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (canClose) SuccessGreen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            if (canClose) SuccessGreen.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.2f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!canClose) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = if (canClose) "Pulsa OK o Atrás para cerrar" else "Cierre en ${remainingSeconds} s",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (canClose) SuccessGreen else TextSecondary
                            )
                        }
                    }
                }

                // Portada
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(Color(0xFF071020))
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = shownAd.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, DarkSurface))
                            )
                    )
                }

                // Información y botones D-Pad
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = shownAd.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!shownAd.description.isNullOrBlank()) {
                        Text(
                            text = shownAd.description,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = TextSecondary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!shownAd.destination_url.isNullOrBlank()) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            try {
                                                TvApiClient.getService().recordAdClick(shownAd.id)
                                            } catch (_: Exception) {}
                                        }
                                    }
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(shownAd.destination_url)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {}
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .onFocusChanged { ctaFocused = it.isFocused },
                                shape = RoundedCornerShape(12.dp),
                                border = if (ctaFocused) BorderStroke(2.dp, Color.White) else null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (ctaFocused) CianTech else KynectiaBlue,
                                    contentColor = if (ctaFocused) DarkBackground else Color.White
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Ver más",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (canClose) activeAd = null
                            },
                            enabled = canClose,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .focusRequester(closeFocus)
                                .onFocusChanged { closeFocused = it.isFocused },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                if (closeFocused) 2.5.dp else 1.dp,
                                when {
                                    closeFocused -> Color.White
                                    canClose -> CianTech.copy(alpha = 0.7f)
                                    else -> Color.White.copy(alpha = 0.16f)
                                }
                            ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (closeFocused) CianTech else Color(0xFF16243D),
                                contentColor = if (closeFocused) DarkBackground else TextPrimary,
                                disabledContainerColor = Color(0xFF111B2E),
                                disabledContentColor = TextSecondary.copy(alpha = 0.75f)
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
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = "Actualiza a un plan sin publicidad para entrenar sin interrupciones.",
                        fontSize = 11.sp,
                        color = TextSecondary.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}
