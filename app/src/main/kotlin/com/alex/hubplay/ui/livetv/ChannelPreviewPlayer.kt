package com.alex.hubplay.ui.livetv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStarted
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LocalIdleController
import com.alex.hubplay.data.LocalStreamSessions
import com.alex.hubplay.data.StreamSessions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient

/**
 * Vista previa en directo de un canal, con sonido: moverse por la lista se
 * siente como zapear. La usan el panel derecho de TV en directo e Inicio.
 *
 * Reglas para no castigar al servidor ni a la tele:
 *
 *  1. **Espera de 1,2 s**: solo se abre el stream cuando el foco se ha
 *     parado. Pasar rápido por la lista no crea sesiones de transmux.
 *  2. **Un solo ExoPlayer**: al cambiar de canal se cambia la fuente.
 *  3. **Mismo OkHttp autenticado** que el reproductor (el HLS es privado).
 *  4. **Solo con la app delante**: al salir (HOME) se para y se da de baja
 *     del canal; al volver arranca otra vez.
 *  5. **Se calla con el salvapantallas** y vuelve al pulsar algo. Mientras
 *     se ve, el salvapantallas (el nuestro y el de la tele) espera más.
 *  6. **Sin marco propio**: fondo, recorte y degradados los pone quien la usa.
 *
 * Nunca abre el canal a pantalla completa por su cuenta: eso es cosa de OK.
 */
@OptIn(UnstableApi::class)
@Composable
fun ChannelPreviewPlayer(
    channel:      LiveChannel?,
    authState:    AuthState,
    okHttpClient: OkHttpClient,
    enabled:      Boolean = true,
    modifier:     Modifier = Modifier,
    fallback:     @Composable () -> Unit,
) {
    val context = LocalContext.current
    val sessions = LocalStreamSessions.current

    val controller = remember(authState.serverUrl, okHttpClient) {
        PreviewController(context, authState, okHttpClient, sessions)
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    val state by controller.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val returns = rememberReturns(controller, lifecycle)

    val asleep = rememberAsleep(isPlaying = state is PreviewState.Playing)

    LaunchedEffect(channel?.id, enabled, returns, asleep) {
        if (!enabled || channel == null || asleep) {
            controller.stop()
            return@LaunchedEffect
        }
        delay(DEBOUNCE_MS)
        lifecycle.withStarted { controller.play(channel) }
    }

    Box(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize()) { fallback() }

        AnimatedVisibility(
            visible  = state is PreviewState.Playing,
            enter    = fadeIn(animationSpec = tween(220)),
            exit     = fadeOut(animationSpec = tween(160)),
            modifier = Modifier.fillMaxSize(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory  = { ctx ->
                    PlayerView(ctx).apply {
                        player        = controller.exoPlayer
                        useController = false
                        keepScreenOn  = true
                        setKeepContentOnPlayerReset(true)
                        resizeMode    = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
            )
        }
    }
}

/** Si está puesto el salvapantallas; con el canal en marcha, le pide que espere más. */
@Composable
private fun rememberAsleep(isPlaying: Boolean): Boolean {
    val idle = LocalIdleController.current ?: return false
    DisposableEffect(idle, isPlaying) {
        idle.setPreviewing(isPlaying)
        onDispose { idle.setPreviewing(false) }
    }
    val asleep by remember(idle) { idle.state.map { it.isIdle }.distinctUntilChanged() }.collectAsState(initial = false)
    return asleep
}

/**
 * Para la vista previa cuando la pantalla deja de verse y cuenta las veces
 * que vuelve, para arrancarla otra vez. Suelta el canal con margen: también
 * pasa por aquí al abrir el reproductor, que hereda la sesión.
 */
@OptIn(UnstableApi::class)
@Composable
private fun rememberReturns(controller: PreviewController, lifecycle: Lifecycle): Int {
    var returns by remember { mutableIntStateOf(0) }
    DisposableEffect(controller, lifecycle) {
        var hidden = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                hidden = true
                controller.stop(StreamSessions.LEAVE_GRACE_MS)
            } else if (event == Lifecycle.Event.ON_START && hidden) {
                hidden = false
                returns++
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return returns
}

// ─── Controller ──────────────────────────────────────────────────────────────

@UnstableApi
private class PreviewController(
    context:   android.content.Context,
    private val authState: AuthState,
    okHttpClient: OkHttpClient,
    private val sessions: StreamSessions?,
) {
    /**
     * Viewer de esta vista previa en el transmux del canal. Al cambiar de
     * canal se da de baja del anterior al momento; al desmontar (abrir el
     * reproductor a pantalla completa) con margen, para que el reproductor
     * se una antes y herede la sesión ya caliente.
     */
    private val viewerId = StreamSessions.newViewerId()

    // Same auto-refreshing OkHttp the rest of the app uses — so a
    // token expiry mid-preview doesn't silently freeze the thumbnail.
    private val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        .setUserAgent("HubPlay-Android/0.1.0 preview")

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        // Audio enabled — the preview plays with sound so navigating
        // the grid feels like channel-surfing on a real TV. User
        // controls volume with the remote.
        playWhenReady = true
        repeatMode    = Player.REPEAT_MODE_OFF
    }

    private val _state = MutableStateFlow<PreviewState>(PreviewState.Idle)
    val state = _state.asStateFlow()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.value = when (playbackState) {
                    Player.STATE_BUFFERING -> PreviewState.Loading
                    Player.STATE_READY     -> PreviewState.Playing
                    Player.STATE_ENDED     -> PreviewState.Idle
                    Player.STATE_IDLE      -> currentIdleState()
                    else                   -> PreviewState.Idle
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                _state.value = PreviewState.Error(error.errorCodeName)
            }
        })
    }

    private fun currentIdleState(): PreviewState =
        if (_state.value is PreviewState.Error) _state.value else PreviewState.Idle

    private var currentChannelId: String? = null

    fun play(channel: LiveChannel) {
        if (currentChannelId == channel.id && _state.value is PreviewState.Playing) return
        currentChannelId?.takeIf { it != channel.id }?.let { sessions?.leaveChannel(it, viewerId) }
        currentChannelId = channel.id
        _state.value = PreviewState.Loading
        val absoluteUrl = absolutize(StreamSessions.channelStreamPath(channel.id, viewerId))
        val mediaItem = MediaItem.fromUri(absoluteUrl)
        val source = HlsMediaSource.Factory(httpFactory).createMediaSource(mediaItem)
        exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
    }

    fun stop(leaveDelayMs: Long = 0L) {
        currentChannelId?.let { sessions?.leaveChannel(it, viewerId, leaveDelayMs) }
        currentChannelId = null
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _state.value = PreviewState.Idle
    }

    fun release() {
        currentChannelId?.let { sessions?.leaveChannel(it, viewerId, StreamSessions.LEAVE_GRACE_MS) }
        currentChannelId = null
        exoPlayer.release()
    }

    private fun absolutize(path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = authState.serverUrl?.trimEnd('/') ?: return path
        val clean = if (path.startsWith("/")) path else "/$path"
        return "$base$clean"
    }
}

private sealed class PreviewState {
    object Idle    : PreviewState()
    object Loading : PreviewState()
    object Playing : PreviewState()
    data class Error(val code: String) : PreviewState()
}

private const val DEBOUNCE_MS = 1_200L
