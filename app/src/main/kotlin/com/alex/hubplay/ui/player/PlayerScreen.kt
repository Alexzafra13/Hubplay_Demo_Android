package com.alex.hubplay.ui.player

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.IdleController
import com.alex.hubplay.player.HubplayPlayer
import com.alex.hubplay.player.PlayerState
import com.alex.hubplay.ui.components.LocalVideoFrame
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel:       PlayerViewModel,
    authState:       AuthState,
    okHttpClient:    OkHttpClient,
    idleController:  IdleController,
    onBack:          () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val context = LocalContext.current

    val player = remember { HubplayPlayer(context, authState, okHttpClient) }
    val playerState by player.state.collectAsState()

    KeepScreenAwake(idleController)

    val identOn = rememberIdentOn(ui.hubTv, playerState)
    PlayWhatTheViewModelSays(ui, player, playerState, hold = identOn, viewModel = viewModel)
    StopWhileHidden(player, viewModel, isLive = ui.mode == PlayerMode.Live)

    ReportProgress(player, viewModel, isVod = ui.mode == PlayerMode.Vod)

    val picture = remember { PictureSettings(SubtitleAppearance.load(context)) }

    val isLive = ui.mode == PlayerMode.Live
    // Fallo del stream: el directo avisa al servidor (salud del canal) una
    // vez por canal; el mensaje y "OK para reintentar" valen para los dos.
    ReportLiveFailure(playerState, isLive, ui.liveChannel?.id, viewModel.live::reportLiveFailure)
    VodFailover(viewModel, player, playerState)
    ResumeUnseekable(viewModel, player, playerState, ui.startParams)

    Box(
        modifier         = Modifier
            .fillMaxSize()
            .background(screenBackground(ui))
            .retryOnSelect(
                failed  = { playbackError(playerState, ui) != null },
                onRetry = { if (!viewModel.live.retryHubTv()) player.retry() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val video = remember { mutableStateOf<PlayerView?>(null) }
        VideoView(player, picture, visibility = videoVisibility(ui), onCreated = { video.value = it })

        if (isLive) {
            HubTvCut(ui.hubTv, player.exoPlayer, onCut = viewModel.live::onLiveEnded)
            LiveLayer(viewModel, identOn, positionMs = { player.exoPlayer.currentPosition })
        } else {
            CompositionLocalProvider(LocalVideoFrame provides remember { { video.value?.frame() } }) {
                VodLayer(viewModel, ui, player, playerState, picture, VodSource(authState.serverUrl, okHttpClient), onBack)
            }
        }

        OnlineStatusNote(note = ui.statusNote, error = ui.error, modifier = Modifier.align(Alignment.BottomCenter))

        PlaybackErrorMessage(
            // Online, un fallo pasa solo a la siguiente fuente: sin el aviso de "OK reintenta".
            playerError = onlineAwareError(playbackError(playerState, ui), viewModel.isOnline),
            screenError = ui.error,
            isLive      = isLive,
            serverCode  = playerState.serverCode,
            reconnects  = ui.hubTv != null,
            modifier    = Modifier.align(Alignment.Center),
        )

        // Sin arrancar (VOD), el error ya sale en la pantalla de carga de VodPlayerLayer.
        screenErrorText(ui, isLive)?.let { err ->
            Text(
                text      = err,
                color     = MaterialTheme.colorScheme.error,
                style     = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier  = Modifier.padding(24.dp).align(Alignment.Center),
            )
        }
    }
}

/**
 * Lo elegido en Opciones que afecta a la imagen: el encuadre (de esta
 * reproducción) y el aspecto de los subtítulos (preferencia del aparato).
 */
@Stable
internal class PictureSettings(subtitles: SubtitleAppearance) {
    var fit by mutableStateOf(VideoFit.Fit)
    var subtitles by mutableStateOf(subtitles)
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoView(player: HubplayPlayer, picture: PictureSettings, visibility: Int, onCreated: (PlayerView) -> Unit) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory  = { ctx ->
            PlayerView(ctx).apply {
                this.player = player.exoPlayer
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                // Ni controlador ni rueda de buffering de Media3: el
                // chrome (VOD y directo) es de Compose. El controlador
                // de Media3 nunca recibía las teclas del mando porque el
                // foco lo tenía el árbol de Compose de encima.
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                useController = false
                // La vista no debe quedarse con el foco de las teclas:
                // el mando lo gestiona el chrome de Compose.
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }.also(onCreated)
        },
        update   = { view ->
            view.resizeMode = picture.fit.resizeMode
            view.visibility = visibility
            picture.subtitles.applyTo(view.subtitleView)
        },
    )
}

