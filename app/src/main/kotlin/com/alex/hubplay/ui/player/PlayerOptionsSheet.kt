package com.alex.hubplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.alex.hubplay.R
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.ui.components.PanelInfo
import com.alex.hubplay.ui.components.PanelLevel
import com.alex.hubplay.ui.components.PanelRow
import com.alex.hubplay.ui.components.PanelSection
import com.alex.hubplay.ui.components.SidePanel
import java.util.Locale

/**
 * Menú Opciones del reproductor (como el de Jellyfin), en el panel lateral:
 * una lista con el valor actual de cada ajuste (velocidad, calidad,
 * subtítulos, imagen, capítulos) que abre su submenú, y debajo la
 * información de reproducción. Velocidad y capítulos actúan sobre ExoPlayer;
 * la calidad vuelve a abrir el vídeo convertido (o, si no es de nuestro
 * servidor, fija una variante del HLS); el encuadre y el aspecto de los
 * subtítulos los aplica la pantalla. Atrás en un submenú vuelve a la lista con el foco en su fila.
 */
@OptIn(UnstableApi::class)
@Composable
fun BoxScope.PlayerOptionsSheet(
    player:  ExoPlayer,
    state:   PlayerOptionsState,
    actions: PlayerOptionsActions,
) {
    var level by remember { mutableStateOf(OptionsLevel.Main) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    val quality = remember(player.currentTracks) { QualityOptions.of(player.currentTracks) }
    var selectedQuality by remember { mutableStateOf(QualityOptions.selected(player)) }
    // Una fila por submenú: al volver, el foco cae en la que lo abrió.
    val rowFocus = remember { OptionsLevel.entries.associateWith { FocusRequester() } }
    var returnTo by remember { mutableStateOf<OptionsLevel?>(null) }
    val selectedFocus = remember { FocusRequester() }

    val open: (OptionsLevel) -> Unit = { level = it }
    val back: () -> Unit = {
        returnTo = level
        level = OptionsLevel.Main
    }
    val sub = level != OptionsLevel.Main
    SidePanel(
        title     = stringResource(level.titleRes),
        onDismiss = actions.onDismiss,
        level     = PanelLevel(
            key          = level,
            onBack       = back.takeIf { sub },
            initialFocus = if (sub) selectedFocus else returnTo?.let { rowFocus.getValue(it) },
        ),
    ) {
        if (level == OptionsLevel.Main) {
            MainLevel(
                player   = player,
                state    = state,
                speed    = speed,
                quality  = if (state.qualities.isEmpty() && quality.isEmpty()) {
                    null
                } else {
                    state.quality
                        ?: quality.firstOrNull { it.trackIndex == selectedQuality }?.let(::qualityLabel)
                        ?: stringResource(R.string.player_quality_auto)
                },
                rowFocus = rowFocus,
                onOpen   = open,
            )
        } else {
            SubLevel(
                level   = level,
                player  = player,
                state   = state,
                current = SubLevelCurrent(speed = speed, quality = selectedQuality, qualities = quality),
                focus   = selectedFocus,
                actions = SubLevelActions(
                    onSpeed   = { speed = it },
                    onVariant = { selectedQuality = it },
                    screen    = actions,
                    back      = back,
                ),
            )
        }
    }
}

private class SubLevelCurrent(val speed: Float, val quality: Int?, val qualities: List<QualityOption>)

private class SubLevelActions(
    val onSpeed:   (Float) -> Unit,
    val onVariant: (Int?) -> Unit,
    val screen:    PlayerOptionsActions,
    val back:      () -> Unit,
)

/** Opciones de un submenú; elegir aplica y vuelve a la lista (capítulos: salta y cierra). */
@OptIn(UnstableApi::class)
@Composable
private fun SubLevel(
    level:   OptionsLevel,
    player:  ExoPlayer,
    state:   PlayerOptionsState,
    current: SubLevelCurrent,
    focus:   FocusRequester,
    actions: SubLevelActions,
) {
    val back = actions.back
    val screen = actions.screen
    when (level) {
        OptionsLevel.Main -> Unit
        OptionsLevel.Source -> state.sources.forEachIndexed { index, name ->
            Choice(name, index == state.source, focus) {
                if (index != state.source) screen.onSource(index)
                screen.onDismiss()
            }
        }
        OptionsLevel.Speed -> PlayerExtras.speeds.forEach { value ->
            Choice(speedLabel(value), value == current.speed, focus) {
                player.setPlaybackSpeed(value)
                actions.onSpeed(value)
                back()
            }
        }
        OptionsLevel.Quality -> if (state.qualities.isNotEmpty()) {
            // null = automática.
            (listOf(null) + state.qualities).forEach { name ->
                Choice(name ?: stringResource(R.string.player_quality_auto), name == state.quality, focus) {
                    screen.onQuality(name)
                    screen.onDismiss()
                }
            }
        } else {
            VariantChoices(player, current, focus, actions)
        }
        OptionsLevel.SubSize -> SubtitleSize.entries.forEach { size ->
            Choice(stringResource(size.labelRes), size == state.subtitles.size, focus) {
                screen.onSubtitles(state.subtitles.copy(size = size))
                back()
            }
        }
        OptionsLevel.SubLook -> SubtitleLook.entries.forEach { look ->
            Choice(stringResource(look.labelRes), look == state.subtitles.look, focus) {
                screen.onSubtitles(state.subtitles.copy(look = look))
                back()
            }
        }
        OptionsLevel.Fit -> VideoFit.entries.forEach { fit ->
            Choice(stringResource(fit.labelRes), fit == state.fit, focus) {
                screen.onFit(fit)
                back()
            }
        }
        OptionsLevel.Chapters -> {
            val playing = PlayerExtras.currentChapterIndex(state.chapters, player.currentPosition)
            state.chapters.forEachIndexed { index, chapter ->
                val name = chapter.title ?: stringResource(R.string.player_chapter_number, index + 1)
                Choice(name, index == playing, focus, value = formatTime(chapter.startMs)) {
                    player.seekTo(chapter.startMs)
                    screen.onDismiss()
                }
            }
        }
    }
}

/** Variantes del HLS de un servidor amigo o de una fuente online. */
@Composable
private fun VariantChoices(
    player:  ExoPlayer,
    current: SubLevelCurrent,
    focus:   FocusRequester,
    actions: SubLevelActions,
) {
    Choice(stringResource(R.string.player_quality_auto), current.quality == null, focus) {
        QualityOptions.select(player, null)
        actions.onVariant(null)
        actions.back()
    }
    current.qualities.forEach { option ->
        Choice(qualityLabel(option), current.quality == option.trackIndex, focus) {
            QualityOptions.select(player, option)
            actions.onVariant(option.trackIndex)
            actions.back()
        }
    }
}

private enum class OptionsLevel(val titleRes: Int) {
    Main(R.string.player_options),
    Source(R.string.player_section_source),
    Speed(R.string.player_section_speed),
    Quality(R.string.player_section_quality),
    SubSize(R.string.player_sub_size),
    SubLook(R.string.player_sub_look),
    Fit(R.string.player_section_fit),
    Chapters(R.string.player_section_chapters),
}

@OptIn(UnstableApi::class)
@Composable
private fun MainLevel(
    player:   ExoPlayer,
    state:    PlayerOptionsState,
    speed:    Float,
    quality:  String?,
    rowFocus: Map<OptionsLevel, FocusRequester>,
    onOpen:   (OptionsLevel) -> Unit,
) {
    @Composable
    fun Entry(level: OptionsLevel, value: String?) = PanelRow(
        label    = stringResource(level.titleRes),
        value    = value,
        chevron  = true,
        onClick  = { onOpen(level) },
        modifier = Modifier.focusRequester(rowFocus.getValue(level)),
    )
    if (state.sources.size > 1) {
        Entry(OptionsLevel.Source, stringResource(R.string.player_source_position, state.source + 1, state.sources.size))
    }
    Entry(OptionsLevel.Speed, speedLabel(speed))
    quality?.let { Entry(OptionsLevel.Quality, it) }
    if (state.hasSubtitles) {
        Entry(OptionsLevel.SubSize, stringResource(state.subtitles.size.labelRes))
        Entry(OptionsLevel.SubLook, stringResource(state.subtitles.look.labelRes))
    }
    Entry(OptionsLevel.Fit, stringResource(state.fit.labelRes))
    if (state.chapters.isNotEmpty()) {
        val current = PlayerExtras.currentChapterIndex(state.chapters, player.currentPosition)
        val name = state.chapters.getOrNull(current)?.let {
            it.title ?: stringResource(R.string.player_chapter_number, current + 1)
        }
        Entry(OptionsLevel.Chapters, name)
    }
    PanelSection(stringResource(R.string.player_section_info))
    PlaybackInfo(player = player, method = state.method)
}

/** Opción de un submenú: check si es la elegida; la elegida recibe el foco al entrar. */
@Composable
private fun Choice(
    label:    String,
    selected: Boolean,
    focus:    FocusRequester,
    value:    String? = null,
    onClick:  () -> Unit,
) {
    PanelRow(
        label     = label,
        value     = value,
        selected  = selected,
        onClick   = onClick,
        modifier  = if (selected) Modifier.focusRequester(focus) else Modifier,
    )
}

private fun qualityLabel(option: QualityOption): String = when {
    option.height > 0  -> "${option.height}p"
    option.bitrate > 0 -> "${option.bitrate / BITS_PER_KBIT} kbps"
    else               -> "#${option.trackIndex + 1}"
}

private const val BITS_PER_KBIT = 1000

@Composable
private fun speedLabel(value: Float): String =
    if (value == 1f) stringResource(R.string.player_speed_normal) else "${formatSpeed(value)}×"

private fun formatSpeed(value: Float): String =
    java.text.NumberFormat.getInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 2
    }.format(value)

