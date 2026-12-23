package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.alex.hubplay.player.PlayerState
import kotlinx.coroutines.delay

// ═══════════════════════════════════════════════════════════════════════════
//  Chrome del reproductor de VOD (películas y episodios), todo en Compose.
//
//  Antes el chrome era el PlayerControlView de Media3 centrado en pantalla:
//  en TV el foco del mando lo tenían los botones de Compose de encima y las
//  teclas nunca llegaban al controlador ("toco botones y no hace nada").
//
//   ┌──────────────────────────────────────────────────────────────────┐
//   │                                                        ◌ (buffer)│
//   │                                                                  │
//   │                                                                  │
//   │  LOGO / Título                                                   │
//   │  Serie · T1 · E3                                                 │
//   │  ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░  │
//   │  55:36                                    1:39:25 · Termina 1:52 │
//   │  (⏸) (↺10) (↻10) (⏭) (CC)                                        │
//   └──────────────────────────────────────────────────────────────────┘
//
//  - Mientras carga: el backdrop del item con el título y una línea de
//    progreso fina, nada de spinner grande en el centro.
//  - Chrome oculto: ← → saltan ±30 s (y lo enseñan), OK lo enseña,
//    Play/Pause del mando alterna. Visible: el foco va a los botones,
//    ← → en la barra saltan, Back lo oculta; se oculta solo a los 4,5 s
//    mientras reproduce (en pausa se queda).
// ═══════════════════════════════════════════════════════════════════════════

/** Lo que el chrome necesita del item; las URLs ya absolutas. */
@androidx.compose.runtime.Immutable
@Suppress("LongParameterList") // contenedor de datos del chrome, todo con nombre
class VodChromeInfo(
    val title:       String?,
    val subtitle:    String?,
    val backdropUrl: String?,
    val logoUrl:     String?,
    val hasNext:     Boolean,
    /** Intro / resumen / créditos que se pueden saltar. */
    val skipSegments: List<SkipSegment> = emptyList(),
    /** Miniaturas de la barra (null = el servidor no tiene / aún las genera). */
    val trickplay:    TrickplayInfo? = null,
    /** No se pudo arrancar (online sin fuentes…): sale en la pantalla de carga, en lugar de la línea. */
    val loadError:    String? = null,
)

/** Acciones del chrome hacia la pantalla. */
@androidx.compose.runtime.Immutable
class VodChromeActions(
    val onOpenAudio:     () -> Unit,
    val onOpenSubtitles: () -> Unit,
    val onNextEpisode:   () -> Unit,
    /** Menú Opciones (velocidad, imagen, capítulos, información). */
    val onOpenOptions:   () -> Unit = {},
)

