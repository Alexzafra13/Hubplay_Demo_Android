package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.player.PlayerState
import com.alex.hubplay.ui.components.GlassAction
import com.alex.hubplay.ui.components.GlassCapsule
import com.alex.hubplay.ui.components.GlassIcon
import com.alex.hubplay.ui.components.HeroGlassButton
import com.alex.hubplay.ui.components.LiquidLens
import com.alex.hubplay.ui.components.liquidBar
import com.alex.hubplay.ui.theme.AccentGlow
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ─── Controles ──────────────────────────────────────────────────────────────

/** Posición/duración leídas del [VodClock] a intervalos mientras el chrome está visible. */
private class Playhead {
    var positionMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)

    val fraction: Float get() = share(positionMs)
    val bufferedFraction: Float get() = share(bufferedMs)

    private fun share(ms: Long) = if (durationMs > 0) (ms.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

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
        state.skip?.let { segment ->
            HeroGlassButton(
                label    = stringResource(segment.kind.labelRes),
                icon     = Icons.Filled.FastForward,
                onClick  = { state.onSkip(segment) },
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(bottom = 12.dp)
                    .onFocusChanged { if (it.isFocused) callbacks.onInteract() },
            )
        }
        SeekBar(
            playhead = playhead,
            modifier = Modifier.focusProperties { down = playFocus },
            onSeek   = { delta ->
                onSeek(delta)
                playhead.read(clock)
            },
        )
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth()) {
            TimeInfo(playhead, Modifier.align(Alignment.CenterStart))
            Transport(info.hasNext, playerState.isPlaying, playFocus, actions, callbacks, Modifier.align(Alignment.Center))
            TrackButtons(state.sheetOpen, actions, callbacks.onInteract, Modifier.align(Alignment.CenterEnd))
        }
    }
}

/** Al centro, lo que mueve la película: −30, play, +30 y el siguiente episodio. */
@Composable
private fun Transport(
    hasNext:   Boolean,
    playing:   Boolean,
    playFocus: FocusRequester,
    actions:   VodChromeActions,
    callbacks: ControlsCallbacks,
    modifier:  Modifier = Modifier,
) {
    val lens = remember { LiquidLens(horizontal = true) }
    val touch = Modifier.onFocusChanged { if (it.isFocused) callbacks.onInteract() }
    GlassCapsule(lens, modifier) {
        GlassIcon(
            lens     = lens,
            action   = GlassAction(
                id      = "back",
                icon    = Icons.Filled.Replay30,
                label   = stringResource(R.string.player_rewind_30),
                onClick = { callbacks.onSeek(-SEEK_STEP_MS) },
            ),
            modifier = touch,
        )
        GlassIcon(
            lens     = lens,
            action   = GlassAction(
                id      = "play",
                icon    = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label   = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                onClick = callbacks.onTogglePlay,
            ),
            modifier = touch.focusRequester(playFocus),
            size     = PLAY_SIZE,
        )
        GlassIcon(
            lens     = lens,
            action   = GlassAction(
                id      = "forward",
                icon    = Icons.Filled.Forward30,
                label   = stringResource(R.string.player_forward_30),
                onClick = { callbacks.onSeek(SEEK_STEP_MS) },
            ),
            modifier = touch,
        )
        if (hasNext) {
            GlassIcon(
                lens     = lens,
                action   = GlassAction(
                    id      = "next",
                    icon    = Icons.Filled.SkipNext,
                    label   = stringResource(R.string.player_next_episode_label),
                    onClick = actions.onNextEpisode,
                ),
                modifier = touch,
            )
        }
    }
}

