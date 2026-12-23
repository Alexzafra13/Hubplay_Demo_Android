package com.alex.hubplay.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/**
 * El corte de un programa de HubPlay TV al acabar su franja, que en una
 * película es al poco de empezar los créditos: imagen y sonido se van
 * juntos y se pasa a lo siguiente. Por la posición del vídeo y no por la
 * hora, para que caiga siempre en el mismo sitio de la película.
 */
@Composable
internal fun HubTvCut(screen: HubTvScreen?, player: Player, onCut: () -> Unit) {
    val params = screen?.params ?: return
    val lengthMs = screen.program?.lengthMs ?: return
    val cut by rememberUpdatedState(onCut)
    val fade = remember(params) { Animatable(0f) }
    DisposableEffect(params) {
        onDispose { player.volume = 1f }
    }
    LaunchedEffect(params) {
        do {
            delay(POLL_MS)
        } while (lengthMs - player.currentPosition > FADE_MS)
        fade.animateTo(1f, tween(FADE_MS)) { player.volume = 1f - value }
        // Parado antes de devolverle el volumen: si no, se oía un golpe.
        player.pause()
        cut()
    }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = fade.value) })
}

private const val POLL_MS = 250L
private const val FADE_MS = 1_500
