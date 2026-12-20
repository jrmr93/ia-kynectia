package com.kynectia.tv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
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

/**
 * Reemplazo orientado de Compose `Dialog(...)` para Android TV.
 * En lugar de abrir una ventana Android externa sin rotación, renderiza el modal
 * dentro del árbol rotado de `MainActivity`.
 */
@Composable
fun TvOrientedDialog(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    content: @Composable () -> Unit
) {
    val controller = LocalTvModalController.current
    val entryId = remember { UUID.randomUUID().toString() }

    if (controller == null) {
        // Respaldo seguro en caso de previews
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xD8040B1A)),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
        return
    }

    SideEffect {
        controller.upsert(
            id = entryId,
            dismissOnClickOutside = dismissOnClickOutside,
            onDismiss = onDismissRequest,
            content = content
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
    controller.entries.forEachIndexed { index, entry ->
        val isTopModal = index == lastIndex
        key(entry.id) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color(0xD8040B1A))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (entry.dismissOnClickOutside) {
                            entry.onDismiss()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .focusGroup()
                        .focusProperties {
                            if (isTopModal) {
                                onExit = { cancelFocusChange() }
                            } else {
                                canFocus = false
                                onEnter = { cancelFocusChange() }
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    entry.content()
                }
            }
        }
    }
}
