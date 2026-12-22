package com.kynectia.tv.ui.common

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
import com.kynectia.tv.R
import com.kynectia.tv.theme.*

/**
 * Logotipo oficial de KYNECTIA para Google TV y pantallas grandes.
 * Selecciona automáticamente la variante para tema oscuro o claro.
 */
@Composable
fun TvBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    showText: Boolean = true,
    subtitle: String? = "Tu entrenador en casa",
    horizontal: Boolean = true
) {
    val logoRes = if (TvThemeManager.isDarkTheme) {
        R.drawable.kynectia_logo_dark
    } else {
        R.drawable.kynectia_logo_light
    }

    if (!showText) {
        TvIsotype(size = size, modifier = modifier)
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
                modifier = Modifier.height((size.value * 0.78f).coerceAtLeast(24f).dp)
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontFamily = Exo2,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (size.value * 0.22f).coerceAtLeast(10f).sp,
                    letterSpacing = 1.2.sp,
                    color = CianTech,
                    modifier = Modifier.padding(start = 2.dp)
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
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontFamily = Exo2,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (size.value * 0.22f).coerceAtLeast(11f).sp,
                    letterSpacing = 1.5.sp,
                    color = CianTech,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Isotipo oficial: K estilizada en gradiente Cian -> Azul.
 */
@Composable
fun TvIsotype(
    size: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = R.drawable.kynectia_icon_k),
        contentDescription = "Kynectia",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

/**
 * Franja y Slogan oficial: ENTRENA • EVOLUCIONA • CONECTA
 */
@Composable
fun TvSloganBanner(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "ENTRENA",
            fontFamily = Exo2,
            fontWeight = FontWeight.Black,
            fontSize = 32.sp,
            letterSpacing = 2.sp,
            color = Blanco
        )
        Text(
            text = "EVOLUCIONA",
            fontFamily = Exo2,
            fontWeight = FontWeight.Black,
            fontSize = 32.sp,
            letterSpacing = 2.sp,
            color = Blanco
        )
        Text(
            text = "CONECTA",
            fontFamily = Exo2,
            fontWeight = FontWeight.Black,
            fontSize = 36.sp,
            letterSpacing = 2.sp,
            color = CianTech
        )
    }
}