@Composable
private fun KeepScreenAwake(idleController: IdleController) {
    // While the player is up, the in-app screensaver must stay off: the
    // user IS watching, idle timer would be wrong. Paired with
    // keepScreenOn, which handles the OS-level screensaver / daydream:
    // without it TV boxes return to the launcher after ~5 min mid-movie.
    // En la vista raíz: en los huecos de HubPlay TV la del vídeo se esconde.
    val rootView = LocalView.current
    DisposableEffect(Unit) {
        idleController.setSuspended(true)
        rootView.keepScreenOn = true
        onDispose {
            idleController.setSuspended(false)
            rootView.keepScreenOn = false
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ReportProgress(player: HubplayPlayer, viewModel: PlayerViewModel, isVod: Boolean) {
    // 5s polling loop that feeds the VM's ProgressReporter. The reporter
    // does its own throttling/dedup — we just need to push positions
    // often enough that the 10s write window captures live activity.
    // No-op while not in VOD mode (reporter is null inside the VM).
    LaunchedEffect(isVod) {
        if (!isVod) return@LaunchedEffect
        while (true) {
            val pos = player.exoPlayer.currentPosition
            val dur = player.exoPlayer.duration.let { if (it > 0) it else 0L }
            viewModel.onPlaybackTick(pos, dur, player.exoPlayer.isPlaying)
            delay(PROGRESS_TICK_MS)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Capture the final position BEFORE releasing the player —
            // exoPlayer.currentPosition returns 0 after release().
            val finalPos = player.exoPlayer.currentPosition
            viewModel.onPlaybackDispose(finalPos, player.exoPlayer.duration.coerceAtLeast(0L))
            player.release()
        }
    }
}

/**
 * Re-play whenever startParams changes — covers the first resolve, zapping
 * and lo siguiente de un canal de HubPlay TV, sin rehacer el ExoPlayer.
 */
@OptIn(UnstableApi::class)
@Composable
private fun PlayWhatTheViewModelSays(
    ui:          PlayerUiState,
    player:      HubplayPlayer,
    state:       PlayerState,
    /** HubPlay TV: el vídeo espera listo detrás de la cortinilla. */
    hold:        Boolean,
    viewModel:   PlayerViewModel,
) {
    LaunchedEffect(ui.startParams) {
        val params = ui.startParams
        if (params != null) {
            if (ui.mode == PlayerMode.Live) player.setChannelTracks(params.audioLanguage)
            player.play(params.streamUrl, params.resumePosSec, params.isHls, params.subtitles)
        } else if (ui.hubTv != null) {
            // Hueco o cambio de canal: que no siga sonando lo anterior.
            player.stop()
        }
    }
    LaunchedEffect(ui.startParams, hold) {
        if (ui.hubTv?.params != null) player.exoPlayer.playWhenReady = !hold
    }
    LaunchedEffect(state.isEnded) {
        if (state.isEnded) viewModel.live.onLiveEnded()
    }
    LaunchedEffect(state.error) {
        if (state.error != null) viewModel.live.onLiveFailed(state.errorCode)
    }
    LaunchedEffect(state.isPlaying) {
        if (state.isPlaying) viewModel.live.onLivePlaying()
    }
}

/**
 * Con la app detrás (Inicio, otra app, la tele apagada) no suena nada. Una
 * película se queda en pausa donde iba; un canal, al volver, por donde vaya.
 * El reproductor se para aquí y no por estado: escondida, Compose no pinta.
 */
@OptIn(UnstableApi::class)
@Composable
private fun StopWhileHidden(player: HubplayPlayer, viewModel: PlayerViewModel, isLive: Boolean) {
    val live by rememberUpdatedState(isLive)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var hidden = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                hidden = true
                if (live) player.stop() else player.exoPlayer.pause()
                if (live) viewModel.live.onLiveHidden()
            } else if (event == Lifecycle.Event.ON_START && hidden) {
                hidden = false
                if (live && !viewModel.live.onLiveShown()) player.rejoinLive()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

/**
 * En un hueco de HubPlay TV el tráiler se pinta por debajo de esta
 * pantalla: ni fondo ni la vista del vídeo (su superficie lo taparía).
 */
private fun screenBackground(ui: PlayerUiState): Color = if (ui.hubTv?.isGap == true) Color.Transparent else Color.Black

private fun videoVisibility(ui: PlayerUiState): Int = if (ui.hubTv?.isGap == true) View.INVISIBLE else View.VISIBLE

/** Fallo del vídeo, o canal de HubPlay TV que no se pudo sintonizar. */
private fun playbackError(state: PlayerState, ui: PlayerUiState): String? =
    state.error ?: "HUBTV_TUNE".takeIf { ui.hubTv?.failed == true }

/** Error de pantalla centrado: en directo, o en VOD ya arrancado. */
private fun screenErrorText(ui: PlayerUiState, isLive: Boolean): String? =
    ui.error?.takeIf { isLive || ui.startParams != null }

/**
 * Qué pasó cuando el stream no arranca o se corta. Antes la pantalla se
 * quedaba en negro sin decir nada (el error del reproductor no se pintaba).
 */
@Composable
private fun PlaybackErrorMessage(
    playerError: String?,
    screenError: String?,
    isLive:      Boolean,
    serverCode:  String?,
    /** HubPlay TV: vuelve sola, sin esperar al OK. */
    reconnects:  Boolean,
    modifier:    Modifier = Modifier,
) {
    // El error de la pantalla (no se pudo resolver el item) ya se pinta aparte.
    if (playerError == null || screenError != null) return
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier            = modifier
            .padding(24.dp)
            .background(Color.Black.copy(alpha = ERROR_SCRIM_ALPHA), RoundedCornerShape(16.dp))
            .padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
        Text(
            text      = stringResource(
                when {
                    reconnects -> R.string.hubtv_reconnecting
                    isLive     -> LiveFailure.messageFor(serverCode)
                    else       -> R.string.player_vod_failed
                },
            ),
            style     = MaterialTheme.typography.titleMedium,
            color     = Color.White,
            textAlign = TextAlign.Center,
        )
        Text(
            text      = stringResource(
                if (isLive) R.string.player_live_retry_hint else R.string.player_retry_hint,
            ),
            style     = MaterialTheme.typography.bodyMedium,
            color     = Color.White.copy(alpha = ERROR_HINT_ALPHA),
            textAlign = TextAlign.Center,
            modifier  = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * Si ExoPlayer no puede con el vídeo, el ViewModel sigue por otro camino
 * desde el punto por el que iba: la siguiente fuente (online, que al
 * arrancar quita el aviso) o el servidor convirtiéndolo (catálogo propio).
 */
@OptIn(UnstableApi::class)
@Composable
private fun VodFailover(viewModel: PlayerViewModel, player: HubplayPlayer, state: PlayerState) {
    LaunchedEffect(state.error) {
        if (state.error == null) return@LaunchedEffect
        val positionMs = player.exoPlayer.currentPosition
        if (viewModel.isOnline) {
            viewModel.onOnlinePlayerError(positionMs)
        } else {
            viewModel.onVodPlayerError(state.errorCode, positionMs)
        }
    }
    if (!viewModel.isOnline) return
    LaunchedEffect(state.isPlaying) {
        if (state.isPlaying) viewModel.onOnlinePlaybackStarted()
    }
}

/** Había que empezar a mitad y el fichero no deja saltar: que lo convierta el servidor desde ahí. */
@OptIn(UnstableApi::class)
@Composable
private fun ResumeUnseekable(viewModel: PlayerViewModel, player: HubplayPlayer, state: PlayerState, params: PlayerStartParams?) {
    LaunchedEffect(state.isReady, params) {
        val ownFile = params?.takeIf { !it.isHls && !viewModel.isOnline } ?: return@LaunchedEffect
        if (!state.isReady || ownFile.resumePosSec <= 0 || player.exoPlayer.isCurrentMediaItemSeekable) return@LaunchedEffect
        player.exoPlayer.pause()
        viewModel.convertFrom(ownFile.resumePosSec)
    }
}

private fun onlineAwareError(error: String?, online: Boolean): String? = if (online) null else error

@Composable
private fun OnlineStatusNote(note: String?, error: String?, modifier: Modifier = Modifier) {
    if (note == null || error != null) return
    Text(
        text      = note,
        style     = MaterialTheme.typography.bodyMedium,
        color     = Color.White,
        textAlign = TextAlign.Center,
        modifier  = modifier
            .padding(bottom = 48.dp)
            .background(Color.Black.copy(alpha = ERROR_SCRIM_ALPHA), RoundedCornerShape(12.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

/** En directo, avisa al servidor del fallo del canal en curso (una vez por canal). */
@Composable
private fun ReportLiveFailure(
    state:     PlayerState,
    isLive:    Boolean,
    channelId: String?,
    report:    (Int?, String?) -> Unit,
) {
    LaunchedEffect(state.errorCode, channelId, isLive) {
        if (isLive && state.error != null) report(state.errorCode, state.error)
    }
}

/** Con el stream caído, OK (centro o Enter) reintenta en vez de llegar al chrome. */
private fun Modifier.retryOnSelect(failed: () -> Boolean, onRetry: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        val select = event.key == Key.DirectionCenter || event.key == Key.Enter
        if (select && event.type == KeyEventType.KeyDown && failed()) {
            onRetry()
            true
        } else {
            false
        }
    }

/** Cada cuánto se le pasa la posición al ProgressReporter (él decide cuándo enviarla). */
private const val PROGRESS_TICK_MS = 5_000L
private const val ERROR_SCRIM_ALPHA = 0.7f
private const val ERROR_HINT_ALPHA = 0.75f
