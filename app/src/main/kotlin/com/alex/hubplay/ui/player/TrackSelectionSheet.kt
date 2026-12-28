package com.alex.hubplay.ui.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.PanelInfo
import com.alex.hubplay.ui.components.PanelLevel
import com.alex.hubplay.ui.components.PanelRow
import com.alex.hubplay.ui.components.PanelSection
import com.alex.hubplay.ui.components.SidePanel

/**
 * Panel lateral ([SidePanel]) to pick the active audio + subtitle
 * track. Driven entirely by what the player currently advertises in
 * [ExoPlayer.currentTracks] — HLS variants surface audio renditions and
 * EXT-X-MEDIA subtitle groups here.
 *
 * Off-state is included for subtitles (since most users will want to
 * toggle them off, not just switch language). Audio always picks ONE
 * track; the "Disable" option is hidden because muting via track
 * selection mid-stream usually breaks decoding pipelines.
 *
 * Panel lateral y no ModalBottomSheet: la hoja de Material abría una
 * ventana nueva (lenta en el TV box) y no casaba con el resto de la app.
 */
@OptIn(UnstableApi::class)
@Composable
fun BoxScope.TrackSelectionSheet(
    player:    ExoPlayer,
    onDismiss: () -> Unit,
    /** Qué lista enseñar: el chrome tiene un icono para audio y otro para subtítulos. */
    section:   TrackSection = TrackSection.Both,
    /** Pistas del fichero según el servidor; si hay, mandan sobre las que ve ExoPlayer (el HLS solo lleva una). */
    server:    ServerTracks = ServerTracks(),
    onSelectServerAudio:    (Int) -> Unit = {},
    onSelectServerSubtitle: (Int) -> Unit = {},
) {
    // The Tracks snapshot is captured into Compose state so changing
    // tracks via the sheet re-reads the active selection and re-renders.
    var tracks by remember { mutableStateOf(player.currentTracks) }

    val audioGroups    = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val subtitleGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val selectedFocus  = remember { FocusRequester() }
    val title = when (section) {
        TrackSection.Audio     -> R.string.player_section_audio
        TrackSection.Subtitles -> R.string.player_section_subtitles
        TrackSection.Both      -> R.string.player_section_audio_subtitles
    }

    SidePanel(
        title        = stringResource(title),
        onDismiss    = onDismiss,
        level        = PanelLevel(initialFocus = selectedFocus),
    ) {
        CompositionLocalProvider(LocalSelectedTrackFocus provides selectedFocus) {
            if (section != TrackSection.Subtitles) {
                if (section == TrackSection.Both) PanelSection(stringResource(R.string.player_section_audio))
                if (server.audio.isNotEmpty()) {
                    ServerAudioRows(server.audio, server.selectedAudio) { ordinal ->
                        onSelectServerAudio(ordinal)
                        onDismiss()
                    }
                } else if (audioGroups.isEmpty()) {
                    EmptyRow(stringResource(R.string.player_no_extra_audio))
                } else {
                    ExoAudioRows(player, audioGroups) { tracks = player.currentTracks }
                }
            }

            if (section != TrackSection.Audio) {
                if (section == TrackSection.Both) PanelSection(stringResource(R.string.player_section_subtitles))
                if (server.subtitles.isNotEmpty()) {
                    ServerSubtitleRows(server.subtitles, server.selectedSubtitle) { ordinal ->
                        onSelectServerSubtitle(ordinal)
                        onDismiss()
                    }
                } else {
                    ExoSubtitleRows(player, subtitleGroups) { tracks = player.currentTracks }
                }
            }
        }
    }
}

/** La fila elegida recibe el foco al abrir el panel. */
private val LocalSelectedTrackFocus = staticCompositionLocalOf<FocusRequester?> { null }

/** Qué enseña [TrackSelectionSheet]. */
enum class TrackSection { Audio, Subtitles, Both }

/** Pistas según el servidor (`media_streams` de la ficha) y lo elegido; -1 = por defecto / desactivados. */
@androidx.compose.runtime.Immutable
data class ServerTracks(
    val audio:            List<AudioTrackOption>    = emptyList(),
    val selectedAudio:    Int                       = -1,
    val subtitles:        List<SubtitleTrackOption> = emptyList(),
    val selectedSubtitle: Int                       = -1,
)

