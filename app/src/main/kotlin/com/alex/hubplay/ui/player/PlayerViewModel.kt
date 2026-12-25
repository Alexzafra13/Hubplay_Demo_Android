package com.alex.hubplay.ui.player

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.data.ProgressReporter
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.StreamInfoDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * Decide cómo reproducir lo que se ha abierto (título propio, de un amigo,
 * online o canal) y lleva las películas: pistas, calidad, progreso y paso
 * al siguiente episodio. Lo de los canales está en [LivePlayback] ([live]).
 */
class PlayerViewModel(
    private val deps:    PlayerDeps,
    private val request: PlayerRequest,
) : ViewModel() {

    private val api: HubplayApi get() = deps.api

    private val _ui = MutableStateFlow(PlayerUiState(itemId = request.itemId))
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    /** Canales de TV: sintonizar, zapear, favoritos. */
    val live = LivePlayback(deps, request, viewModelScope, _ui)

    /**
     * Reports playback position back to the server every ~10s, on pause,
     * and on dispose. Constructed lazily after [resolve] decides whether
     * the id is a VOD item (reporter enabled) or a live channel (left
     * null — live streams have no concept of progress). Escribe en el
     * scope de la app: el guardado final al salir del reproductor se
     * lanza justo cuando este ViewModel se destruye y en `viewModelScope`
     * se cancelaba antes de llegar al servidor.
     */
    private var progressReporter: ProgressReporter? = null

    /** Título online (add-ons del servidor): fuentes, salto entre ellas y progreso. */
    private var online: OnlinePlayback? = null

    /** Título propio que no vale tal cual (no se abre, o no deja saltar): el resto, por HLS. */
    private var notDirect: String? = null

    /** Paso a otra fuente tras un fallo de ExoPlayer (uno a la vez). */
    private var failoverJob: Job? = null

    /** Carga del manifiesto de miniaturas del item en curso (se cancela al cambiar de item). */
    private var trickplayJob: Job? = null

    private fun loadTrickplay(targetItemId: String) {
        trickplayJob?.cancel()
        _ui.update { it.copy(trickplay = null) }
        trickplayJob = viewModelScope.launch {
            val found = api.awaitTrickplay(targetItemId) ?: return@launch
            _ui.update { it.copy(trickplay = found) }
        }
    }

    init {
        viewModelScope.launch {
            val peerId = request.peerId
            val onlineToken = request.onlineToken
            when {
                onlineToken != null -> resolveOnline(onlineToken)
                peerId != null -> resolvePeer(peerId, request.itemId, request.resumePosSec)
                // La navegación ya sabe que es un canal: directo al stream,
                // sin las dos peticiones (`/items` + `/info`) que daban 404.
                request.live   -> live.start(request.itemId, title = null)
                else           -> resolve(request.itemId, request.resumePosSec)
            }
        }
    }

    override fun onCleared() {
        val state = _ui.value
        if (state.mode == PlayerMode.Vod && request.peerId == null && online == null) deps.sessions.stopVod(state.itemId)
        online?.stopSession()
        live.release()
    }

    /**
     * Título online: el reproductor prueba las fuentes de los add-ons hasta
     * que una arranca ([OnlinePlayback]). Sin subtítulos aparte, trickplay
     * ni capítulos (las fuentes no los dan); el progreso va a
     * `/me/online/progress`.
     */
    private suspend fun resolveOnline(token: String) {
        val req = deps.online.staged(token)
        if (req == null) {
            _ui.update { it.copy(error = "No se pudo abrir este título. Vuelve a la ficha e inténtalo de nuevo.") }
            return
        }
        _ui.update {
            it.copy(
                title       = req.target.title,
                subtitle    = req.subtitle,
                backdropUrl = req.backdropUrl,
                mode        = PlayerMode.Unknown,
            )
        }
        val playback = OnlinePlayback(deps.online, req, deps.backgroundScope)
        online = playback
        progressReporter = ProgressReporter(playback.sink, deps.backgroundScope)
        applyOnline(playback.start(::onTryingSource))
    }

    private fun onTryingSource(index: Int, total: Int) {
        val note = if (index == 0) "Buscando una fuente…" else "Probando otra fuente (${index + 1} de $total)…"
        _ui.update { it.copy(statusNote = note) }
    }

    private fun applyOnline(outcome: OnlinePlayback.Outcome) {
        when (outcome) {
            is OnlinePlayback.Outcome.Play -> _ui.update {
                it.copy(
                    mode         = PlayerMode.Vod,
                    startParams  = outcome.params,
                    streamMethod = PlaybackMethod.DirectPlay.takeIf { !outcome.params.isHls },
                    timeline     = outcome.timeline,
                    audioTracks  = outcome.audio,
                    selectedAudio      = outcome.audioIndex,
                    directAudioOrdinal = outcome.audioIndex.takeIf { !outcome.params.isHls && outcome.audio.isNotEmpty() },
                    sources      = outcome.sources,
                    source       = outcome.source,
                    statusNote   = if (outcome.otherLanguage) "Sin fuentes en tu idioma: puede sonar en otro." else null,
                    error        = null,
                )
            }
            is OnlinePlayback.Outcome.Exhausted -> _ui.update {
                it.copy(
                    statusNote = null,
                    error      = if (outcome.nothingFound && outcome.unreachable.isNotEmpty()) {
                        // Torrentio y compañía tras Cloudflare: en España los
                        // bloqueos por el fútbol cortan el TLS desde el servidor.
                        "El servidor no puede conectar con ${outcome.unreachable.joinToString()}. " +
                            "Puede ser un bloqueo de red (p. ej. durante el fútbol): prueba más tarde o con VPN en el servidor."
                    } else if (outcome.nothingFound) {
                        "Ninguna fuente tiene este título ahora mismo."
                    } else {
                        "Ninguna fuente ha funcionado. Prueba dentro de un rato."
                    },
                )
            }
        }
    }

    /** ExoPlayer no pudo con la fuente online en curso: la siguiente, desde donde iba. */
    fun onOnlinePlayerError(positionMs: Long) {
        val playback = online ?: return
        if (failoverJob?.isActive == true) return
        failoverJob = viewModelScope.launch {
            applyOnline(playback.failover(positionMs / MS_PER_SECOND, ::onTryingSource))
        }
    }

    /** Salto a un punto que ExoPlayer no tiene ([positionMs], tiempo de película). */
    fun restartAt(positionMs: Long) {
        val positionSec = positionMs / MS_PER_SECOND
        if (online != null) changeOnline { it.restart(positionSec, ::onTryingAnother) } else convertFrom(positionSec)
    }

    /**
     * El fichero no trae índice y no se puede saltar en él (reanudar empezaba
     * en 0:00 y eso se guardaba encima de por dónde ibas): sigue por HLS desde
     * [positionSec]. Hasta que arranca no hay `startParams`, así que se ve la
     * pantalla de carga y no se guarda nada.
     */
    fun convertFrom(positionSec: Long) {
        val state = _ui.value
        if (state.mode != PlayerMode.Vod || state.startParams?.isHls != false) return
        Log.i(TAG, "${state.itemId} is not seekable, HLS from ${positionSec}s")
        notDirect = state.itemId
        _ui.update { it.copy(startParams = null) }
        restartVod(positionSec, audio = state.selectedAudio, burnSub = -1)
    }

    /** Otra fuente de la lista (Opciones › Fuente), desde donde va ExoPlayer. */
    fun selectSource(index: Int, positionMs: Long) {
        val position = onlinePosition(positionMs)
        changeOnline { it.switchTo(index, position, ::onTryingSource) }
    }

    /** Un salto o un cambio de audio no avisa mientras siga la misma fuente. */
    private fun onTryingAnother(index: Int, total: Int) {
        if (index != _ui.value.source) onTryingSource(index, total)
    }

    /** Lo pedido por el usuario manda sobre lo que se estuviera probando. */
    private fun changeOnline(change: suspend (OnlinePlayback) -> OnlinePlayback.Outcome) {
        val playback = online ?: return
        failoverJob?.cancel()
        failoverJob = viewModelScope.launch { applyOnline(change(playback)) }
    }

    /** La fuente que suena ya arrancó: fuera el aviso de "probando". */
    fun onOnlinePlaybackStarted() {
        if (online != null && _ui.value.statusNote?.endsWith("…") == true) _ui.update { it.copy(statusNote = null) }
    }

    val isOnline: Boolean get() = request.onlineToken != null

    private suspend fun resolve(targetItemId: String, resumeSec: Long) {
        val capabilities = deps.capabilities()
        Log.d(TAG, "resolve itemId=$targetItemId resume=$resumeSec")

        // En paralelo: `/info` puede esperar hasta 3 s al índice de keyframes
        // y la ficha no depende de él. Antes iban una detrás de otra.
        val (itemResult, infoResult) = coroutineScope {
            val itemDef = async { runCatching { api.getItem(targetItemId).data } }
            val infoDef = async { runCatching { api.getStreamInfo(targetItemId, capabilities).data } }
            itemDef.await() to infoDef.await()
        }
        val item     = itemResult.getOrNull()
        val info     = infoResult.getOrNull()
        val infoErr  = infoResult.exceptionOrNull()
        val infoCode = (infoErr as? HttpException)?.code()

        when {
            info != null    -> startVod(targetItemId, item, info, resumeSec)
            // Un canal no tiene `/info`: 404 → directo.
            infoCode == 404 -> live.start(targetItemId, item?.title)
            else            -> {
                val detail = infoErr?.let { "Error pidiendo /stream/$targetItemId/info: ${describe(it)}" }
                    ?: "El server devolvió /stream/$targetItemId/info sin envelope `data`."
                Log.e(TAG, "resolve failed: $detail", infoErr)
                // User-facing copy stays clean — the diagnostic detail (endpoint
                // path, HTTP status) goes to logcat only, never to the TV screen.
                _ui.update { it.copy(title = item?.title, error = "No se pudo iniciar la reproducción. Inténtalo de nuevo.") }
            }
        }
    }

    /** Item de nuestro catálogo (película / episodio) con la decisión de `/info`. */
    private fun startVod(targetItemId: String, item: ItemDetailDto?, info: StreamInfoDto, resumeSec: Long) {
        // La calidad elegida se queda al pasar de episodio: la conexión es la misma.
        val quality        = _ui.value.quality?.takeIf { it in info.profiles }
        val method         = if (quality != null) PlaybackMethod.Transcode else PlaybackMethod.from(info.method)
        val isDirectPlay   = method == PlaybackMethod.DirectPlay
        val subtitleTracks = item?.let { TrackOptions.subtitles(it.mediaStreams) }.orEmpty()
        val audioTracks    = item?.let { TrackOptions.audio(it.mediaStreams) }.orEmpty()
        progressReporter = ProgressReporter(api, deps.backgroundScope, targetItemId)
        _ui.update {
            it.copy(
                mode               = PlayerMode.Vod,
                title              = item?.title ?: "Reproduciendo…",
                subtitle           = item?.let(::subtitleFor),
                backdropUrl        = item?.backdropUrl ?: item?.posterUrl,
                logoUrl            = item?.logoUrl,
                audioTracks        = audioTracks,
                subtitleTracks     = subtitleTracks,
                // Otro fichero, otras pistas: las elecciones no se arrastran.
                selectedAudio      = -1,
                // El fichero va con todas: sin decirlo, ExoPlayer elegiría por
                // el idioma del aparato y no la que marca el menú.
                directAudioOrdinal = TrackOptions.defaultAudio(audioTracks).takeIf { isDirectPlay && audioTracks.size > 1 },
                selectedSubtitle   = -1,
                chapters           = item?.let { d -> PlayerExtras.chapters(d.chapters) }.orEmpty(),
                skipSegments       = item?.let { d -> PlayerExtras.segments(d.segments) }.orEmpty(),
                qualities          = info.profiles,
                quality            = quality,
                streamMethod       = method,
                startParams        = vodParams(targetItemId, isDirectPlay, resumeSec, subtitleTracks, quality = quality),
                error              = null,
            )
        }
        if (item != null && item.type == "episode") maybeResolveNextEpisode(item)
        loadTrickplay(targetItemId)
    }

    /**
     * Película de un servidor amigo: el amigo abre la sesión con nuestras
     * capacidades y nuestro servidor proxya el HLS. Subtítulos de texto sí
     * (WebVTT por la sesión); audio alternativo y capítulos no viajan. El
     * progreso va a `/me/peers/…`.
     */
    private suspend fun resolvePeer(peerId: String, itemId: String, resumeSec: Long) {
        val shared = deps.peers.cached(peerId, itemId)
        _ui.update {
            it.copy(
                title       = shared?.title ?: it.title,
                subtitle    = shared?.peerName?.takeIf { n -> n.isNotBlank() },
                backdropUrl = shared?.backdropUrl,
            )
        }
        val capabilities = deps.capabilities()
        val result = runCatching { deps.peers.startStream(peerId, itemId, capabilities) }
        val stream = result.getOrNull()
        if (stream == null) {
            Log.e(TAG, "peer stream $peerId/$itemId failed", result.exceptionOrNull())
            _ui.update {
                it.copy(error = "No se pudo reproducir desde el servidor de tu amigo. Puede que esté apagado.")
            }
            return
        }
        progressReporter = ProgressReporter(deps.peers.progressSink(peerId, itemId), deps.backgroundScope)
        // Solo los de texto: la federación no quema subtítulos de imagen.
        val subtitleTracks = runCatching { deps.peers.subtitles(peerId, stream) }
            .getOrDefault(emptyList())
            .let(TrackOptions::subtitles)
            .filter { !it.burnIn }
        _ui.update {
            it.copy(
                mode             = PlayerMode.Vod,
                title            = it.title ?: "Reproduciendo…",
                streamMethod     = stream.method,
                subtitleTracks   = subtitleTracks,
                selectedSubtitle = -1,
                startParams      = PlayerStartParams(
                    streamUrl    = stream.masterPath,
                    resumePosSec = resumeSec,
                    isHls        = true,
                    subtitles    = TrackOptions.sideloadedFrom(stream.subtitlesPath, subtitleTracks),
                ),
                error            = null,
            )
        }
    }

    // ─── Auto-play next episode (VOD episodes only) ─────────────────────────

    /**
     * Switch playback to the already-resolved next episode IN PLACE —
     * same screen, same ExoPlayer — so binge-watching doesn't bounce
     * through the navigation stack. Driven by the countdown overlay
     * (auto-fire or "Reproducir ya").
     *
     * @param finalPositionSec where the finished episode ended. Flushed
     *        with `completed = true` so continue-watching / next-up
     *        advance server-side even if the 90% markPlayed trigger
     *        never fired (think short post-credits stingers).
     */
    fun playNextEpisode(finalPositionSec: Long) {
        val next = _ui.value.nextEpisode ?: return
        Log.d(TAG, "playNextEpisode -> ${next.id} (${next.label})")
        progressReporter?.flush(positionSec = finalPositionSec, completed = true)
        // El ffmpeg del episodio terminado ocupa el cupo de transcode del
        // usuario: sin soltarlo, el siguiente podía dar 503 durante 90 s.
        deps.sessions.stopVod(_ui.value.itemId)
        _ui.update {
            it.copy(
                itemId      = next.id,
                title       = next.title ?: it.title,
                nextEpisode = null,
                startParams = null,
            )
        }
        viewModelScope.launch { resolve(next.id, 0L) }
    }

    /**
     * Best-effort: a failed lookup just means no auto-play card — it
     * must never disturb the playback that's already rolling.
     */
    private fun maybeResolveNextEpisode(current: ItemDetailDto) {
        viewModelScope.launch {
            val next = runCatching { api.findNextEpisode(current) }
                .onFailure { Log.w(TAG, "next-episode lookup failed for ${current.id}", it) }
                .getOrNull()
            _ui.update { it.copy(nextEpisode = next) }
        }
    }

    // ─── Progress reporting (VOD only) ──────────────────────────────────────
    //
    // The screen drives this with a 5s polling loop over the ExoPlayer's
    // current position. The reporter handles its own throttling (10s
    // between writes) and the 90 % markPlayed trigger. We expose two
    // entry points so the screen doesn't need to know about ticks units,
    // throttle windows, or completion semantics.

    /** Called every few seconds from the PlayerScreen polling loop. */
    fun onPlaybackTick(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        val reporter = progressReporter?.takeIf { _ui.value.startParams != null } ?: return
        reporter.reportPosition(
            positionSec = onlinePosition(positionMs),
            durationSec = onlineDuration(durationMs),
            isPlaying   = isPlaying,
        )
    }

    /** Posición en tiempo de película (con remux online, ExoPlayer empieza en el salto). */
    private fun onlinePosition(positionMs: Long): Long = positionMs / MS_PER_SECOND + (online?.offsetSec ?: 0L)

    private fun onlineDuration(durationMs: Long): Long {
        val known = online?.knownDurationSec ?: 0L
        return when {
            known > 0       -> known
            durationMs <= 0 -> 0L
            else            -> durationMs / MS_PER_SECOND + (online?.offsetSec ?: 0L)
        }
    }

    /**
     * Final progress write on dispose. Run from the screen's
     * DisposableEffect so backing out of the player still persists the
     * latest position to /me/progress.
     */
    fun onPlaybackDispose(positionMs: Long, durationMs: Long = 0L) {
        if (_ui.value.startParams == null) return
        val position = onlinePosition(positionMs)
        // Episodio online acabado: "Seguir viendo" pasa al siguiente.
        if (online?.saveNextIfFinished(position, onlineDuration(durationMs)) == true) return
        progressReporter?.flush(positionSec = position, completed = false)
    }

    /**
     * Cambia la pista de audio a la [ordinal]-ésima del fichero y sigue
     * desde [positionSec]. El backend transcodifica UNA pista por sesión
     * (`-map 0:a:N`), así que con HLS hay que pedir otro master con
     * `?audio=N`. En direct play el fichero lleva todas las pistas: se
     * elige en ExoPlayer (`directAudioOrdinal`, lo aplica la pantalla).
     */
    fun selectAudio(ordinal: Int, positionSec: Long) {
        val current = _ui.value
        if (current.mode != PlayerMode.Vod || ordinal !in current.audioTracks.indices) return
        _ui.update { it.copy(selectedAudio = ordinal) }
        if (online != null) {
            if (current.startParams?.isHls == false) {
                _ui.update { it.copy(directAudioOrdinal = ordinal) }
            } else {
                val position = onlinePosition(positionSec * MS_PER_SECOND)
                changeOnline { it.changeAudio(ordinal, position, ::onTryingAnother) }
            }
            return
        }
        restartVod(positionSec, audio = ordinal, burnSub = current.burnSubtitleOrdinal)
    }

    /**
     * Elige el subtítulo [ordinal] (-1 = desactivados). Los de texto van
     * aparte como WebVTT y la pantalla los activa en ExoPlayer sin cortar
     * la reproducción; los de imagen (PGS/DVD/ASS) los quema el servidor,
     * así que hay que pedir otro master con `?subtitle=N` desde
     * [positionSec]. Dejar un subtítulo quemado también relanza (sin él).
     */
    fun selectSubtitle(ordinal: Int, positionSec: Long) {
        val current = _ui.value
        if (current.mode != PlayerMode.Vod || ordinal == current.selectedSubtitle) return
        val next = current.subtitleTracks.firstOrNull { it.ordinal == ordinal }
        if (ordinal >= 0 && next == null) return
        val wasBurned = current.burnSubtitleOrdinal >= 0
        _ui.update { it.copy(selectedSubtitle = ordinal) }
        val burnNow = if (next?.burnIn == true) ordinal else -1
        if (burnNow >= 0 || wasBurned) restartVod(positionSec, audio = current.selectedAudio, burnSub = burnNow)
    }

    /** Pasa a la calidad [quality] (null = automática) y sigue desde [positionSec]. */
    fun selectQuality(quality: String?, positionSec: Long) {
        val current = _ui.value
        if (quality == current.quality) return
        _ui.update { it.copy(quality = quality) }
        restartVod(positionSec, audio = current.selectedAudio, burnSub = current.burnSubtitleOrdinal)
    }

    /**
     * Recalcula cómo reproducir con la pista de audio [audio], el subtítulo
     * quemado [burnSub] (-1 = ninguno) y la calidad elegida, y sigue desde
     * [positionSec]. Con calidad fija o burn-in siempre HLS (el servidor transcodifica). Sin él se repide
     * /info porque la decisión depende de la pista de audio (una DTS fuerza
     * transcode aunque la default fuese AAC); si sale direct play y ya se
     * estaba en direct play no se recarga nada: la pista se elige en
     * ExoPlayer.
     */
    private fun restartVod(positionSec: Long, audio: Int, burnSub: Int) {
        viewModelScope.launch {
            val id = _ui.value.itemId
            val quality = _ui.value.quality
            val method = when {
                burnSub >= 0 || quality != null -> PlaybackMethod.Transcode
                id == notDirect                 -> null
                else                            -> runCatching {
                    val capabilities = deps.capabilities()
                    api.getStreamInfo(id, capabilities, audio = audio.takeIf { it >= 0 }).data?.method
                }.getOrNull().let(PlaybackMethod::from)
            }
            val direct = method == PlaybackMethod.DirectPlay
            // Al volver al fichero el servidor no se entera y seguía convirtiendo.
            if (direct && _ui.value.startParams?.isHls == true) deps.sessions.stopVod(id)
            _ui.update { state ->
                val alreadyDirect = direct && state.startParams?.isHls == false
                state.copy(
                    directAudioOrdinal = audio.takeIf { direct && it >= 0 },
                    streamMethod       = method,
                    startParams        = if (alreadyDirect) {
                        state.startParams
                    } else {
                        vodParams(id, direct, positionSec, state.subtitleTracks, audio, burnSub, quality)
                    },
                )
            }
        }
    }

    /** Item propio desde [positionSec]: el fichero tal cual, o HLS con esa pista y subtítulo quemado. */
    private fun vodParams(
        itemId:      String,
        direct:      Boolean,
        positionSec: Long,
        subtitles:   List<SubtitleTrackOption>,
        audio:       Int = -1,
        burnSub:     Int = -1,
        quality:     String? = null,
    ) = PlayerStartParams(
        streamUrl    = if (direct) TrackOptions.directUrl(itemId) else TrackOptions.masterUrl(itemId, audio, burnSub, quality = quality),
        resumePosSec = positionSec,
        isHls        = !direct,
        subtitles    = TrackOptions.sideloaded(itemId, subtitles),
    )

    /**
     * El aparato no pudo con el fichero en directo (dice que sabe y no, o el
     * contenedor viene mal): sigue por HLS desde [positionMs]. Una vez por
     * título; un corte de red no cuenta, eso lo arregla reintentar.
     */
    fun onVodPlayerError(errorCode: Int?, positionMs: Long) {
        val state = _ui.value
        val direct = state.mode == PlayerMode.Vod && online == null && state.startParams?.isHls == false
        if (!direct || !LiveFailure.isUndecodable(errorCode)) return
        Log.w(TAG, "direct play of ${state.itemId} failed ($errorCode), falling back to HLS")
        notDirect = state.itemId
        restartVod(positionMs / MS_PER_SECOND, audio = state.selectedAudio, burnSub = -1)
    }

    /** "Serie · T1 · E3" para episodios; nada para el resto (bajo el logo solo va el logo). */
    private fun subtitleFor(item: ItemDetailDto): String? {
        if (item.type == "episode") {
            val code = listOfNotNull(
                item.seasonNumber?.let { "T$it" },
                item.episodeNumber?.let { "E$it" },
            ).joinToString(" · ")
            return listOfNotNull(item.seriesTitle, code.takeIf { it.isNotEmpty() })
                .joinToString(" · ")
                .ifEmpty { null }
        }
        return null
    }

    private fun describe(t: Throwable): String = when (t) {
        is HttpException -> "HTTP ${t.code()} ${t.message()}"
        else             -> "${t.javaClass.simpleName}: ${t.message ?: "sin mensaje"}"
    }

    companion object {
        private const val TAG = "PlayerViewModel"
        private const val MS_PER_SECOND = 1_000L

        fun factory(deps: PlayerDeps, request: PlayerRequest) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PlayerViewModel(deps, request) as T
                }
            }
    }
}
