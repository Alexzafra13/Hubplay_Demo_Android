package com.alex.hubplay.ui.player

import android.util.Log
import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.HubTvNow
import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.HubplayApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    private val capabilities: suspend () -> String,
    private val language: () -> String = { Locale.getDefault().language },
    private val nanoTime: () -> Long = System::nanoTime,
    private val onChange: (HubTvScreen) -> Unit,
) {
    class Sources(val api: HubplayApi, val hubTv: HubTvRepository, val sessions: StreamSessions)

    private var job: Job? = null
    private var channelId: String? = null
    private var playing: HubTvSlot? = null

    /** Ficheros que el aparato no pudo reproducir en directo. */
    private val noDirect = mutableSetOf<String>()

    private var cues = 0

    /** Intentos seguidos sin señal, y fallos seguidos del programa que toca. */
    private var attempts = 0
    private var strikesOf: Instant? = null
    private var strikes = 0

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

    /**
     * El vídeo falló: se reconecta solo, y si es siempre el mismo programa se
     * da por roto. [undecodable]: el aparato no puede con el fichero tal cual;
     * el siguiente intento lo pide convertido.
     */
    fun onVideoFailed(undecodable: Boolean = false) {
        val id = channelId ?: return
        val failed = playing ?: return
        if (undecodable) noDirect += failed.itemId
        val broken = strike(failed.start)
        stop()
        channelId = id
        if (broken) {
            start(id, settleMs = 0L, finished = null)
        } else {
            job = scope.launch {
                waitForSignal()
                start(id, settleMs = 0L, finished = null)
            }
        }
    }

    /** Ya se ve: lo de antes fue un corte. */
    fun onVideoPlaying() {
        attempts = 0
        strikes = 0
    }

    /** La app deja de verse: ni suena ni gasta servidor. [resume] vuelve a lo que echen entonces. */
    fun pause() {
        val id = channelId ?: return
        stop()
        channelId = id
        onChange(HubTvScreen())
    }

    fun resume() = retry()

    /** Deja el canal y libera en el servidor la conversión en curso. */
    fun stop() {
        job?.cancel()
        channelId = null
        playing?.let { sources.sessions.stopVod(it.itemId) }
        playing = null
    }

    private fun start(id: String, settleMs: Long, finished: Instant?) {
        job?.cancel()
        // Al entrar o zapear, breve y sin música; entre programas, con su corte.
        var cue = if (finished == null) IdentCue(++cues, TUNE_IDENT_MS) else betweenProgrammes()
        onChange(HubTvScreen(ident = cue))
        job = scope.launch {
            delay(settleMs)
            while (!tryRun(id, cue, finished)) {
                waitForSignal()
                cue = IdentCue(++cues, TUNE_IDENT_MS)
            }
        }
    }

    /** false = sin señal. */
    private suspend fun tryRun(id: String, cue: IdentCue, finished: Instant?): Boolean =
        try {
            run(id, cue, finished)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Log.w(TAG, "tune $id: ${e.message}")
            false
        }

    /** Lo dice en pantalla y espera, cada vez un poco más, al siguiente intento. */
    private suspend fun waitForSignal() {
        onChange(HubTvScreen(failed = true))
        delay(RECONNECT_MS[attempts.coerceAtMost(RECONNECT_MS.lastIndex)])
        attempts++
    }

    /** Apunta un fallo del programa que empezó en [start]; true = ya van demasiados seguidos. */
    private fun strike(start: Instant): Boolean {
        if (strikesOf != start) strikes = 0
        strikesOf = start
        return ++strikes >= BROKEN_AFTER
    }

    private fun isBroken(slot: HubTvSlot) = strikesOf == slot.start && strikes >= BROKEN_AFTER

    private fun betweenProgrammes() = IdentCue(++cues, BREAK_IDENT_MS, HubTvTune.Short)

    /** Pone lo que toque; en un hueco espera a su final y vuelve a preguntar. */
    private suspend fun run(id: String, first: IdentCue, finished: Instant?) {
        var cue = first
        var following = finished != null
        while (true) {
            val gap = playNow(id, cue, finished, following) ?: return
            showPremieres(id, gap)
            val left = (gap.gapEndNanos - nanoTime()) / NANOS_PER_MS
            val retrying = gap.program?.isGap == false && gap.program.start == strikesOf && strikes > 0
            // Tras un hueco por avería no viene la cita, sino otro intento.
            val session = gap.next?.takeIf { it.session != null && left >= FULL_TUNE_MS && !retrying }
            if (session != null) {
                // Una cita ("Cine de noche"): los últimos segundos son para
                // presentarla con la sintonía entera.
                delay(left - FULL_TUNE_MS)
                cue = IdentCue(++cues, FULL_TUNE_MS, HubTvTune.Full, session.session)
                onChange(HubTvScreen(program = session, ident = cue))
                delay(FULL_TUNE_MS + GAP_MARGIN_MS)
            } else {
                delay(left + GAP_MARGIN_MS)
                cue = betweenProgrammes()
                onChange(HubTvScreen(ident = cue))
            }
            following = true
        }
    }

    /** Los estrenos se suman al hueco cuando llegan (el servidor puede tardar la primera vez). */
    private suspend fun showPremieres(id: String, gap: HubTvScreen) {
        val left = (gap.gapEndNanos - nanoTime()) / NANOS_PER_MS
        if (left < HubTvGapPlan.MIN_TRAILER_MS) return
        val films = withTimeoutOrNull(left - FULL_TUNE_MS) { sources.hubTv.premieres(id, language()) }
        if (!films.isNullOrEmpty()) onChange(gap.copy(premieres = films))
    }

    /** Pone lo que echan ([following]: viene de lo anterior del canal). Si es un hueco, lo devuelve. */
    private suspend fun playNow(id: String, cue: IdentCue, finished: Instant?, following: Boolean): HubTvScreen? {
        val askedAt = nanoTime()
        val tuned = sources.hubTv.now(id)
        val slot = tuned.now
        // Un fichero que dura algo menos de lo previsto: lo que falta es
        // hueco, no volver a poner su final.
        if (slot.isGap || slot.start == finished || isBroken(slot)) return showGap(tuned, cue)
        // Entrando más tarde, la cita ya ha pasado.
        val opens = slot.session != null && tuned.offsetSec < SESSION_START_S
        val ident = if (opens) cue.copy(minMs = maxOf(cue.minMs, SESSION_IDENT_MS), session = slot.session) else cue
        val screen = HubTvScreen(program = slot, next = tuned.next, ident = ident)
        onChange(screen)
        val stream = resolveOrStrike(slot) ?: return showGap(tuned, cue)
        playing = slot
        // Lo que tardó el servidor en contestar también ha pasado en el canal.
        val at = tuned.offsetSec + (nanoTime() - askedAt) / NANOS_PER_SECOND
        // Encadenando, los segundos de la cortinilla no se comen el principio.
        val from = if (following && at <= FROM_START_S) 0L else at
        onChange(screen.copy(params = stream.copy(resumePosSec = from)))
        return null
    }

    /** El hueco hasta lo siguiente; con el programa roto, hasta darle otra oportunidad. */
    private fun showGap(tuned: HubTvNow, cue: IdentCue): HubTvScreen {
        val slot = tuned.now
        var leftMs = Duration.between(slot.start, slot.end).toMillis() - tuned.offsetSec * MS_PER_SECOND
        if (isBroken(slot)) {
            leftMs = minOf(leftMs, BROKEN_MS)
            strikes = BROKEN_AFTER - 1
        }
        attempts = 0
        val gap = HubTvScreen(
            program     = slot,
            next        = tuned.next,
            promos      = tuned.promos.ifEmpty { listOfNotNull(tuned.next) },
            isGap       = true,
            gapEndNanos = nanoTime() + leftMs * NANOS_PER_MS,
            ident       = cue,
        )
        onChange(gap)
        return gap
    }

    /** null = el servidor no puede con ese fichero (ya van varias). */
    private suspend fun resolveOrStrike(slot: HubTvSlot): PlayerStartParams? =
        try {
            resolve(slot.itemId)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            if (!strike(slot.start)) throw e
            null
        }

    /** Cómo reproducir el fichero, con el audio en el idioma de la app si lo tiene. */
    private suspend fun resolve(itemId: String): PlayerStartParams {
        val lang = language()
        val streams = sources.api.getItem(itemId).data?.mediaStreams.orEmpty()
        val audio = TrackOptions.audioOrdinalFor(streams, lang)
        val info = sources.api.getStreamInfo(itemId, capabilities(), audio.takeIf { it >= 0 }).data
        val direct = itemId !in noDirect && PlaybackMethod.from(info?.method) == PlaybackMethod.DirectPlay
        return PlayerStartParams(
            streamUrl     = if (direct) {
                TrackOptions.directUrl(itemId)
            } else {
                TrackOptions.masterUrl(itemId, audio, burnSub = -1, shared = true)
            },
            resumePosSec  = 0L,
            isHls         = !direct,
            audioLanguage = lang,
        )
    }

    companion object {
        private const val TAG = "HubTvPlayback"
        private const val GAP_MARGIN_MS = 500L
        private const val MS_PER_SECOND = 1_000L
        private const val NANOS_PER_MS = 1_000_000L
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val SESSION_START_S = 60L
        private const val FROM_START_S = 30L
        private val RECONNECT_MS = longArrayOf(3_000L, 5_000L, 10_000L, 20_000L, 30_000L)

        /** Fallos seguidos para dar un programa por roto, y cada cuánto se le da otra oportunidad. */
        private const val BROKEN_AFTER = 3
        private const val BROKEN_MS = 300_000L

        /** Al sintonizar: lo justo para leer el canal (o hasta que haya vídeo). */
        private const val TUNE_IDENT_MS = 1_500L

        /** Entre programas: lo que dura el corte de la sintonía. */
        private const val BREAK_IDENT_MS = 3_300L

        /** Con cita hay que leer su nombre. */
        private const val SESSION_IDENT_MS = 5_000L

        /** La sintonía entera: empieza esto antes de la hora en punto. */
        const val FULL_TUNE_MS = 9_000L
    }
}

