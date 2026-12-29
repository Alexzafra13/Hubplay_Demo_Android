package com.alex.hubplay.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.alex.hubplay.data.withImageWidth
import com.alex.hubplay.player.HubplayPlayer
import com.alex.hubplay.player.PlayerState
import com.alex.hubplay.ui.components.PanelTransition
import okhttp3.OkHttpClient

/**
 * Todo lo que va sobre el vídeo en películas y episodios: los controles,
 * las hojas de Opciones y de pistas, y el paso al siguiente episodio.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun BoxScope.VodLayer(
    viewModel: PlayerViewModel,
    ui:        PlayerUiState,
    player:    HubplayPlayer,
    state:     PlayerState,
    picture:   PictureSettings,
    source:    VodSource,
    onBack:    () -> Unit,
) {
    // Se compone ANTES del chrome para que el BackHandler del chrome
    // (ocultarlo) gane mientras esté visible.
    BackHandler(onBack = onBack)

    val exo = player.exoPlayer
    var trackSection by remember { mutableStateOf<TrackSection?>(null) }
    var optionsOpen by remember { mutableStateOf(false) }
    val playNext = { viewModel.playNextEpisode(exo.duration.coerceAtLeast(0L) / MS_PER_SECOND) }

    VodPlayerLayer(
        info        = rememberVodChromeInfo(ui, source.server),
        clock       = rememberVodClock(exo, ui.timeline, ui.startParams, viewModel.isOnline, onRestart = viewModel::restartAt),
        playerState = state,
        preparing   = ui.startParams == null,
        sheetOpen   = trackSection != null || optionsOpen,
        sprite      = rememberTrickplaySprite(ui.trickplay, source.server, source.http),
        actions     = VodChromeActions(
            onOpenAudio     = { trackSection = TrackSection.Audio },
            onOpenSubtitles = { trackSection = TrackSection.Subtitles },
            onNextEpisode   = playNext,
            onOpenOptions   = { optionsOpen = true },
        ),
    )
    PanelTransition(Unit.takeIf { optionsOpen }) {
        VodOptions(viewModel, ui, exo, picture, onDismiss = { optionsOpen = false })
    }
    PanelTransition(trackSection) { VodTracks(viewModel, ui, exo, section = it, onDismiss = { trackSection = null }) }

    ApplySubtitleChoice(ui, exo, state.isReady)
    ApplyAudioChoice(ui.directAudioOrdinal, exo, state.isReady)
    AutoPlayNext(ui, ended = state.isEnded, onPlayNow = playNext)
}

/** De dónde salen las imágenes del chrome y de las miniaturas. */
internal class VodSource(val server: String?, val http: OkHttpClient)

/** Opciones: encuadre, subtítulos, fuente y calidad. */
@Composable
private fun BoxScope.VodOptions(
    viewModel: PlayerViewModel,
    ui:        PlayerUiState,
    exo:       ExoPlayer,
    picture:   PictureSettings,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    PlayerOptionsSheet(
        player    = exo,
        state     = PlayerOptionsState(
            fit          = picture.fit,
            chapters     = ui.chapters,
            method       = ui.streamMethod,
            subtitles    = picture.subtitles,
            hasSubtitles = ui.subtitleTracks.isNotEmpty(),
            sources      = ui.sources,
            source       = ui.source,
            qualities    = ui.qualities,
            quality      = ui.quality,
        ),
        actions   = PlayerOptionsActions(
            onFit       = { picture.fit = it },
            onSubtitles = { look ->
                picture.subtitles = look
                look.save(context)
            },
            onSource    = { index -> viewModel.selectSource(index, exo.currentPosition) },
            onQuality   = { viewModel.selectQuality(it, positionSec = exo.currentPosition / MS_PER_SECOND) },
            onDismiss   = onDismiss,
        ),
    )
}

/** Elegir audio o subtítulos. */
@Composable
private fun BoxScope.VodTracks(
    viewModel: PlayerViewModel,
    ui:        PlayerUiState,
    exo:       ExoPlayer,
    section:   TrackSection,
    onDismiss: () -> Unit,
) {
    TrackSelectionSheet(
        player                 = exo,
        onDismiss              = onDismiss,
        section                = section,
        server                 = ServerTracks(
            audio            = ui.audioTracks,
            selectedAudio    = ui.selectedAudio,
            subtitles        = ui.subtitleTracks,
            selectedSubtitle = ui.selectedSubtitle,
        ),
        onSelectServerAudio    = { ordinal ->
            viewModel.selectAudio(ordinal, positionSec = exo.currentPosition / MS_PER_SECOND)
        },
        onSelectServerSubtitle = { ordinal ->
            viewModel.selectSubtitle(ordinal, positionSec = exo.currentPosition / MS_PER_SECOND)
        },
    )
}

