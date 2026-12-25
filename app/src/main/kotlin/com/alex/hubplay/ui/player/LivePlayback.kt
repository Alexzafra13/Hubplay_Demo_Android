package com.alex.hubplay.ui.player

import android.util.Log
import com.alex.hubplay.data.ChannelGuide
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvEvent
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.dto.PlaybackFailureRequest
import com.alex.hubplay.data.isHubTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * El directo del reproductor: sintonizar (IPTV o HubPlay TV), zapear, la
 * guía del canal y sus vecinos, favoritos y Recientes. Escribe en el mismo
 * [ui] que el resto; con una película en marcha no hace nada.
 */
class LivePlayback internal constructor(
    private val deps:  PlayerDeps,
    request:           PlayerRequest,
    private val scope: CoroutineScope,
    private val ui:    MutableStateFlow<PlayerUiState>,
) {
    private val liveTvRepo get() = deps.liveTvRepo

    /** Id de viewer de este reproductor en el transmux de los canales. */
    private val viewerId = StreamSessions.newViewerId()

    /** Canal IPTV que suena ahora (para darse de baja al zapear o salir). */
    private var currentLiveChannelId: String? = null

    /** Canales de HubPlay TV: qué fichero toca y desde dónde. */
    private val hubTv by lazy {
        HubTvPlayback(
            sources      = HubTvPlayback.Sources(deps.api, deps.hubTv, deps.sessions),
            scope        = scope,
            capabilities = deps.capabilities,
        ) { screen -> ui.update { it.copy(hubTv = screen, startParams = screen.params) } }
    }

    /** Sección desde la que se abrió el canal. */
    private val zapList = if (request.live) liveTvRepo.session.takeZapList() else null

    /** Datos del canal y reloj del chrome; se cancelan al sintonizar otro para no apilar bucles. */
    private val liveChromeJobs = mutableListOf<Job>()

    private val guide = ChannelGuide(liveTvRepo::fetchGuide, scope) { fresh ->
        ui.update { it.copy(scheduleByChannel = it.scheduleByChannel + fresh) }
    }

    /** Canales cuyo fallo ya se avisó al servidor (uno por canal y reproductor). */
    private val reportedFailures = mutableSetOf<String>()

    private var watchedJob: Job? = null

    /** Canal de TV: stream con nuestro viewer y el chrome de directo. */
    fun start(channelId: String, title: String?) {
        Log.d(TAG, "live channel $channelId")
        ui.update {
            it.copy(
                mode  = PlayerMode.Live,
                title = title ?: it.title ?: "Canal en vivo",
                error = null,
            )
        }
        tuneTo(channelId)
        onChannelPlaying(channelId)
        loadLiveChrome(channelId)
    }

    /** Pone el canal: su stream si es IPTV, el programa que toque si es de HubPlay TV. */
    private fun tuneTo(channelId: String, settleMs: Long = 0L) {
        // Baja inmediata del canal anterior: libera su ffmpeg y la conexión
        // al proveedor IPTV (muchos solo permiten una por cuenta).
        currentLiveChannelId?.takeIf { it != channelId }?.let { deps.sessions.leaveChannel(it, viewerId) }
        if (isHubTv(channelId)) {
            currentLiveChannelId = null
            hubTv.tune(channelId, settleMs)
            return
        }
        if (ui.value.hubTv != null) hubTv.stop()
        currentLiveChannelId = channelId
        ui.update { it.copy(startParams = liveParams(channelId), hubTv = null) }
    }

    /** Acabó el vídeo en directo: en HubPlay TV, lo siguiente del canal. */
    fun onLiveEnded() {
        if (ui.value.hubTv != null) hubTv.onFinished()
    }

    /** El vídeo en directo falló: HubPlay TV vuelve solo (IPTV espera al OK). */
    fun onLiveFailed(errorCode: Int?) {
        if (ui.value.hubTv != null) hubTv.onVideoFailed(undecodable = LiveFailure.isUndecodable(errorCode))
    }

    fun onLivePlaying() {
        if (ui.value.hubTv != null) hubTv.onVideoPlaying()
    }

    /** La app deja de verse (Inicio, otra app, la tele apagada): suelta el directo en el servidor. */
    fun onLiveHidden() {
        if (ui.value.hubTv != null) hubTv.pause()
        currentLiveChannelId?.let { deps.sessions.leaveChannel(it, viewerId) }
    }

    /** Vuelve a verse. En HubPlay TV, lo que echen ahora; false = es IPTV. */
    fun onLiveShown(): Boolean {
        if (ui.value.hubTv == null) return false
        hubTv.resume()
        return true
    }

    /** OK con el canal caído. En HubPlay TV se vuelve a sintonizar; false = es IPTV. */
    fun retryHubTv(): Boolean {
        if (ui.value.hubTv == null) return false
        hubTv.retry()
        return true
    }

    private fun liveParams(channelId: String) = PlayerStartParams(
        streamUrl    = StreamSessions.channelStreamPath(channelId, viewerId),
        resumePosSec = 0L,
        isHls        = true,
    )

    /**
     * Switch to the previous (-1) or next (+1) channel in the library.
     * No-op when the player isn't in live mode, or when the library
     * list isn't loaded yet, or when we'd run off either end.
     *
     * The screen drives this from D-pad ↑/↓. Wrap-around isn't desired:
     * scrolling past the last channel should "stick" rather than loop
     * back to channel 1 (Movistar's behaviour, and the more predictable
     * one for a remote).
     */
    fun surfChannel(direction: Int) {
        val state = ui.value
        if (state.mode != PlayerMode.Live) return
        val list = state.libraryChannels
        val current = state.liveChannel ?: return
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.id == current.id }.takeIf { it >= 0 } ?: return
        val nextIdx = (currentIdx + direction).coerceIn(0, list.lastIndex)
        if (nextIdx == currentIdx) return  // edge hit; stick.
        val next = list[nextIdx]
        switchToChannel(next)
    }

    /**
     * El canal en curso no arrancó: avisa una vez al servidor para su
     * contador de salud. Fire-and-forget (un fallo del aviso no importa).
     */
    fun reportLiveFailure(errorCode: Int?, errorName: String?) {
        val channelId = currentLiveChannelId ?: return
        if (!reportedFailures.add(channelId)) return
        val body = PlaybackFailureRequest(
            kind    = LiveFailure.kindOf(errorCode),
            details = errorName?.take(FAILURE_DETAILS_MAX),
        )
        deps.backgroundScope.launch {
            runCatching { deps.api.reportChannelFailure(channelId, body) }
                .onFailure { Log.d(TAG, "playback-failure beacon: ${it.message}") }
        }
    }

    /**
     * Toggle the live channel's favourite status. Optimistic — flips
     * the local set first, then calls the server; reverts on failure.
     * No-op when not in live mode or when the live channel isn't
     * loaded yet.
     */
    fun toggleFavorite() {
        val channelId = ui.value.liveChannel?.id?.takeUnless(::isHubTv) ?: return
        val nowFavorite = channelId !in ui.value.favorites
        showFavorite(channelId, nowFavorite)
        // En el scope de la app: salir justo después de marcarlo no lo cancela.
        deps.backgroundScope.launch {
            runCatching {
                if (nowFavorite) liveTvRepo.addFavorite(channelId) else liveTvRepo.removeFavorite(channelId)
            }.onFailure { err ->
                Log.w(TAG, "toggleFavorite($channelId, now=$nowFavorite) failed", err)
                showFavorite(channelId, !nowFavorite)
            }
        }
    }

    /** Aquí y en la lista de TV. */
    private fun showFavorite(channelId: String, favorite: Boolean) {
        ui.update { it.copy(favorites = if (favorite) it.favorites + channelId else it.favorites - channelId) }
        liveTvRepo.session.send(LiveTvEvent.Favorite(channelId, favorite))
    }

    private fun switchToChannel(channel: LiveChannel) {
        Log.d(TAG, "switchToChannel ${channel.id} (${channel.name})")
        ui.update { it.copy(title = channel.name, liveChannel = channel) }
        tuneTo(channel.id, settleMs = ZAP_SETTLE_MS)
        refreshGuide()
        onChannelPlaying(channel.id)
    }

    /** Lo sabe la lista al momento; a Recientes solo pasa tras [WATCHED_AFTER_MS]: zapeando se llenaba de canales de paso. */
    private fun onChannelPlaying(channelId: String) {
        liveTvRepo.session.send(LiveTvEvent.Playing(channelId))
        watchedJob?.cancel()
        // Los de HubPlay TV no tienen historial en el servidor.
        if (isHubTv(channelId)) return
        watchedJob = scope.launch {
            delay(WATCHED_AFTER_MS)
            liveTvRepo.session.send(LiveTvEvent.Watched(channelId))
            runCatching { liveTvRepo.recordWatch(channelId) }
                .onFailure { Log.w(TAG, "recordWatch($channelId) failed", it) }
        }
    }

    /** La guía del canal y la de los de al lado: al zapear ya está. */
    private fun refreshGuide() = guide.show(ui.value.channelNeighbourhood().map { it.id })

    /**
     * Loads the live-only metadata: the originating channel and the
     * library's full channel list (for surfing + mini-EPG).
     */
    private fun loadLiveChrome(channelId: String) {
        // Cancel any chrome coroutines from a previous channel so a
        // re-resolve doesn't stack duplicate now-tickers / refreshers.
        liveChromeJobs.forEach { it.cancel() }
        liveChromeJobs.clear()
        liveChromeJobs += scope.launch {
            runCatching {
                val hubTvChannels = liveTvRepo.fetchHubTvChannels()
                val all = hubTvChannels + runCatching { liveTvRepo.fetchAllChannels() }.getOrDefault(emptyList())
                val channels = zapChannels(all, zapList, channelId)
                val favs = runCatching { liveTvRepo.fetchFavoriteIds() }
                    .getOrDefault(emptySet())
                ChromeMeta(channels.firstOrNull { it.id == channelId }, channels, favs)
            }.onSuccess { meta ->
                ui.update {
                    it.copy(
                        liveChannel       = meta.channel ?: it.liveChannel,
                        title             = meta.channel?.name ?: it.title,
                        libraryChannels   = meta.libraryChannels,
                        favorites         = meta.favorites,
                    )
                }
                refreshGuide()
            }.onFailure {
                Log.w(TAG, "live chrome metadata fetch failed", it)
            }
        }
        // 15s now-ticker for the chrome progress bar + clock minute resolution.
        liveChromeJobs += scope.launch {
            while (true) {
                delay(NOW_TICK_MS)
                ui.update { it.copy(nowEpoch = System.currentTimeMillis()) }
                refreshGuide()
            }
        }
    }

    private data class ChromeMeta(
        val channel:         LiveChannel?,
        val libraryChannels: List<LiveChannel>,
        val favorites:       Set<String>,
    )

    /** Al salir del reproductor. */
    fun release() {
        // Margen al salir: si la vista previa de TV en directo vuelve a pedir
        // el mismo canal se une antes y el servidor no corta la sesión.
        currentLiveChannelId?.let { deps.sessions.leaveChannel(it, viewerId, StreamSessions.LEAVE_GRACE_MS) }
        if (ui.value.hubTv != null) hubTv.stop()
    }

    private companion object {
        const val TAG = "LivePlayback"
        const val NOW_TICK_MS = 15_000L
        const val ZAP_SETTLE_MS = 400L
        const val WATCHED_AFTER_MS = 10_000L
        const val FAILURE_DETAILS_MAX = 200
    }
}