/** Subtítulos que ve ExoPlayer (direct play sin lista del servidor): "Desactivados" + una fila por pista. */
@OptIn(UnstableApi::class)
@Composable
private fun ExoSubtitleRows(
    player:         ExoPlayer,
    subtitleGroups: List<androidx.media3.common.Tracks.Group>,
    onChanged:      () -> Unit,
) {
    TrackRow(
        label    = stringResource(R.string.player_subtitles_disabled),
        selected = subtitleGroups.none { group ->
            (0 until group.length).any { group.isTrackSelected(it) }
        },
        onClick  = {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            onChanged()
        },
    )
    subtitleGroups.forEach { group ->
        repeat(group.length) { idx ->
            val format = group.getTrackFormat(idx)
            TrackRow(
                label    = formatSubtitleLabel(format),
                selected = group.isTrackSelected(idx),
                onClick  = {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, idx),
                        )
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .build()
                    onChanged()
                },
            )
        }
    }
}

/**
 * Subtítulos según el servidor: "Desactivados" (marcado al empezar) y una
 * fila por pista. Elegir la ya marcada no hace nada.
 */
@Composable
private fun ServerSubtitleRows(
    tracks:   List<SubtitleTrackOption>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    TrackRow(
        label    = stringResource(R.string.player_subtitles_disabled),
        selected = selected < 0,
        onClick  = { if (selected >= 0) onSelect(-1) },
    )
    tracks.forEach { track ->
        val isSelected = track.ordinal == selected
        TrackRow(
            label    = track.label,
            selected = isSelected,
            onClick  = { if (!isSelected) onSelect(track.ordinal) },
        )
    }
}

/** Pistas de audio que ve ExoPlayer (direct play: el fichero lleva todas). */
@OptIn(UnstableApi::class)
@Composable
private fun ExoAudioRows(
    player:      ExoPlayer,
    audioGroups: List<androidx.media3.common.Tracks.Group>,
    onChanged:   () -> Unit,
) {
    audioGroups.forEach { group ->
        repeat(group.length) { idx ->
            val format = group.getTrackFormat(idx)
            TrackRow(
                label    = formatAudioLabel(format),
                selected = group.isTrackSelected(idx),
                onClick  = {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, idx))
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .build()
                    onChanged()
                },
            )
        }
    }
}

/**
 * Pistas de audio según el servidor. Sin elección explícita, marcada la
 * `is_default` del fichero (o la primera). Elegir la ya marcada no hace nada.
 */
@Composable
private fun ServerAudioRows(
    tracks:   List<AudioTrackOption>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val hasDefault = tracks.any { it.isDefault }
    tracks.forEach { track ->
        val isSelected = when {
            selected >= 0 -> track.ordinal == selected
            hasDefault    -> track.isDefault
            else          -> track.ordinal == 0
        }
        TrackRow(
            label    = track.label,
            selected = isSelected,
            onClick  = { if (!isSelected) onSelect(track.ordinal) },
        )
    }
}

// ─── Format-to-label helpers ─────────────────────────────────────────────────

@OptIn(UnstableApi::class)
@androidx.compose.runtime.Composable
private fun formatAudioLabel(format: androidx.media3.common.Format): String {
    val lang     = languageDisplay(format.language)
    val channels = when (format.channelCount) {
        1    -> stringResource(R.string.player_audio_mono)
        2    -> stringResource(R.string.player_audio_stereo)
        6    -> "5.1"
        8    -> "7.1"
        else -> if (format.channelCount > 0) stringResource(R.string.player_audio_channels_format, format.channelCount) else null
    }
    val codec = format.codecs?.substringBefore('.')?.uppercase()
    val defaultAudio = stringResource(R.string.player_audio_default_label)
    return listOfNotNull(lang ?: defaultAudio, channels, codec).joinToString(" · ")
}

@OptIn(UnstableApi::class)
@androidx.compose.runtime.Composable
private fun formatSubtitleLabel(format: androidx.media3.common.Format): String {
    val lang  = languageDisplay(format.language) ?: format.label ?: stringResource(R.string.player_subtitles_default_label)
    val flags = mutableListOf<String>()
    val selFlags = format.selectionFlags
    if (selFlags and C.SELECTION_FLAG_FORCED  != 0) flags += stringResource(R.string.player_subtitle_flag_forced)
    if (selFlags and C.SELECTION_FLAG_DEFAULT != 0) flags += stringResource(R.string.player_subtitle_flag_default)
    return if (flags.isEmpty()) lang else "$lang (${flags.joinToString(", ")})"
}

private fun languageDisplay(tag: String?): String? {
    if (tag.isNullOrBlank() || tag == "und") return null
    return runCatching { java.util.Locale.forLanguageTag(tag).getDisplayLanguage(java.util.Locale("es")) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?.replaceFirstChar { it.uppercase() }
        ?: tag.uppercase()
}

@Composable
private fun EmptyRow(text: String) {
    PanelInfo(label = text, value = "")
}

@Composable
internal fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val focus = LocalSelectedTrackFocus.current
    PanelRow(
        label     = label,
        selected  = selected,
        onClick   = onClick,
        modifier  = if (selected && focus != null) Modifier.focusRequester(focus) else Modifier,
    )
}
