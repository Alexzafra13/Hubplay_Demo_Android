package com.alex.hubplay.ui.player

import android.util.Log
import com.alex.hubplay.data.OnlineCandidate
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlinePlayResult
import com.alex.hubplay.data.OnlineProgressSink
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.sortCandidates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Reproducir un título online: pide las fuentes a los add-ons del
 * servidor y las prueba en orden (las del idioma de la app primero) hasta
 * que una arranca, como el `OnlinePlayer` de la web:
 *
 *  - `/addons/play` que falla (caída, sin pares, WRONG_LANGUAGE…) →
 *    la siguiente, sin enseñar el error.
 *  - Ninguna funciona y el filtro de idiomas del servidor quitó alguna
 *    (o alguna resultó estar en otro idioma) → se repite con `any_lang`,
 *    avisando de que puede sonar en otro idioma.
 *  - El vídeo falla ya en ExoPlayer → [failover] sigue con la siguiente
 *    desde el punto por el que iba.
 *
 * Con remux, `?start=` abre la conversión en el keyframe anterior y el
 * vídeo empieza en ese segundo del fichero: [offsetSec] lo suma a la
 * posición de ExoPlayer para guardar el progreso en tiempo de película.
 */
internal class OnlinePlayback(
    private val repo:       OnlineRepository,
    val request:            OnlinePlayRequest,
    private val background: CoroutineScope,
) {
    val sink: OnlineProgressSink = repo.progressSink(request.target)

    private var candidates: List<OnlineCandidate> = emptyList()
    private var loaded = false
    private var anyLang = false
    private var droppedLanguage = 0
    private var wrongLanguageSeen = false
    private var found = 0
    private var unreachable: List<String> = emptyList()
    private var index = -1

    /** Lo que hay abierto en el servidor: la conversión, o el torrent en directo. */
    private var session: String? = null

    /** Pista elegida a mano en esta fuente; null = la del idioma de la app. */
    private var chosenAudio: Int? = null

    /** Segundo del fichero en el que empieza lo que reproduce ExoPlayer. */
    var offsetSec: Long = 0L
        private set

    /** Duración del fichero si la dio el servidor; 0 = la de ExoPlayer. */
    var knownDurationSec: Long = 0L
        private set

    sealed interface Outcome {
        data class Play(
            val params:        PlayerStartParams,
            val otherLanguage: Boolean,
            val timeline:      VodTimeline = VodTimeline(),
            val audio:         List<AudioTrackOption> = emptyList(),
            val audioIndex:    Int = 0,
            /** Nombres de las fuentes y cuál suena (menú Opciones). */
            val sources:       List<String> = emptyList(),
            val source:        Int = 0,
        ) : Outcome

        /**
         * [nothingFound]: ningún add-on tiene el título (no es que fallaran todas).
         * [unreachable]: add-ons a los que el servidor no llegó (`failed` de
         * `/addons/streams`: TLS, timeout…); con [nothingFound] suele ser un
         * bloqueo de red del servidor, no que falte el título.
         */
        data class Exhausted(val nothingFound: Boolean, val unreachable: List<String> = emptyList()) : Outcome
    }

    /** Primera fuente que arranque, desde el punto guardado. */
    suspend fun start(onTrying: (index: Int, total: Int) -> Unit): Outcome =
        advance(from = 0, startSec = request.resumeSec, why = null, onTrying = onTrying)

    /** El vídeo falló en ExoPlayer: la siguiente fuente, desde donde iba. */
    suspend fun failover(positionSec: Long, onTrying: (index: Int, total: Int) -> Unit): Outcome =
        advance(from = index + 1, startSec = offsetSec + positionSec, why = WHY_ERROR, onTrying = onTrying)

    /** La misma fuente desde [positionSec] (tiempo de película): un salto a lo no convertido. */
    suspend fun restart(positionSec: Long, onTrying: (index: Int, total: Int) -> Unit): Outcome =
        advance(from = index, startSec = positionSec, why = WHY_SEEK, onTrying = onTrying)

    /** Otra pista de audio de la misma fuente, por donde iba. */
    suspend fun changeAudio(audio: Int, positionSec: Long, onTrying: (index: Int, total: Int) -> Unit): Outcome {
        chosenAudio = audio
        return restart(positionSec, onTrying)
    }

    /** La fuente [source] de la lista, elegida a mano, por donde iba. */
    suspend fun switchTo(source: Int, positionSec: Long, onTrying: (index: Int, total: Int) -> Unit): Outcome {
        chosenAudio = null
        return advance(from = source, startSec = positionSec, why = WHY_MANUAL, onTrying = onTrying)
    }

    private suspend fun advance(
        from:     Int,
        startSec: Long,
        why:      String?,
        onTrying: (Int, Int) -> Unit,
    ): Outcome {
        stopSession()
        if (!loaded) load()
        tryCandidates(from, startSec, why, onTrying)?.let { return it }
        if (anyLang || (droppedLanguage == 0 && !wrongLanguageSeen)) {
            return exhausted()
        }
        // Ninguna en los idiomas elegidos: las de otros, como la web.
        anyLang = true
        load()
        return tryCandidates(0, startSec, WHY_LANGUAGE, onTrying) ?: exhausted()
    }

    private fun exhausted() = Outcome.Exhausted(nothingFound = found == 0, unreachable = unreachable)

    /** Prueba desde [from] hasta que una arranca; null si ninguna. */
    private suspend fun tryCandidates(from: Int, startSec: Long, why: String?, onTrying: (Int, Int) -> Unit): Outcome? {
        var reason = why
        for (i in from until candidates.size) {
            onTrying(i, candidates.size)
            val candidate = candidates[i]
            if (i != index) chosenAudio = null // las pistas de otro fichero son otras
            val result = repo.play(candidate.key, startSec, anyLang, reason, chosenAudio)
            if (result is OnlinePlayResult.Ready) return begin(i, candidate, result, startSec)
            val failed = result as OnlinePlayResult.Failed
            Log.i(TAG, "fuente ${i + 1}/${candidates.size} no va: ${failed.code} ${failed.message}")
            if (failed.wrongLanguage) wrongLanguageSeen = true
            reason = if (failed.wrongLanguage) WHY_LANGUAGE else WHY_DOWN
        }
        return null
    }

    private suspend fun load() {
        val streams = runCatching { repo.streams(request.type, request.streamId, anyLang) }
            .onFailure { Log.w(TAG, "streams ${request.type}/${request.streamId}: ${it.message}") }
            .getOrNull()
        loaded = true
        chosenAudio = null
        candidates = sortCandidates(streams?.candidates.orEmpty(), repo.lang, request.preferBinge)
        droppedLanguage = streams?.droppedLanguage ?: 0
        found = maxOf(found, streams?.found ?: 0)
        streams?.failedAddons?.takeIf { it.isNotEmpty() }?.let {
            unreachable = it
            Log.w(TAG, "el servidor no llega a: ${it.joinToString()}")
        }
    }

    private fun begin(i: Int, candidate: OnlineCandidate, play: OnlinePlayResult.Ready, startSec: Long): Outcome {
        index = i
        session = play.hlsSession ?: candidate.key.takeIf { candidate.torrent && !play.isHls }
        sink.bingeGroup = candidate.bingeGroup
        knownDurationSec = play.durationSec
        // Con conversión el servidor ya empieza en `start`; si no (directo o
        // lista del add-on) salta ExoPlayer. De corrido, desde el principio.
        val exoResume = when {
            play.startSec > 0 -> 0L
            play.sequential   -> 0L
            else              -> startSec
        }
        offsetSec = play.startSec
        return Outcome.Play(
            params        = PlayerStartParams(streamUrl = play.url, resumePosSec = exoResume, isHls = play.isHls),
            otherLanguage = anyLang,
            timeline      = VodTimeline(
                offsetMs    = play.startSec * MS_PER_SECOND,
                durationMs  = play.durationSec * MS_PER_SECOND,
                restartable = play.hlsSession != null && !play.sequential,
            ),
            audio         = TrackOptions.onlineAudio(play.audio),
            audioIndex    = play.audioIndex,
            sources       = candidates.map { it.label },
            source        = i,
        )
    }

    /** Para la conversión (ffmpeg) o suelta el torrent al cambiar de fuente o salir. */
    fun stopSession() {
        val open = session ?: return
        session = null
        background.launch { repo.stopHls(open) }
    }

    /**
     * Al salir habiendo acabado un episodio: "Seguir viendo" pasa al
     * siguiente en 0, con la release que sonaba (la abrirá primero).
     * Devuelve true si lo guardó (entonces no hace falta el guardado final).
     */
    fun saveNextIfFinished(positionSec: Long, durationSec: Long): Boolean {
        val next = request.nextEpisode ?: return false
        if (durationSec <= 0 || positionSec * FINISHED_DEN < durationSec * FINISHED_NUM) return false
        val nextSink = repo.progressSink(
            request.target.copy(
                episodeId    = next.id,
                episodeLabel = episodeCode(next.season, next.episode),
            ),
        )
        nextSink.bingeGroup = sink.bingeGroup
        background.launch {
            runCatching { nextSink.write(positionSec = 0L, durationSec = 0L, completed = false) }
                .onFailure { Log.w(TAG, "siguiente episodio: ${it.message}") }
        }
        return true
    }

    companion object {
        private const val TAG = "OnlinePlayback"
        private const val WHY_ERROR = "error"
        private const val WHY_DOWN = "caida"
        private const val WHY_SEEK = "salto"
        private const val WHY_MANUAL = "manual"
        private const val MS_PER_SECOND = 1_000L
        private const val WHY_LANGUAGE = "idioma"
        private const val FINISHED_NUM = 9
        private const val FINISHED_DEN = 10

        /** "T1 · E2", lo que la web guarda como etiqueta del episodio. */
        fun episodeCode(season: Int, episode: Int): String = "T$season · E$episode"
    }
}