/** Modo (directo / remux / transcode) y formatos que de verdad decodifica ExoPlayer. */
@OptIn(UnstableApi::class)
@Composable
private fun PlaybackInfo(player: ExoPlayer, method: PlaybackMethod?) {
    val methodRes = when (method) {
        PlaybackMethod.DirectPlay   -> R.string.player_method_direct_play
        PlaybackMethod.DirectStream -> R.string.player_method_direct_stream
        PlaybackMethod.Transcode    -> R.string.player_method_transcode
        null                        -> null
    }
    methodRes?.let { PanelInfo(stringResource(R.string.player_info_method), stringResource(it)) }
    player.videoFormat?.let { f ->
        val parts = listOfNotNull(
            f.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width}×${it.height}" },
            codecName(f.sampleMimeType ?: f.codecs),
            f.frameRate.takeIf { it > 0 }?.let { String.format(Locale.getDefault(), "%.0f fps", it) },
        )
        if (parts.isNotEmpty()) PanelInfo(stringResource(R.string.player_info_video), parts.joinToString(" · "))
    }
    player.audioFormat?.let { f ->
        val parts = listOfNotNull(
            codecName(f.sampleMimeType ?: f.codecs),
            f.channelCount.takeIf { it > 0 }?.let(::channelsLabel),
            f.language?.let { TrackOptions.languageName(it) ?: it },
        )
        if (parts.isNotEmpty()) PanelInfo(stringResource(R.string.player_info_audio), parts.joinToString(" · "))
    }
}

private const val SURROUND_51 = 6
private const val SURROUND_71 = 8

private fun codecName(mime: String?): String? = when {
    mime == null                -> null
    mime.contains("avc")        -> "H.264"
    mime.contains("hevc")       -> "HEVC"
    mime.contains("av01")       -> "AV1"
    mime.contains("vp9")        -> "VP9"
    mime.contains("mp4a")       -> "AAC"
    mime.contains("eac3")       -> "E-AC3"
    mime.contains("ac3")        -> "AC3"
    mime.contains("opus")       -> "Opus"
    mime.contains("dts")        -> "DTS"
    else                        -> mime.substringAfter('/').uppercase(Locale.ROOT)
}

private fun channelsLabel(count: Int): String = when (count) {
    1    -> "Mono"
    2    -> "Estéreo"
    SURROUND_51 -> "5.1"
    SURROUND_71 -> "7.1"
    else -> "$count ch"
}
