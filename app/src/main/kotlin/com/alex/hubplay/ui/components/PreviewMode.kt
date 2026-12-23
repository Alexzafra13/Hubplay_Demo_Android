package com.alex.hubplay.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay

// ─── Vista previa ───────────────────────────────────────────────────────────

/** Modo vista previa: si está activo y qué hacer con cada tecla. */
internal class PreviewMode(
    val active: Boolean,
    val onKey:  (KeyEvent) -> Boolean,
)

/**
 * Con [eligible] (tráiler revelado, página arriba, sin diálogo) y
 * [PREVIEW_IDLE_MS] sin pulsar nada, `active` pasa a true. Cualquier tecla
 * reinicia el contador; si estábamos en vista previa, esa primera tecla se
 * consume (solo "despierta" la ficha), también Atrás: no sale de la ficha.
 */
@Composable
internal fun rememberPreviewMode(eligible: Boolean): PreviewMode {
    var inputTick by remember { mutableIntStateOf(0) }
    var idle      by remember { mutableStateOf(false) }
    LaunchedEffect(eligible, inputTick) {
        idle = false
        if (!eligible) return@LaunchedEffect
        delay(PREVIEW_IDLE_MS)
        idle = true
    }
    val active      = idle && eligible
    val activeState = rememberUpdatedState(active)
    val onKey: (KeyEvent) -> Boolean = remember {
        var swallowBackUp = false
        fun(event: KeyEvent): Boolean {
            // Atrás también solo despierta la ficha (antes salía de ella):
            // se traga su KeyDown y su KeyUp, que es el que dispara el back.
            if (event.type == KeyEventType.KeyUp) {
                val swallow = swallowBackUp && event.key == Key.Back
                if (swallow) swallowBackUp = false
                return swallow
            }
            if (event.type != KeyEventType.KeyDown) return false
            val wasActive = activeState.value
            inputTick++
            if (wasActive && event.key == Key.Back) swallowBackUp = true
            return wasActive
        }
    }
    return PreviewMode(active = active, onKey = onKey)
}

/** Vista previa: espera sin tocar el mando. */
private const val PREVIEW_IDLE_MS = 5_000L