/** A la derecha, lo que se elige: audio, subtítulos y opciones. */
@Composable
private fun TrackButtons(
    sheetOpen:  Boolean,
    actions:    VodChromeActions,
    onInteract: () -> Unit,
    modifier:   Modifier = Modifier,
) {
    val lens = remember { LiquidLens(horizontal = true) }
    // Al cerrar la hoja, el foco vuelve al icono que la abrió, no a Play: así
    // se abren audio y subtítulos seguidos sin navegar.
    var opener by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(sheetOpen) {
        if (!sheetOpen) opener?.let { runCatching { it.requestFocus() } }
    }
    GlassCapsule(lens, modifier) {
        listOf(
            Triple(Icons.Outlined.Audiotrack, R.string.player_section_audio, actions.onOpenAudio),
            Triple(Icons.Outlined.Subtitles, R.string.player_section_subtitles, actions.onOpenSubtitles),
            Triple(Icons.Outlined.Settings, R.string.player_options, actions.onOpenOptions),
        ).forEach { (icon, label, open) ->
            val focus = remember { FocusRequester() }
            GlassIcon(
                lens     = lens,
                action   = GlassAction(
                    id      = icon.name,
                    icon    = icon,
                    label   = stringResource(label),
                    onClick = {
                        opener = focus
                        open()
                    },
                ),
                modifier = Modifier.focusRequester(focus).onFocusChanged { if (it.isFocused) onInteract() },
            )
        }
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
                    .background(Color.White, CircleShape)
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
 * La barra: ← → saltan ±30 s. Al saltar, el tirador sale hacia el destino y el
 * resto le sigue, estirado como una gota. Todo se lee al dibujar: con la
 * película en marcha aquí no se recompone nada.
 */
@Composable
private fun SeekBar(playhead: Playhead, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val grow = animateFloatAsState(if (focused) 1f else 0f, tween(SEEK_GROW_MS), label = "seek-grow")
    val shown = remember { Animatable(0f) }
    LaunchedEffect(playhead) {
        snapshotFlow { playhead.fraction }.collectLatest { target ->
            // Reproduciendo avanza a pasitos: el muelle, solo para los saltos.
            val jumpMs = abs(target - shown.value) * playhead.durationMs
            if (shown.value == 0f || jumpMs < SEEK_STEP_MS / 2) shown.snapTo(target) else shown.animateTo(target, SeekSpring)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(SEEK_HEIGHT)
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
            .focusable()
            .drawBehind { drawSeek(playhead, shown.value, grow.value) },
    )
}

private fun DrawScope.drawSeek(playhead: Playhead, shown: Float, grow: Float) {
    val tubeHeight = lerp(TUBE_REST, TUBE_FOCUSED, grow).toPx()
    val tube = Rect(Offset(0f, center.y - tubeHeight / 2), Size(size.width, tubeHeight))
    liquidBar(tube, shown, buffered = playhead.bufferedFraction)
    if (playhead.durationMs <= 0) return

    val thumb = Size(lerp(18.dp, 28.dp, grow).toPx(), lerp(12.dp, 18.dp, grow).toPx())
    val reach = MAX_STRETCH.toPx()
    val stretch = ((playhead.fraction - shown) * size.width).coerceIn(-reach, reach)
    val x = (shown * size.width).coerceIn(thumb.width / 2, size.width - thumb.width / 2)
    val left = (x - thumb.width / 2 + minOf(stretch, 0f)).coerceAtLeast(0f)
    val right = (x + thumb.width / 2 + maxOf(stretch, 0f)).coerceAtMost(size.width)
    // Al estirarse adelgaza: el volumen de la gota no cambia.
    val height = thumb.height * (1f - abs(stretch) / reach * THUMB_PINCH)
    val drop = Rect(left, center.y - height / 2, right, center.y + height / 2)
    if (grow > 0f) {
        val halo = drop.inflate(4.dp.toPx() * grow)
        drawRoundRect(AccentGlow, halo.topLeft, halo.size, CornerRadius(halo.height / 2))
    }
    drawRoundRect(Color.White, drop.topLeft, drop.size, CornerRadius(drop.height / 2))
}

/** `55:36 / 1:39:25` y, debajo, `Termina 1:52`. */
@Composable
private fun TimeInfo(playhead: Playhead, modifier: Modifier = Modifier) {
    // La posición se sondea dos veces por segundo; el texto cambia una como mucho.
    val elapsed by remember(playhead) {
        derivedStateOf {
            val position = formatTime(playhead.positionMs)
            if (playhead.durationMs > 0) "$position / ${formatTime(playhead.durationMs)}" else position
        }
    }
    val endsAt by remember(playhead) {
        derivedStateOf {
            val remaining = (playhead.durationMs - playhead.positionMs).coerceAtLeast(0L)
            if (playhead.durationMs > 0) LocalTime.now().plusSeconds(remaining / MS_PER_SECOND).format(END_TIME_FORMAT) else null
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = elapsed, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
        endsAt?.let {
            Text(
                text  = stringResource(R.string.player_ends_at, it),
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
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

private val CHROME_TOP = 24.dp
private val CHROME_BOTTOM = 28.dp
private val CONTROLS_TOP_FADE = 72.dp
private val PLAY_SIZE = 52.dp
private val SKIP_PILL_BOTTOM = 40.dp

private const val OK_HINT_ALPHA = 0.55f

private val LOGO_HEIGHT = 56.dp
private val LOGO_MAX_WIDTH = 320.dp
private val SEEK_HEIGHT = 26.dp
private val TUBE_REST = 6.dp
private val TUBE_FOCUSED = 10.dp
private val MAX_STRETCH = 44.dp
private const val THUMB_PINCH = 0.35f
private const val SEEK_GROW_MS = 160
private val SeekSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 420f)

private val END_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")
