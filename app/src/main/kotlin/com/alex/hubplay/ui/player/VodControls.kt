package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.player.PlayerState
import com.alex.hubplay.ui.components.HeroCtaButton
import com.alex.hubplay.ui.components.HeroIconButton
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// ─── Controles ──────────────────────────────────────────────────────────────

/** Posición/duración leídas del [VodClock] a intervalos mientras el chrome está visible. */
private class Playhead {
    var positionMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)

    fun read(clock: VodClock) {
        positionMs = clock.positionMs
        bufferedMs = clock.bufferedMs
        durationMs = clock.durationMs
    }
}

/** Lo que los controles devuelven a la capa: saltos, play/pausa y "hubo interacción". */
internal class ControlsCallbacks(
    val onSeek:       (Long) -> Unit,
    val onTogglePlay: () -> Unit,
    val onInteract:   () -> Unit,
)

@Composable
internal fun ControlsBlock(
    info:        VodChromeInfo,
    clock:       VodClock,
    playerState: PlayerState,
    playFocus:   FocusRequester,
    actions:     VodChromeActions,
    callbacks:   ControlsCallbacks,
    state:       ChromeVisibility,
) {
    val onSeek   = callbacks.onSeek
    val playhead = remember { Playhead() }
    // El foco va a Play en cuanto existen los botones: al entrar, el chrome
    // ya está visible pero los controles se montan tras el primer frame, y
    // la petición de foco anterior se había perdido en el vacío.
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
    LaunchedEffect(clock) {
        while (true) {
            playhead.read(clock)
            delay(PLAYHEAD_POLL_MS)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = CONTROLS_SCRIM_ALPHA),
                ),
            )
            .padding(start = CHROME_PADDING, end = CHROME_PADDING, bottom = CHROME_BOTTOM, top = CONTROLS_TOP_FADE),
    ) {
        SeekBar(
            playhead = playhead,
            onSeek   = { delta ->
                onSeek(delta)
                playhead.read(clock)
            },
        )
        Spacer(Modifier.height(2.dp))
        TimeRow(playhead = playhead)
        Spacer(Modifier.height(8.dp))
        ControlButtons(info, playerState, playFocus, actions, callbacks, state)
    }
}

/** Fila de botones: play/pausa, −30, +30, siguiente episodio, audio, subtítulos. */
@Composable
private fun ControlButtons(
    info:        VodChromeInfo,
    playerState: PlayerState,
    playFocus:   FocusRequester,
    actions:     VodChromeActions,
    callbacks:   ControlsCallbacks,
    state:       ChromeVisibility,
) {
    val sheetOpen    = state.sheetOpen
    val onSeek       = callbacks.onSeek
    val onTogglePlay = callbacks.onTogglePlay
    val onInteract   = callbacks.onInteract
    // Al cerrar la hoja, el foco vuelve al icono que la abrió (audio o
    // subtítulos), no a Play: así se abren las dos seguidas sin navegar.
    val audioFocus = remember { FocusRequester() }
    val subsFocus  = remember { FocusRequester() }
    val optsFocus  = remember { FocusRequester() }
    var opener by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(sheetOpen) {
        if (!sheetOpen) opener?.let { runCatching { it.requestFocus() } }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment     = Alignment.CenterVertically,
        modifier              = Modifier.fillMaxWidth(),
    ) {
        val playing = playerState.isPlaying
        HeroIconButton(
            icon               = Icons.Filled.Replay30,
            contentDescription = stringResource(R.string.player_rewind_30),
            onClick            = { onSeek(-SEEK_STEP_MS) },
            modifier           = Modifier.onFocusChanged { if (it.isFocused) onInteract() },
            size               = CONTROL_BUTTON,
        )
        HeroIconButton(
            icon               = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = stringResource(if (playing) R.string.player_pause else R.string.player_play),
            onClick            = onTogglePlay,
            modifier           = Modifier.focusRequester(playFocus).onFocusChanged { if (it.isFocused) onInteract() },
            size               = CONTROL_BUTTON,
        )
        HeroIconButton(
            icon               = Icons.Filled.Forward30,
            contentDescription = stringResource(R.string.player_forward_30),
            onClick            = { onSeek(SEEK_STEP_MS) },
            modifier           = Modifier.onFocusChanged { if (it.isFocused) onInteract() },
            size               = CONTROL_BUTTON,
        )
        if (info.hasNext) {
            HeroIconButton(
                icon               = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.player_next_episode_label),
                onClick            = actions.onNextEpisode,
                modifier           = Modifier.onFocusChanged { if (it.isFocused) onInteract() },
                size               = CONTROL_BUTTON,
            )
        }
        HeroIconButton(
            icon               = Icons.Outlined.Audiotrack,
            contentDescription = stringResource(R.string.player_section_audio),
            onClick            = {
                opener = audioFocus
                actions.onOpenAudio()
            },
            modifier           = Modifier.focusRequester(audioFocus).onFocusChanged { if (it.isFocused) onInteract() },
            size               = CONTROL_BUTTON,
        )
        HeroIconButton(
            icon               = Icons.Outlined.Subtitles,
            contentDescription = stringResource(R.string.player_section_subtitles),
            onClick            = {
                opener = subsFocus
                actions.onOpenSubtitles()
            },
            modifier           = Modifier.focusRequester(subsFocus).onFocusChanged { if (it.isFocused) onInteract() },
            size               = CONTROL_BUTTON,
        )
        TrailingButtons(state, optsFocus, onInteract) {
            opener = optsFocus
            actions.onOpenOptions()
        }
    }
}

