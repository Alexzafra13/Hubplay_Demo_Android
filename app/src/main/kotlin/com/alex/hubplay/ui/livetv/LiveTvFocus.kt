package com.alex.hubplay.ui.livetv

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp

/** Frames que se espera a que una fila recién desplazada exista. */
private const val FOCUS_ATTEMPTS = 6

/**
 * El elemento con foco se queda quieto a [slotPx] del borde y se mueve la
 * lista: el mando siempre está en el mismo sitio de la pantalla.
 *
 * Sin animación: con el foco quieto no aporta y en la Mi TV el
 * desplazamiento animado sobre el vídeo iba a tirones.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class FixedSlotSpec(private val slotPx: Float) : BringIntoViewSpec {
    @Suppress("OVERRIDE_DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> = snap()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - slotPx
}

/** Pide el foco en cuanto el nodo existe (hasta unos pocos frames). */
internal suspend fun requestWhenReady(requester: FocusRequester) {
    repeat(FOCUS_ATTEMPTS) {
        if (runCatching { requester.requestFocus() }.isSuccess) return
        withFrameNanos { }
    }
}

/**
 * Guarda el foco mientras no hay fila a la que dárselo: al cargar y al
 * cambiar una lista por otra. Sin esto el foco se iba al menú lateral, que
 * se abría encima. Si entretanto el usuario se ha ido al menú, no se le
 * quita de las manos.
 */
@Stable
internal class FocusHolder {
    val requester = FocusRequester()
    var open by mutableStateOf(true)
        private set
    private var held = false
    private var left = false

    fun onFocus(focused: Boolean) {
        if (!focused && held) left = true
        held = focused
    }

    fun hold() {
        open = true
        left = false
        runCatching { requester.requestFocus() }
    }

    suspend fun handOver(request: suspend () -> Unit) {
        if (!left) request()
        open = false
    }
}

@Composable
internal fun FocusHolderNode(holder: FocusHolder) {
    Box(
        Modifier
            .size(1.dp)
            .focusRequester(holder.requester)
            .onFocusChanged { holder.onFocus(it.isFocused) }
            .focusProperties { canFocus = holder.open }
            .focusable(),
    )
    LaunchedEffect(holder) { if (holder.open) requestWhenReady(holder.requester) }
}