@Composable
fun VodPlayerLayer(
    info:        VodChromeInfo,
    /** Posición y saltos en tiempo de película. */
    clock:       VodClock,
    playerState: PlayerState,
    preparing:   Boolean,
    actions:     VodChromeActions,
    /** Hoja de audio/subtítulos abierta: el chrome no se oculta y, al cerrarla, el foco vuelve al icono. */
    sheetOpen:   Boolean = false,
    /** Hoja de miniaturas ya descargada (ver [rememberTrickplaySprite]). */
    sprite:      TrickplaySprite? = null,
) {
    var visible by remember { mutableStateOf(true) }
    var lastInteractionAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    fun touch() { lastInteractionAt = System.currentTimeMillis() }

    // Auto-ocultar solo mientras reproduce: en pausa el usuario quiere ver
    // dónde está.
    LaunchedEffect(sheetOpen) { if (!sheetOpen) touch() }
    LaunchedEffect(lastInteractionAt, visible, playerState.isPlaying, sheetOpen) {
        if (!visible || !playerState.isPlaying || sheetOpen) return@LaunchedEffect
        val target = lastInteractionAt + AUTO_HIDE_MS
        delay((target - System.currentTimeMillis()).coerceAtLeast(0L))
        if (System.currentTimeMillis() >= lastInteractionAt + AUTO_HIDE_MS) visible = false
    }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        runCatching { if (visible) playFocus.requestFocus() else rootFocus.requestFocus() }
    }

    // El primer frame real: hasta entonces se ve el backdrop, no el negro.
    var firstFrameShown by remember(info.title) { mutableStateOf(false) }
    LaunchedEffect(playerState.isReady) { if (playerState.isReady) firstFrameShown = true }
    val showBackdrop = preparing || !firstFrameShown

    val scrub = remember { ScrubState() }
    val seek = { deltaMs: Long -> scrub.mark(clock.seekBy(deltaMs)) }
    val togglePlay = { clock.togglePlay() }

    val skipState = rememberActiveSkip(info, clock)
    val skip = { segment: SkipSegment ->
        if (segment.kind == SkipKind.Outro && info.hasNext) actions.onNextEpisode() else clock.seekTo(segment.endMs)
        skipState.value = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // Chrome oculto + "Saltar intro" en pantalla: OK salta (como
                // Netflix/Jellyfin) en vez de enseñar los controles.
                if (skipOnOk(event, skipState.value.takeIf { !visible }, skip)) return@onPreviewKeyEvent true
                handleKey(
                    event      = event,
                    visible    = visible,
                    seek       = seek,
                    togglePlay = togglePlay,
                    show       = {
                        visible = true
                        touch()
                    },
                    hide       = {
                        visible = false
                        touch()
                    },
                )
            },
    ) {
        val waiting = playerState.isBuffering || clock.pendingMs != null
        LoadingAndBuffering(info = info, showBackdrop = showBackdrop, buffering = waiting, error = info.loadError)
        SkipPill(segment = skipState.value.takeIf { !visible && !showBackdrop })
        TrickplayThumb(scrub, info.trickplay, sprite) { clock.durationMs }
        ChromeOverlay(
            state       = ChromeVisibility(
                shown     = visible && !showBackdrop,
                sheetOpen = sheetOpen,
                skip      = skipState.value,
                onSkip    = skip,
            ),
            info        = info,
            clock       = clock,
            playerState = playerState,
            playFocus   = playFocus,
            actions     = actions,
            callbacks   = ControlsCallbacks(
                onSeek = { delta ->
                    seek(delta)
                    touch()
                },
                onTogglePlay = {
                    togglePlay()
                    touch()
                },
                onInteract = ::touch,
            ),
        )
    }
}

/** Tramo saltable en curso (intro, resumen, créditos con siguiente), sondeado cada medio segundo. */
@Composable
private fun rememberActiveSkip(info: VodChromeInfo, clock: VodClock): androidx.compose.runtime.MutableState<SkipSegment?> {
    val state = remember { mutableStateOf<SkipSegment?>(null) }
    LaunchedEffect(info.skipSegments, info.hasNext, clock) {
        state.value = null
        if (info.skipSegments.isEmpty()) return@LaunchedEffect
        while (true) {
            state.value = PlayerExtras.activeSkip(info.skipSegments, clock.positionMs, info.hasNext)
            delay(SKIP_POLL_MS)
        }
    }
    return state
}

/** OK con un tramo saltable pendiente: salta y consume la tecla. */
private fun skipOnOk(event: KeyEvent, pending: SkipSegment?, skip: (SkipSegment) -> Unit): Boolean {
    val ok = event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)
    if (!ok || pending == null) return false
    skip(pending)
    return true
}

/** Si el chrome se ve y si hay una hoja (audio/subtítulos) abierta encima. */
internal class ChromeVisibility(
    val shown:     Boolean,
    val sheetOpen: Boolean,
    /** Tramo saltable en curso: con el chrome visible es un botón más de la fila. */
    val skip:      SkipSegment? = null,
    val onSkip:    (SkipSegment) -> Unit = {},
)

