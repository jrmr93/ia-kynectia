package com.kynectia.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.R
import com.kynectia.app.theme.*

/**
 * Logotipo oficial de KYNECTIA según el manual de identidad de marca.
 * Selecciona automáticamente la variante para tema oscuro o claro.
 */
@Composable
fun KynectiaBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    showText: Boolean = true,
    showTagline: Boolean = false,
    horizontal: Boolean = true
) {
    val logoRes = if (ThemeManager.isDarkTheme) {
        R.drawable.kynectia_logo_dark
    } else {
        R.drawable.kynectia_logo_light
    }

    if (!showText) {
        KynectiaIsotype(size = size, modifier = modifier)
        return
    }

    if (horizontal) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = "Kynectia",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height((size.value * 0.80f).coerceAtLeast(24f).dp)
            )
            if (showTagline) {
                Text(
                    text = "ENTRENA • EVOLUCIONA • CONECTA",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.22f).coerceAtLeast(9f).sp,
                    letterSpacing = 1.sp,
                    color = CianTech
                )
            }
        }
    } else {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = "Kynectia",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height((size.value * 0.72f).coerceAtLeast(30f).dp)
            )
            if (showTagline) {
                Text(
                    text = "ENTRENA • EVOLUCIONA • CONECTA",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.20f).coerceAtLeast(9f).sp,
                    letterSpacing = 1.2.sp,
                    color = CianTech,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Isotipo oficial: K tecnológica estilizada en gradiente Cian -> Azul.
 */
@Composable
fun KynectiaIsotype(
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = R.drawable.kynectia_icon_k),
        contentDescription = "Kynectia",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}
