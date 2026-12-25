package com.alex.hubplay.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/**
 * Qué parte de la película tiene ExoPlayer. Con una fuente online que se
 * convierte empieza en [offsetMs] y solo conoce lo ya convertido.
 */
@Immutable
data class VodTimeline(
    val offsetMs:    Long = 0L,
    /** Duración de la película; 0 = la que diga ExoPlayer. */
    val durationMs:  Long = 0L,
    /** Fuera de lo convertido se puede pedir otra conversión desde ahí. */
    val restartable: Boolean = false,
)

/**
 * Posición, duración y saltos en tiempo de película. [ownFile]: un fichero
 * nuestro tal cual, que si no trae índice solo se puede ver seguido (un
 * salto lo devolvía al principio) y para saltar hay que convertirlo.
 */
@Stable
class VodClock(
    private val exo:      Player,
    private val timeline: VodTimeline = VodTimeline(),
    private val ownFile:  Boolean = false,
) {

    /** Salto a algo sin convertir: se enseña ya, aunque el vídeo aún no esté. */
    var pendingMs by mutableStateOf<Long?>(null)
        private set

    val positionMs: Long get() = pendingMs ?: (timeline.offsetMs + exo.currentPosition.coerceAtLeast(0L))

    val bufferedMs: Long
        get() = if (pendingMs != null) 0L else timeline.offsetMs + exo.bufferedPosition.coerceAtLeast(0L)

    val durationMs: Long
        get() = timeline.durationMs.takeIf { it > 0 } ?: exo.duration.takeIf { it > 0 }?.plus(timeline.offsetMs) ?: 0L

    /** Salta [deltaMs] y devuelve el destino. */
    fun seekBy(deltaMs: Long): Long = seekTo(positionMs + deltaMs)

    /** Con un salto pedido no hay nada que parar ni seguir. */
    fun togglePlay() {
        if (pendingMs != null) return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun seekTo(targetMs: Long): Long {
        val target = targetMs.coerceIn(0L, durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        val inPlayer = target - timeline.offsetMs
        val converted = exo.duration.coerceAtLeast(0L)
        val outside = timeline.restartable && (inPlayer < 0 || inPlayer > converted)
        if (outside || ownFile && !exo.isCurrentMediaItemSeekable) {
            pendingMs = target
            exo.pause()
            return target
        }
        if (pendingMs != null) {
            pendingMs = null
            exo.play()
        }
        exo.seekTo(inPlayer.coerceAtLeast(0L))
        return inPlayer.coerceAtLeast(0L) + timeline.offsetMs
    }
}

/**
 * Reloj de lo que suena ([source] = su `startParams`). Varias pulsaciones
 * seguidas fuera de lo convertido piden una sola conversión, la última.
 */
@Composable
internal fun rememberVodClock(
    exo:       Player,
    timeline:  VodTimeline,
    source:    PlayerStartParams?,
    online:    Boolean,
    onRestart: (positionMs: Long) -> Unit,
): VodClock {
    val clock = remember(exo, timeline, source) {
        VodClock(exo, timeline, ownFile = !online && source?.isHls == false)
    }
    val restart by rememberUpdatedState(onRestart)
    val pending = clock.pendingMs
    LaunchedEffect(clock, pending) {
        if (pending == null) return@LaunchedEffect
        delay(RESTART_AFTER_MS)
        restart(pending)
    }
    return clock
}

private const val RESTART_AFTER_MS = 600L
