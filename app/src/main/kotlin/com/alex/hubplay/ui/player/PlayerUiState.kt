package com.alex.hubplay.ui.player

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvRepository
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.player.ClientCapabilities
import com.alex.hubplay.player.SideloadedSubtitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/** Qué reproducir (argumentos de la ruta del reproductor). */
data class PlayerRequest(
    val itemId:       String,
    val resumePosSec: Long = 0L,
    /** La navegación sabe que es un canal: se salta `/items` + `/info`. */
    val live:         Boolean = false,
    /** Item de un servidor amigo (federación); null = nuestro catálogo. */
    val peerId:       String? = null,
    /** Título online ([OnlineRepository.stage]); null = no es online. */
    val onlineToken:  String? = null,
)

/** Dependencias del reproductor (DI manual desde [com.alex.hubplay.data.AppContainer]). */
class PlayerDeps(
    val api:             HubplayApi,
    val liveTvRepo:      LiveTvRepository,
    val sessions:        StreamSessions,
    val peers:           PeersRepository,
    val online:          OnlineRepository,
    val hubTv:           HubTvRepository,
    /** Scope de la app: el guardado final de progreso sobrevive al ViewModel. */
    val backgroundScope: CoroutineScope,
) {
    /**
     * Qué sabe reproducir el aparato (para la decisión del servidor). El
     * cambio de hilo va aquí para que los tests, que ponen el suyo, no dejen
     * trabajo en marcha al acabar: el fallo le caía al test siguiente.
     */
    var capabilities: suspend () -> String = { withContext(Dispatchers.Default) { ClientCapabilities.probe() } }
}

enum class PlayerMode { Unknown, Vod, Live }

