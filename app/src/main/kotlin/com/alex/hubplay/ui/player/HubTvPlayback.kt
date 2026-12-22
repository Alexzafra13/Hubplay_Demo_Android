package com.alex.hubplay.ui.player

import android.util.Log
import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.HubTvNow
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.HubplayApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Lleva un canal de HubPlay TV en el reproductor: pregunta al servidor qué
 * echan y por qué segundo va, arranca ese fichero desde ahí y, al acabar,
 * vuelve a preguntar. En los huecos entre programas no hay vídeo
 * ([HubTvScreen.params] null) hasta la hora de lo siguiente. No guarda
 * progreso: ver un canal no marca nada como visto.
 */
class HubTvPlayback(
    private val sources:  Sources,
    private val scope:    CoroutineScope,
    /** Capacidades del aparato para la decisión de `/info`. */
    private val capabilities: () -> String,
    private val language: () -> String = { Locale.getDefault().language },
    private val nanoTime: () -> Long = System::nanoTime,
    private val onChange: (HubTvScreen) -> Unit,
) {
    class Sources(val api: HubplayApi, val hubTv: HubTvRepository, val sessions: StreamSessions)

    private var job: Job? = null
    private var channelId: String? = null
    private var playing: HubTvSlot? = null

    /** Sintoniza [id]. [settleMs]: al zapear rápido, los canales de paso no llegan a pedirse. */
    fun tune(id: String, settleMs: Long = 0L) {
        stop()
        channelId = id
        start(id, settleMs, finished = null)
    }

    /** Acabó el programa: lo siguiente. */
    fun onFinished() {
        val id = channelId ?: return
        val done = playing ?: return
        stop()
        channelId = id
        start(id, settleMs = 0L, finished = done.start)
    }

    fun retry() {
        channelId?.let { start(it, settleMs = 0L, finished = null) }
    }

    /** Deja el canal y libera en el servidor la conversión en curso. */
    fun stop() {
        job?.cancel()
        channelId = null
        playing?.let { sources.sessions.stopVod(it.itemId) }
        playing = null
    }

    private fun start(id: String, settleMs: Long, finished: Instant?) {
        job?.cancel()
        onChange(HubTvScreen())
        job = scope.launch {
            delay(settleMs)
            try {
                while (true) {
                    val gapMs = playNow(id, finished) ?: break
                    delay(gapMs + GAP_MARGIN_MS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Log.w(TAG, "tune $id: ${e.message}")
                onChange(HubTvScreen(failed = true))
            }
        }
    }

    /** Pone lo que echan. Si es un hueco, devuelve cuánto le queda (ms). */
    private suspend fun playNow(id: String, finished: Instant?): Long? {
        val askedAt = nanoTime()
        val tuned = sources.hubTv.now(id)
        val slot = tuned.now
        // Un fichero que dura algo menos de lo previsto: lo que falta es
        // hueco, no volver a poner su final.
        if (slot.isGap || slot.start == finished) {
            onChange(HubTvScreen(program = slot, next = tuned.next, isGap = true))
            return Duration.between(slot.start, slot.end).toMillis() - tuned.offsetSec * MS_PER_SECOND
        }
        onChange(HubTvScreen(program = slot, next = tuned.next))
        val stream = resolve(slot.itemId)
        playing = slot
        // Lo que tardó el servidor en contestar también ha pasado en el canal.
        val waited = (nanoTime() - askedAt) / NANOS_PER_SECOND
        onChange(tuned.toScreen(stream.copy(resumePosSec = tuned.offsetSec + waited)))
        return null
    }

    /** Cómo reproducir el fichero, con el audio en el idioma de la app si lo tiene. */
    private suspend fun resolve(itemId: String): PlayerStartParams {
        val lang = language()
        val streams = sources.api.getItem(itemId).data?.mediaStreams.orEmpty()
        val audio = TrackOptions.audioOrdinalFor(streams, lang)
        val info = sources.api.getStreamInfo(itemId, capabilities(), audio.takeIf { it >= 0 }).data
        val direct = info?.method == "direct_play"
        return PlayerStartParams(
            streamUrl     = if (direct) "/api/v1/stream/$itemId/direct" else TrackOptions.masterUrl(itemId, audio, burnSub = -1),
            resumePosSec  = 0L,
            isHls         = !direct,
            audioLanguage = lang,
        )
    }

    private fun HubTvNow.toScreen(params: PlayerStartParams) =
        HubTvScreen(program = now, next = next, params = params)

    private companion object {
        const val TAG = "HubTvPlayback"
        const val GAP_MARGIN_MS = 500L
        const val MS_PER_SECOND = 1_000L
        const val NANOS_PER_SECOND = 1_000_000_000L
    }
}

/** Lo que enseña un canal de HubPlay TV. Todo vacío = sintonizando. */
@Immutable
data class HubTvScreen(
    val program: HubTvSlot? = null,
    val next:    HubTvSlot? = null,
    val params:  PlayerStartParams? = null,
    val isGap:   Boolean = false,
    /** No se pudo sintonizar (OK reintenta). */
    val failed:  Boolean = false,
)