@Composable
private fun ApplySubtitleChoice(ui: PlayerUiState, exo: ExoPlayer, ready: Boolean) {
    // Subtítulos: el de texto elegido es una pista aparte (WebVTT) que
    // se localiza por su Format.id; sin elección el texto va apagado,
    // también el que el fichero traiga marcado por defecto. Con burn-in
    // el subtítulo ya viene dentro del vídeo y el texto sigue apagado.
    if (ui.subtitleTracks.isNotEmpty()) {
        LaunchedEffect(ui.activeSubtitleId, ui.startParams, ready) {
            applySubtitleSelection(exo, ui.activeSubtitleId)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ApplyAudioChoice(wanted: Int?, exo: ExoPlayer, ready: Boolean) {
    // Direct play: el fichero lleva todas las pistas, la elegida se
    // aplica en ExoPlayer (N-ésimo grupo de audio) cuando hay pistas.
    LaunchedEffect(wanted, ready) {
        val ordinal = wanted ?: return@LaunchedEffect
        val group = exo.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .getOrNull(ordinal) ?: return@LaunchedEffect
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }
}

@Composable
private fun BoxScope.AutoPlayNext(ui: PlayerUiState, ended: Boolean, onPlayNow: () -> Unit) {
    // ── Auto-play siguiente episodio ─────────────────────────
    // When the episode reaches STATE_ENDED and the VM resolved
    // a follow-up, show the countdown card. Cancel parks the
    // player on the end screen; the flag resets per episode so
    // the next finale gets its own window. The dismiss
    // BackHandler is composed AFTER the exit one on purpose —
    // the innermost enabled handler wins, so BACK closes the
    // card first and only then exits the player.
    var autoPlayDismissed by remember(ui.itemId) { mutableStateOf(false) }
    val nextEpisode = ui.nextEpisode
    if (ended && nextEpisode != null && !autoPlayDismissed) {
        NextEpisodeOverlay(
            next      = nextEpisode,
            onPlayNow = onPlayNow,
            onCancel  = { autoPlayDismissed = true },
            modifier  = Modifier.align(Alignment.BottomEnd),
        )
        BackHandler { autoPlayDismissed = true }
    }
}

/** Lo que el chrome de VOD necesita del estado, con las imágenes ya absolutas. */
@Composable
private fun rememberVodChromeInfo(ui: PlayerUiState, server: String?): VodChromeInfo =
    remember(
        ui.title, ui.subtitle, ui.backdropUrl, ui.logoUrl, ui.nextEpisode, ui.skipSegments, ui.trickplay, server,
        ui.error, ui.startParams,
    ) {
        VodChromeInfo(
            title        = ui.title,
            subtitle     = ui.subtitle,
            backdropUrl  = absoluteImage(ui.backdropUrl, server, IMG_W_BACKDROP),
            logoUrl      = absoluteImage(ui.logoUrl, server, IMG_W_LOGO),
            hasNext      = ui.nextEpisode != null,
            skipSegments = ui.skipSegments,
            trickplay    = ui.trickplay,
            loadError    = ui.error.takeIf { ui.startParams == null },
        )
    }

/**
 * Activa en ExoPlayer la pista de texto cuyo `Format.id` es [wantedId]
 * (la carga aparte de [HubplayPlayer.play]) o apaga el texto si es null o
 * la pista aún no está anunciada (antes de READY; se vuelve a intentar).
 */
@OptIn(UnstableApi::class)
private fun applySubtitleSelection(exo: ExoPlayer, wantedId: String?) {
    val textGroups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    // MergingMediaSource antepone el índice de la fuente al id ("1:hubplay-sub-4").
    val group = wantedId?.let { id ->
        textGroups.firstOrNull { g ->
            (0 until g.length).any { i ->
                val formatId = g.getTrackFormat(i).id
                formatId == id || formatId?.endsWith(":$id") == true
            }
        }
    }
    if (wantedId != null) {
        android.util.Log.d(
            "PlayerScreen",
            "subtitle wanted=$wantedId found=${group != null} ids=${textGroups.map { it.getTrackFormat(0).id }}",
        )
    }
    exo.trackSelectionParameters = exo.trackSelectionParameters
        .buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .apply {
            if (group != null) {
                setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            }
        }
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, group == null)
        .build()
}

/** Anchos pedidos al backend para las imágenes del chrome de VOD. */
private const val IMG_W_BACKDROP = 1280
private const val IMG_W_LOGO = 400

/**
 * Ruta de imagen del backend → URL absoluta con `?w=`. Las URLs ya
 * absolutas (TMDb) se dejan como vienen.
 */
private fun absoluteImage(path: String?, server: String?, width: Int): String? {
    if (path.isNullOrBlank()) return null
    if (path.startsWith("http://") || path.startsWith("https://")) return withImageWidth(path, width)
    val base = server?.trimEnd('/') ?: return null
    val abs = base + (if (path.startsWith("/")) path else "/$path")
    return if (abs.contains("w=")) withImageWidth(abs, width) else abs + (if ('?' in abs) "&" else "?") + "w=$width"
}

private const val MS_PER_SECOND = 1_000L