@Immutable
data class PlayerUiState(
    val itemId:          String,
    val mode:            PlayerMode = PlayerMode.Unknown,
    val title:           String? = null,
    /** Bajo el título: "Serie · T1 · E3" en episodios, el año en películas. */
    val subtitle:        String? = null,
    /** Imágenes del item (rutas del backend, sin absolutizar). La pantalla de carga usa el backdrop. */
    val backdropUrl:     String? = null,
    val logoUrl:         String? = null,
    val startParams:     PlayerStartParams? = null,
    val error:           String? = null,
    /** Pistas de audio del fichero (todas, aunque el HLS solo lleve una). */
    val audioTracks:     List<AudioTrackOption> = emptyList(),
    /** Ordinal elegido por el usuario; -1 = la pista por defecto del fichero. */
    val selectedAudio:   Int = -1,
    /** En direct play, ordinal de audio a aplicar en ExoPlayer (la pantalla lo hace). */
    val directAudioOrdinal: Int? = null,
    /** Subtítulos del fichero (texto y de imagen). */
    val subtitleTracks:  List<SubtitleTrackOption> = emptyList(),
    /** Ordinal del subtítulo elegido; -1 = desactivados (también al empezar). */
    val selectedSubtitle: Int = -1,
    /** Episode to auto-play when this one ends. Null = end of series / not an episode. */
    val nextEpisode:     NextEpisodeInfo? = null,
    /** Capítulos del fichero (menú Opciones). */
    val chapters:        List<PlayerChapter> = emptyList(),
    /** Intro / resumen / créditos con botón "Saltar". */
    val skipSegments:    List<SkipSegment> = emptyList(),
    /** Qué parte de la película tiene ExoPlayer (online, puede no ser toda). */
    val timeline:        VodTimeline = VodTimeline(),
    /** Fuentes online del título y la que suena (Opciones › Fuente). */
    val sources:         List<String> = emptyList(),
    val source:          Int = 0,
    /** Calidades que convierte nuestro servidor y la elegida; null = automática. */
    val qualities:       List<String> = emptyList(),
    val quality:         String? = null,
    /** Cómo llega el vídeo (Información de reproducción); null = no se sabe. */
    val streamMethod:    PlaybackMethod? = null,
    /** Miniaturas para la barra al avanzar/retroceder; null = sin ellas. */
    val trickplay:       TrickplayInfo? = null,
    /** Aviso pasajero del reproductor online ("Probando otra fuente…"). */
    val statusNote:      String? = null,
    // ── Live-mode extras ─────────────────────────────────────────────────
    /** Canal de HubPlay TV en curso; null = IPTV o VOD. */
    val hubTv:           HubTvScreen? = null,
    val liveChannel:     LiveChannel? = null,
    /** Canales por los que se zapea ([zapChannels]). */
    val libraryChannels: List<LiveChannel> = emptyList(),
    /** Guía por canal: el que suena y sus vecinos ([channelNeighbourhood]). */
    val scheduleByChannel: Map<String, List<EpgProgram>> = emptyMap(),
    /** User's favourite channel ids. Drives the chrome's star indicator. */
    val favorites:       Set<String> = emptySet(),
    /** Bumped by the 15s ticker so the chrome's progress bar advances. */
    val nowEpoch:        Long = System.currentTimeMillis(),
) {
    /** True when the currently playing live channel is in the user's favourites. */
    val isCurrentChannelFavorite: Boolean
        get() = liveChannel?.id?.let { it in favorites } == true

    /** El subtítulo elegido, si hay. */
    private val selectedSubtitleTrack: SubtitleTrackOption?
        get() = subtitleTracks.firstOrNull { it.ordinal == selectedSubtitle }

    /** Ordinal del subtítulo quemado por el servidor en el stream actual; -1 = ninguno. */
    val burnSubtitleOrdinal: Int
        get() = selectedSubtitleTrack?.takeIf { it.burnIn }?.ordinal ?: -1

    /**
     * `Format.id` de la pista de texto que ExoPlayer debe activar; null =
     * texto apagado (sin subtítulo, o uno quemado que ya va en el vídeo).
     */
    val activeSubtitleId: String?
        get() = selectedSubtitleTrack?.takeIf { !it.burnIn }?.let { TrackOptions.sideloadId(it.streamIndex) }

    /**
     * 1-based position of the current channel in the library list,
     * for the "channel number badge" in the chrome. Falls back to 0
     * when the channel hasn't loaded yet.
     */
    val currentChannelPosition: Int
        get() {
            val id = liveChannel?.id ?: return 0
            val idx = libraryChannels.indexOfFirst { it.id == id }
            return if (idx >= 0) idx + 1 else 0
        }

    /** Program airing right now on the live channel, if any. */
    fun nowProgram(): EpgProgram? = nowProgramFor(liveChannel?.id)

    /** First program starting after the current one. */
    fun nextProgram(): EpgProgram? = nextProgramFor(liveChannel?.id)

    fun nowProgramFor(channelId: String?): EpgProgram? {
        val id = channelId ?: return null
        val now = Instant.ofEpochMilli(nowEpoch)
        return scheduleByChannel[id]?.firstOrNull { it.isLiveAt(now) }
    }

    fun nextProgramFor(channelId: String?): EpgProgram? {
        val id = channelId ?: return null
        val now = Instant.ofEpochMilli(nowEpoch)
        return scheduleByChannel[id]?.firstOrNull { it.startTime.isAfter(now) }
    }

    /**
     * Helper for [com.alex.hubplay.ui.player.MiniEpgRail] — neighbour
     * window centered on the current channel.
     *
     * @param radius how many channels to take to either side. 3 ⇒ up
     *               to 7 cards total (3 + current + 3), clamped at the
     *               ends of the list.
     */
    fun channelNeighbourhood(radius: Int = 3): List<LiveChannel> {
        val list = libraryChannels
        if (list.isEmpty()) return emptyList()
        val current = liveChannel ?: return list.take(2 * radius + 1)
        val idx = list.indexOfFirst { it.id == current.id }.takeIf { it >= 0 }
            ?: return list.take(2 * radius + 1)
        val from = (idx - radius).coerceAtLeast(0)
        val to   = (idx + radius + 1).coerceAtMost(list.size)
        return list.subList(from, to)
    }
}

/**
 * Por dónde se zapea: la sección desde la que se abrió el canal
 * ([section], ids en su orden), y todos si no hay, si tiene uno solo o si
 * el canal ya no está en ella.
 */
internal fun zapChannels(all: List<LiveChannel>, section: List<String>?, channelId: String): List<LiveChannel> {
    if (section == null || channelId !in section) return all
    val byId = all.associateBy { it.id }
    return section.mapNotNull { byId[it] }.takeIf { it.size > 1 } ?: all
}

data class PlayerStartParams(
    val streamUrl:    String,
    val resumePosSec: Long,
    val isHls:        Boolean,
    /** Subtítulos de texto que ExoPlayer carga aparte (solo VOD). */
    val subtitles:    List<SideloadedSubtitle> = emptyList(),
    /** HubPlay TV: idioma del audio, sin subtítulos (no hay menú de pistas). */
    val audioLanguage: String? = null,
)
