package com.kynectia.tv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.theme.CianTech
import com.kynectia.tv.theme.DarkSurface

/**
 * Avatar circular profesional del usuario para Android TV, con indicador de estado en vivo
 * en la esquina inferior derecha y respaldo automático con iniciales.
 */
@Composable
fun TvUserAvatar(
    avatarUrl: String?,
    name: String?,
    statusColor: Color,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val resolvedUrl = remember(avatarUrl) {
        if (avatarUrl.isNullOrBlank()) null else TvApiClient.resolveMediaUrl(avatarUrl)
    }
    var imageFailed by remember(resolvedUrl) { mutableStateOf(false) }

    val initials = remember(name) {
        val clean = (name ?: "Atleta")
            .replace(Regex("^Local\\s*\\(|\\)$"), "")
            .trim()
        val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "KY"
        }
    }

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color(0xFF0E233A))
                .border(1.5.dp, statusColor.copy(alpha = 0.8f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (!resolvedUrl.isNullOrBlank() && !imageFailed) {
                AsyncImage(
                    model = resolvedUrl,
                    contentDescription = name ?: "Foto de perfil",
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
                    fontSize = (size.value * 0.36f).coerceAtLeast(9f).sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        // Indicador de estado de conexión (en línea / offline / local)
        val dotSize = (size.value * 0.30f).coerceIn(7f, 10f).dp
        Box(
            modifier = Modifier
                .size(dotSize)
                .align(Alignment.BottomEnd)
                .offset(x = 1.dp, y = 1.dp)
                .clip(CircleShape)
                .background(statusColor)
                .border(1.2.dp, DarkSurface, CircleShape)
        )
    }
}