/** Opciones y, si hay un tramo saltable, "Saltar intro" pegado a la derecha. */
@Composable
private fun RowScope.TrailingButtons(
    state:         ChromeVisibility,
    optsFocus:     FocusRequester,
    onInteract:    () -> Unit,
    onOpenOptions: () -> Unit,
) {
    HeroIconButton(
        icon               = Icons.Outlined.Settings,
        contentDescription = stringResource(R.string.player_options),
        onClick            = onOpenOptions,
        modifier           = Modifier.focusRequester(optsFocus).onFocusChanged { if (it.isFocused) onInteract() },
        size               = CONTROL_BUTTON,
    )
    state.skip?.let { segment ->
        Spacer(Modifier.weight(1f))
        HeroCtaButton(
            label    = stringResource(segment.kind.labelRes),
            icon     = Icons.Filled.FastForward,
            primary  = true,
            onClick  = { state.onSkip(segment) },
            modifier = Modifier.onFocusChanged { if (it.isFocused) onInteract() },
        )
    }
}

/**
 * "Saltar intro" flotando abajo a la derecha con el chrome oculto (OK lo
 * pulsa: lo intercepta la capa). Con el chrome visible el botón va en la
 * fila de controles y este se oculta.
 */
@Composable
internal fun BoxScope.SkipPill(segment: SkipSegment?) {
    // Se recuerda el último para que el fundido de salida conserve el texto.
    var last by remember { mutableStateOf(segment) }
    if (segment != null) last = segment
    AnimatedVisibility(
        visible  = segment != null,
        enter    = fadeIn(animationSpec = tween(FADE_IN_MS)),
        exit     = fadeOut(animationSpec = tween(HIDE_MS)),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = CHROME_PADDING, bottom = SKIP_PILL_BOTTOM),
    ) {
        last?.let { seg ->
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier              = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Icon(Icons.Filled.FastForward, contentDescription = null, tint = Color.Black)
                Text(
                    text       = stringResource(seg.kind.labelRes),
                    color      = Color.Black,
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text  = "OK",
                    color = Color.Black.copy(alpha = OK_HINT_ALPHA),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Logo/título y subtítulo en la esquina superior izquierda (carga y chrome). */
@Composable
internal fun TopTitle(info: VodChromeInfo) {
    Column(modifier = Modifier.padding(start = CHROME_PADDING, top = CHROME_TOP, end = CHROME_PADDING)) {
        TitleBlock(info = info)
    }
}

/** Logo del item (o título) y subtítulo. */
@Composable
private fun TitleBlock(info: VodChromeInfo) {
    if (!info.logoUrl.isNullOrBlank()) {
        AsyncImage(
            model              = info.logoUrl,
            contentDescription = info.title,
            contentScale       = ContentScale.Fit,
            alignment          = Alignment.CenterStart,
            modifier           = Modifier.height(LOGO_HEIGHT).widthIn(max = LOGO_MAX_WIDTH),
        )
    } else {
        Text(
            text       = info.title.orEmpty(),
            color      = TextPrimary,
            style      = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
    }
    info.subtitle?.let {
        Spacer(Modifier.height(4.dp))
        Text(
            text     = it,
            color    = TextSecondary,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Barra de progreso enfocable: ← → saltan ±30 s. Sin pulgar cuando no tiene
 * el foco; con foco, pulgar y barra un poco más alta.
 */
@Composable
private fun SeekBar(playhead: Playhead, onSeek: (Long) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val duration = playhead.durationMs
    val progress = if (duration > 0) (playhead.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val buffered = if (duration > 0) (playhead.bufferedMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val barHeight = if (focused) SEEK_BAR_FOCUSED else SEEK_BAR_HEIGHT
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(SEEK_HIT_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val delta = when (event.key) {
                    Key.DirectionLeft  -> -SEEK_STEP_MS
                    Key.DirectionRight -> SEEK_STEP_MS
                    else               -> return@onPreviewKeyEvent false
                }
                onSeek(delta)
                true
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = TRACK_ALPHA)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(buffered)
                .height(barHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = BUFFERED_ALPHA)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .height(barHeight)
                .clip(CircleShape)
                .background(Accent),
        )
        if (focused) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.fillMaxWidth(progress).fillMaxHeight())
                Box(
                    modifier = Modifier
                        .size(SEEK_THUMB)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
    }
}

/** Debajo de la barra: `55:36 / 1:39:25` a la izquierda y `Termina 1:52` a la derecha. */
@Composable
private fun TimeRow(playhead: Playhead) {
    val duration = playhead.durationMs
    val elapsed = if (duration > 0) "${formatTime(playhead.positionMs)} / ${formatTime(duration)}" else formatTime(playhead.positionMs)
    Row(modifier = Modifier.fillMaxWidth().height(TIME_ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        Text(text = elapsed, color = TextPrimary, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        if (duration > 0) {
            val remaining = (duration - playhead.positionMs).coerceAtLeast(0L)
            val endsAt = LocalTime.now().plusSeconds(remaining / MS_PER_SECOND).format(END_TIME_FORMAT)
            Text(text = stringResource(R.string.player_ends_at, endsAt), color = TextSecondary, fontSize = 13.sp)
        }
    }
}

/** Hora actual, sutil, en la esquina superior derecha; se actualiza cada medio minuto. */
@Composable
internal fun ClockCorner(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(CLOCK_TICK_MS)
        }
    }
    Text(
        text     = now.format(END_TIME_FORMAT),
        color    = Color.White.copy(alpha = CLOCK_ALPHA),
        fontSize = 15.sp,
        modifier = modifier.padding(top = CHROME_TOP, end = CHROME_PADDING),
    )
}

/** `h:mm:ss` a partir de una hora, `mm:ss` por debajo. */
internal fun formatTime(ms: Long): String {
    val totalSec = (ms / MS_PER_SECOND).coerceAtLeast(0L)
    val h = totalSec / SECONDS_PER_HOUR
    val m = (totalSec % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val s = totalSec % SECONDS_PER_MINUTE
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

private const val CLOCK_TICK_MS = 30_000L
private const val CLOCK_ALPHA = 0.7f

private const val PLAYHEAD_POLL_MS = 500L
private const val MS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L

private const val CONTROLS_SCRIM_ALPHA = 0.88f

private const val BUFFERED_ALPHA = 0.35f

private val CHROME_TOP = 24.dp
private val TIME_ROW_HEIGHT = 20.dp
private val CHROME_BOTTOM = 32.dp
private val CONTROLS_TOP_FADE = 72.dp
private val CONTROL_BUTTON = 40.dp
private val SKIP_PILL_BOTTOM = 40.dp

private const val OK_HINT_ALPHA = 0.55f

private val LOGO_HEIGHT = 56.dp
private val LOGO_MAX_WIDTH = 320.dp
private val SEEK_BAR_HEIGHT = 3.dp
private val SEEK_BAR_FOCUSED = 5.dp
private val SEEK_HIT_HEIGHT = 14.dp
private val SEEK_THUMB = 12.dp

private val END_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")
