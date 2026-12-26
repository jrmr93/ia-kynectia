package com.kynectia.tv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.kynectia.tv.theme.CianTech
import com.kynectia.tv.theme.DarkBackground
import com.kynectia.tv.ui.TvDisplayOrientation
import java.util.UUID

/**
 * Orientación actual de la pantalla TV propagada por CompositionLocal para que
 * cualquier pantalla, barra o panel modal adapte su diseño (horizontal o vertical).
 */
val LocalTvOrientation = compositionLocalOf { TvDisplayOrientation.HORIZONTAL }

internal class TvModalEntry(
    val id: String,
    var dismissOnClickOutside: Boolean,
    var onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var content by mutableStateOf(content)
}

/**
 * Controlador de paneles modales en-ventana que viven DENTRO del contenedor rotado
 * de MainActivity, garantizando que todos los diálogos (Historial, Música, Instrucciones,
 * Confirmaciones, Alertas) roten junto con la TV y mantengan el remapeo D-Pad y botón Atrás.
 */
class TvModalOverlayController {
    internal val entries = mutableStateListOf<TvModalEntry>()

    val hasOpenModals: Boolean
        get() = entries.isNotEmpty()

    internal fun upsert(
        id: String,
        dismissOnClickOutside: Boolean,
        onDismiss: () -> Unit,
        content: @Composable () -> Unit
    ) {
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null) {
            existing.dismissOnClickOutside = dismissOnClickOutside
            existing.onDismiss = onDismiss
            existing.content = content
        } else {
            entries.add(
                TvModalEntry(
                    id = id,
                    dismissOnClickOutside = dismissOnClickOutside,
                    onDismiss = onDismiss,
                    content = content
                )
            )
        }
    }

    internal fun remove(id: String) {
        entries.removeAll { it.id == id }
    }

    fun dismissTop(): Boolean {
        val top = entries.lastOrNull() ?: return false
        top.onDismiss()
        return true
    }
}

val LocalTvModalController = staticCompositionLocalOf<TvModalOverlayController?> { null }

@Composable
private fun TvModalBrandHeader(modifier: Modifier = Modifier) {
    val orientation = LocalTvOrientation.current
    val isVertical = orientation == TvDisplayOrientation.VERTICAL_90 || orientation == TvDisplayOrientation.VERTICAL_270
    Surface(
        color = DarkBackground,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (isVertical) 16.dp else 28.dp,
                        end = if (isVertical) 16.dp else 28.dp,
                        top = if (isVertical) 14.dp else 18.dp,
                        bottom = if (isVertical) 10.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                TvBrandLogo(
                    size = if (isVertical) 34.dp else 42.dp,
                    showText = true,
                    subtitle = if (isVertical) "SALA VERTICAL" else "ENTRENADOR TV"
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CianTech.copy(alpha = 0.25f))
            )
        }
    }
}

/**
 * Reemplazo orientado de Compose `Dialog(...)` para Android TV.
 * Ocupa pantalla completa dentro del árbol rotado de `MainActivity` y muestra
 * exactamente el mismo logo de cabecera que la pantalla principal en todos los modales.
 */
@Composable
fun TvOrientedDialog(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    showBrandLogo: Boolean = true,
    content: @Composable () -> Unit
) {
    val controller = LocalTvModalController.current
    val entryId = remember { UUID.randomUUID().toString() }

    val wrappedContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showBrandLogo) TvModalBrandHeader()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }

    if (controller == null) {
        wrappedContent()
        return
    }

    SideEffect {
        controller.upsert(
            id = entryId,
            dismissOnClickOutside = dismissOnClickOutside,
            onDismiss = onDismissRequest,
            content = wrappedContent
        )
    }

    DisposableEffect(controller, entryId) {
        onDispose {
            controller.remove(entryId)
        }
    }
}

/**
 * Host visual que dibuja todos los modales activos dentro del contenedor rotado de MainActivity.
 */
@Composable
fun TvModalOverlayHost(
    controller: TvModalOverlayController,
    modifier: Modifier = Modifier
) {
    val lastIndex = controller.entries.lastIndex
    val focusManager = LocalFocusManager.current
    LaunchedEffect(lastIndex) {
        if (lastIndex >= 0) {
            focusManager.clearFocus(force = true)
        }
    }
    controller.entries.forEachIndexed { index, entry ->
        val isTopModal = index == lastIndex
        key(entry.id) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color(0xD8040B1A))
                    .pointerInput(entry.id, entry.dismissOnClickOutside) {
                        detectTapGestures {
                            if (entry.dismissOnClickOutside) {
                                entry.onDismiss()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusGroup()
                        .focusProperties {
                            if (!isTopModal) {
                                canFocus = false
                            }
                        }
                        .pointerInput(entry.id) {
                            detectTapGestures { /* absorbe toques sin robar foco D-Pad */ }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    entry.content()
                }
            }
        }
    }
}