enum class HubTvTune { Short, Full }

/** Una cortinilla. [id] nuevo = empieza otra; tapa hasta que haya vídeo y al menos [minMs]. */
@Immutable
data class IdentCue(
    val id:      Int,
    val minMs:   Long,
    val tune:    HubTvTune? = null,
    /** La cita que presenta ("prime"…); null = la del canal. */
    val session: String? = null,
)

/** Lo que enseña un canal de HubPlay TV. */
@Immutable
data class HubTvScreen(
    val program: HubTvSlot? = null,
    val next:    HubTvSlot? = null,
    val params:  PlayerStartParams? = null,
    val ident:   IdentCue? = null,
    val isGap:   Boolean = false,
    /** En un hueco, lo que se anuncia (lo siguiente, lo primero). */
    val promos:  List<HubTvSlot> = emptyList(),
    /** Estrenos de cine para el hueco, si el canal los lleva. */
    val premieres: List<HubTvPremiere> = emptyList(),
    /** Final del hueco en `System.nanoTime` (la hora de la tele puede ir mal). */
    val gapEndNanos: Long = 0L,
    /** Sin señal: se reintenta solo (OK, ya mismo). */
    val failed:  Boolean = false,
) {
    /** Cuándo tiene que haber acabado un tráiler: antes de la presentación, si viene una cita. */
    val trailersEndNanos: Long
        get() = gapEndNanos - if (next?.session != null) HubTvPlayback.FULL_TUNE_MS * NANOS_PER_MS else 0L

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}
