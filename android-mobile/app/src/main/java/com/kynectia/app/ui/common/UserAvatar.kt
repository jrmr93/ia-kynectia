package com.kynectia.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.theme.AzulElectrico
import com.kynectia.app.theme.CianTech
import com.kynectia.app.theme.KynectiaLime

/**
 * Avatar circular profesional del usuario con borde de marca Kynectia.
 * Muestra la foto real (Google / servidor) y, si no está disponible, sus iniciales.
 */
@Composable
fun UserAvatar(
    avatarUrl: String?,
    fullName: String?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    borderWidth: Dp = 1.8.dp
) {
    val context = LocalContext.current
    val resolvedUrl = remember(avatarUrl) {
        if (avatarUrl.isNullOrBlank()) null else ApiClient.resolveMediaUrl(context, avatarUrl)
    }
    var imageFailed by remember(resolvedUrl) { mutableStateOf(false) }

    val initials = remember(fullName) {
        val parts = (fullName ?: "Atleta").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "KY"
        }
    }

    val ringBrush = remember {
        Brush.linearGradient(colors = listOf(CianTech, AzulElectrico, KynectiaLime))
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF0E233A))
            .border(borderWidth, ringBrush, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!resolvedUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = resolvedUrl,
                contentDescription = fullName ?: "Foto de usuario",
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = initials,
                color = CianTech,
                fontSize = (size.value * 0.36f).coerceAtLeast(10f).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
