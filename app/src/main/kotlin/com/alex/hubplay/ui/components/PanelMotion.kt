package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Cuánto ha entrado un panel. [leaving]: ya está cerrado y solo se va; ni foco ni Atrás son suyos. */
internal class PanelMotion(val shown: () -> Float, val leaving: Boolean)

internal val LocalPanelMotion = compositionLocalOf { PanelMotion(shown = { 1f }, leaving = false) }

/**
 * Hace entrar y salir por la derecha el [SidePanel] de [content]. Con [open]
 * a null el panel sigue pintado, con lo último que enseñaba, hasta que sale.
 */
@Composable
internal fun <T : Any> PanelTransition(open: T?, content: @Composable (T) -> Unit) {
    val progress = remember { Animatable(0f) }
    var last by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        if (open != null) {
            last = open
            progress.animateTo(1f, tween(ENTER_MS, easing = LinearOutSlowInEasing))
        } else {
            progress.animateTo(0f, tween(EXIT_MS, easing = FastOutLinearInEasing))
            last = null
        }
    }
    val value = open ?: last ?: return
    val motion = remember(open == null) { PanelMotion(shown = { progress.value }, leaving = open == null) }
    CompositionLocalProvider(LocalPanelMotion provides motion) { content(value) }
}

private const val ENTER_MS = 280
private const val EXIT_MS = 200