/** Título arriba a la izquierda y controles abajo, con sus fundidos. */
@Composable
private fun BoxScope.ChromeOverlay(
    state:       ChromeVisibility,
    info:        VodChromeInfo,
    clock:       VodClock,
    playerState: PlayerState,
    playFocus:   FocusRequester,
    actions:     VodChromeActions,
    callbacks:   ControlsCallbacks,
) {
    // Ocultar: el logo se va hacia arriba mientras los controles bajan,
    // se desvanecen y se encogen un pelín (como si se apagaran). Mostrar:
    // suben con frenada suave.
    val shown = state.shown
    AnimatedVisibility(
        visible  = shown,
        enter    = fadeIn(animationSpec = tween(FADE_IN_MS)) +
            slideInVertically(animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing)) { -it / SLIDE_FRACTION },
        exit     = fadeOut(animationSpec = tween(HIDE_MS)) +
            slideOutVertically(animationSpec = tween(HIDE_MS, easing = FastOutLinearInEasing)) { -it / SLIDE_FRACTION },
        modifier = Modifier.align(Alignment.TopStart),
    ) {
        TopTitle(info = info)
    }
    AnimatedVisibility(
        visible  = shown,
        enter    = fadeIn(animationSpec = tween(FADE_IN_MS)),
        exit     = fadeOut(animationSpec = tween(HIDE_MS)),
        modifier = Modifier.align(Alignment.TopEnd),
    ) {
        ClockCorner()
    }
    AnimatedVisibility(
        visible  = shown,
        enter    = fadeIn(animationSpec = tween(FADE_IN_MS)) +
            slideInVertically(animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it / SLIDE_FRACTION },
        exit     = fadeOut(animationSpec = tween(HIDE_MS)) +
            slideOutVertically(animationSpec = tween(HIDE_MS, easing = FastOutLinearInEasing)) { it / SLIDE_FRACTION } +
            scaleOut(animationSpec = tween(HIDE_MS), targetScale = HIDE_SCALE, transformOrigin = TransformOrigin(0f, 1f)),
        modifier = Modifier.align(Alignment.BottomStart),
    ) {
        ControlsBlock(
            info        = info,
            clock       = clock,
            playerState = playerState,
            playFocus   = playFocus,
            actions     = actions,
            callbacks   = callbacks,
            state       = state,
        )
    }
}

/**
 * Teclas con el chrome oculto: ← → saltan y lo enseñan, OK/↑/↓ lo enseñan,
 * Play/Pause alterna. Con el chrome visible: Back lo oculta (se consume
 * aquí, no vía BackHandler, para que el orden de registro no importe),
 * Play/Pause alterna, y el resto refresca el temporizador y sigue su curso
 * hacia el control enfocado.
 */
@Suppress("ReturnCount")
private fun handleKey(
    event:      KeyEvent,
    visible:    Boolean,
    seek:       (Long) -> Unit,
    togglePlay: () -> Unit,
    show:       () -> Unit,
    hide:       () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val isPlayPause = event.key == Key.MediaPlayPause || event.key == Key.MediaPlay || event.key == Key.MediaPause
    if (isPlayPause) {
        togglePlay()
        show()
        return true
    }
    if (visible) {
        if (event.key == Key.Back) {
            hide()
            return true
        }
        show()
        return false
    }
    val seekDelta = when (event.key) {
        Key.DirectionLeft  -> -SEEK_STEP_MS
        Key.DirectionRight -> SEEK_STEP_MS
        else               -> 0L
    }
    val shows = seekDelta != 0L || event.key in SHOW_KEYS
    if (!shows) return false
    if (seekDelta != 0L) seek(seekDelta)
    show()
    return true
}

private const val AUTO_HIDE_MS = 4_500L

internal const val SEEK_STEP_MS = 30_000L

/** Teclas que, con el chrome oculto, solo lo enseñan. */
private val SHOW_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionUp, Key.DirectionDown)

internal const val FADE_IN_MS = 240
private const val SLIDE_MS = 320
internal const val HIDE_MS = 380
private const val SLIDE_FRACTION = 4
private const val HIDE_SCALE = 0.96f

private const val SKIP_POLL_MS = 500L
