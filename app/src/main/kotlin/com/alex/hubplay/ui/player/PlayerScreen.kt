package com.alex.hubplay.ui.player

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.alex.hubplay.data.withImageWidth
import com.alex.hubplay.player.HubplayPlayer
import com.alex.hubplay.player.PlayerState
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.time.Instant

/**
 * Two-state chrome model for the live mode:
 *
 *  - **Hidden**  — only the video.
 *  - **Visible** — top + bottom dim overlays, channel + programme info.
 *                  Auto-collapses to Hidden after [AUTO_HIDE_MS] of no
 *                  input.
 *
 * D-pad UP/DOWN performs an *instant zap* to the previous/next channel
 * (the chrome briefly reappears so the user sees the new channel
 * name). BACK exits the chrome first, then the player.
 */
private enum class ChromeState { Hidden, Visible }

private const val AUTO_HIDE_MS = 4_500L
private const val MS_PER_SECOND = 1_000L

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

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel:       PlayerViewModel,
    authState:       AuthState,
    okHttpClient:    OkHttpClient,
    idleController:  com.alex.hubplay.data.IdleController,
    onBack:          () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val context = LocalContext.current

    val player = remember { HubplayPlayer(context, authState, okHttpClient) }
    val playerState by player.state.collectAsState()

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

    val identOn = rememberIdentOn(ui.hubTv, playerState)
    PlayWhatTheViewModelSays(ui, player, playerState, hold = identOn, viewModel = viewModel)
    StopWhileHidden(player, viewModel, isLive = ui.mode == PlayerMode.Live)

    // 5s polling loop that feeds the VM's ProgressReporter. The reporter
    // does its own throttling/dedup — we just need to push positions
    // often enough that the 10s write window captures live activity.
    // No-op while not in VOD mode (reporter is null inside the VM).
    LaunchedEffect(ui.mode) {
        if (ui.mode != PlayerMode.Vod) return@LaunchedEffect
        while (true) {
            val pos = player.exoPlayer.currentPosition
            val dur = player.exoPlayer.duration.let { if (it > 0) it else 0L }
            viewModel.onPlaybackTick(pos, dur, player.exoPlayer.isPlaying)
            kotlinx.coroutines.delay(5_000L)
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

    // Encuadre elegido en Opciones; se aplica al PlayerView en `update`.
    var fit by remember { mutableStateOf(VideoFit.Fit) }
    // Tamaño y estilo de subtítulos: preferencia del aparato (Opciones).
    var subtitleLook by remember { mutableStateOf(SubtitleAppearance.load(context)) }

    val isLive = ui.mode == PlayerMode.Live
    // Fallo del stream: el directo avisa al servidor (salud del canal) una
    // vez por canal; el mensaje y "OK para reintentar" valen para los dos.
    ReportLiveFailure(playerState, isLive, ui.liveChannel?.id, viewModel::reportLiveFailure)
    VodFailover(viewModel, player, playerState)

    Box(
        modifier         = Modifier
            .fillMaxSize()
            .background(screenBackground(ui))
            .retryOnSelect(
                failed  = { playbackError(playerState, ui) != null },
                onRetry = { if (!viewModel.retryHubTv()) player.retry() },
            ),
        contentAlignment = Alignment.Center,
    ) {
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
                }
            },
            update   = { view ->
                view.resizeMode = fit.resizeMode
                view.visibility = videoVisibility(ui)
                subtitleLook.applyTo(view.subtitleView)
            },
        )

        if (isLive) {
            LiveLayer(
                viewModel   = viewModel,
                identOn     = identOn,
                remainingMs = { player.exoPlayer.duration - player.exoPlayer.currentPosition },
            )
        } else {
            // Salir con Back: se compone ANTES del chrome para que el
            // BackHandler del chrome (ocultarlo) gane mientras esté visible.
            BackHandler(onBack = onBack)

            // Audio + subtitle picker — only relevant for VOD HLS (live
            // IPTV streams typically expose a single audio track).
            var trackSection by remember { mutableStateOf<TrackSection?>(null) }
            var optionsOpen by remember { mutableStateOf(false) }
            val server = authState.serverUrl
            val info = rememberVodChromeInfo(ui, server)
            val clock = rememberVodClock(player.exoPlayer, ui.timeline, ui.startParams, viewModel::seekOnline)
            VodPlayerLayer(
                info        = info,
                clock       = clock,
                playerState = playerState,
                preparing   = ui.startParams == null,
                sheetOpen   = trackSection != null || optionsOpen,
                sprite      = rememberTrickplaySprite(ui.trickplay, server, okHttpClient),
                actions     = VodChromeActions(
                    onOpenAudio     = { trackSection = TrackSection.Audio },
                    onOpenSubtitles = { trackSection = TrackSection.Subtitles },
                    onNextEpisode = {
                        val durMs = player.exoPlayer.duration
                        viewModel.playNextEpisode(if (durMs > 0) durMs / MS_PER_SECOND else 0L)
                    },
                    onOpenOptions = { optionsOpen = true },
                ),
            )
            VodOptions(
                open      = optionsOpen,
                player    = player.exoPlayer,
                state     = PlayerOptionsState(
                    fit          = fit,
                    chapters     = ui.chapters,
                    method       = ui.streamMethod,
                    subtitles    = subtitleLook,
                    hasSubtitles = ui.subtitleTracks.isNotEmpty(),
                    sources      = ui.sources,
                    source       = ui.source,
                ),
                onFit     = { fit = it },
                onSubtitles = { look ->
                    subtitleLook = look
                    look.save(context)
                },
                onDismiss = { optionsOpen = false },
                onSource  = { index -> viewModel.selectSource(index, player.exoPlayer.currentPosition) },
            )
            trackSection?.let { section ->
                TrackSelectionSheet(
                    player                 = player.exoPlayer,
                    onDismiss              = { trackSection = null },
                    section                = section,
                    server                 = ServerTracks(
                        audio            = ui.audioTracks,
                        selectedAudio    = ui.selectedAudio,
                        subtitles        = ui.subtitleTracks,
                        selectedSubtitle = ui.selectedSubtitle,
                    ),
                    onSelectServerAudio    = { ordinal ->
                        viewModel.selectAudio(ordinal, positionSec = player.exoPlayer.currentPosition / MS_PER_SECOND)
                    },
                    onSelectServerSubtitle = { ordinal ->
                        viewModel.selectSubtitle(ordinal, positionSec = player.exoPlayer.currentPosition / MS_PER_SECOND)
                    },
                )
            }
            // Subtítulos: el de texto elegido es una pista aparte (WebVTT) que
            // se localiza por su Format.id; sin elección el texto va apagado,
            // también el que el fichero traiga marcado por defecto. Con burn-in
            // el subtítulo ya viene dentro del vídeo y el texto sigue apagado.
            if (ui.subtitleTracks.isNotEmpty()) {
                LaunchedEffect(ui.activeSubtitleId, ui.startParams, playerState.isReady) {
                    applySubtitleSelection(player.exoPlayer, ui.activeSubtitleId)
                }
            }
            // Direct play: el fichero lleva todas las pistas, la elegida se
            // aplica en ExoPlayer (N-ésimo grupo de audio) cuando hay pistas.
            LaunchedEffect(ui.directAudioOrdinal, playerState.isReady) {
                val ordinal = ui.directAudioOrdinal ?: return@LaunchedEffect
                val exo = player.exoPlayer
                val group = exo.currentTracks.groups
                    .filter { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
                    .getOrNull(ordinal) ?: return@LaunchedEffect
                exo.trackSelectionParameters = exo.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
            }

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
            if (playerState.isEnded && nextEpisode != null && !autoPlayDismissed) {
                NextEpisodeOverlay(
                    next      = nextEpisode,
                    onPlayNow = {
                        val durMs = player.exoPlayer.duration
                        viewModel.playNextEpisode(if (durMs > 0) durMs / MS_PER_SECOND else 0L)
                    },
                    onCancel  = { autoPlayDismissed = true },
                    modifier  = Modifier.align(Alignment.BottomEnd),
                )
                BackHandler { autoPlayDismissed = true }
            }
        }

        OnlineStatusNote(note = ui.statusNote, error = ui.error, modifier = Modifier.align(Alignment.BottomCenter))

        PlaybackErrorMessage(
            // Online, un fallo pasa solo a la siguiente fuente: sin el aviso de "OK reintenta".
            playerError = onlineAwareError(playbackError(playerState, ui), viewModel.isOnline),
            screenError = ui.error,
            isLive      = isLive,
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
 * Activa en ExoPlayer la pista de texto cuyo `Format.id` es [wantedId]
 * (la carga aparte de [HubplayPlayer.play]) o apaga el texto si es null o
 * la pista aún no está anunciada (antes de READY; se vuelve a intentar).
 */
@OptIn(UnstableApi::class)
private fun applySubtitleSelection(exo: androidx.media3.exoplayer.ExoPlayer, wantedId: String?) {
    val textGroups = exo.currentTracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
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
        .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_TEXT)
        .apply {
            if (group != null) {
                setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
            }
        }
        .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, group == null)
        .build()
}

/**
 * Live-mode overlay + input layer. Lives inside the PlayerScreen as a
 * separate Composable so the shared elements (buffering / error) stay
 * mode-agnostic in the parent.
 *
 * Owns:
 *  - The chrome Hidden/Visible state machine + the auto-hide timer
 *  - D-pad key handling:
 *      UP/DOWN  → instant zap (previous / next channel)
 *      OK       → toggle chrome visibility
 *  - The BackHandler that "peels" the chrome off before exiting the
 *    player
 */
@Composable
private fun LiveLayer(
    viewModel:   PlayerViewModel,
    /** La cortinilla de HubPlay TV ya dice el canal y el programa: sin rótulos encima. */
    identOn:     Boolean,
    remainingMs: () -> Long,
) {
    val ui by viewModel.ui.collectAsState()

    var chromeState by remember { mutableStateOf(ChromeState.Visible) }
    var lastInteractionAt by remember { mutableStateOf(System.currentTimeMillis()) }
    fun touch() {
        lastInteractionAt = System.currentTimeMillis()
    }

    LaunchedEffect(lastInteractionAt, chromeState) {
        if (chromeState == ChromeState.Hidden) return@LaunchedEffect
        val target = lastInteractionAt + AUTO_HIDE_MS
        val wait = (target - System.currentTimeMillis()).coerceAtLeast(0L)
        delay(wait)
        if (System.currentTimeMillis() >= lastInteractionAt + AUTO_HIDE_MS) {
            chromeState = ChromeState.Hidden
        }
    }

    BackHandler(enabled = chromeState != ChromeState.Hidden) {
        chromeState = ChromeState.Hidden
        touch()
    }

    val keyFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { keyFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(keyFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                touch()
                when (event.key) {
                    Key.DirectionUp -> {
                        viewModel.surfChannel(-1)
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionDown -> {
                        viewModel.surfChannel(+1)
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionLeft -> {
                        viewModel.toggleFavorite()
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionCenter,
                    Key.Enter,
                    Key.NumPadEnter -> {
                        chromeState = if (chromeState == ChromeState.Hidden)
                            ChromeState.Visible
                        else
                            ChromeState.Hidden
                        true
                    }
                    else -> false
                }
            },
    ) {
        val chrome = chromeState != ChromeState.Hidden && !identOn
        HubTvLayers(ui, identOn, chrome, remainingMs)
        LivePlayerChrome(
            visible           = chrome,
            channel           = ui.liveChannel,
            title             = ui.title,
            nowProgram        = ui.nowProgram(),
            nextProgram       = ui.nextProgram(),
            nowInstant        = Instant.ofEpochMilli(ui.nowEpoch),
            channelPosition   = ui.currentChannelPosition,
            totalChannels     = ui.libraryChannels.size,
            isFavorite        = ui.isCurrentChannelFavorite,
        )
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
        if (state.isEnded) viewModel.onLiveEnded()
    }
    LaunchedEffect(state.error) {
        if (state.error != null) viewModel.onLiveFailed(state.errorCode)
    }
    LaunchedEffect(state.isPlaying) {
        if (state.isPlaying) viewModel.onLivePlaying()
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
                if (live) viewModel.onLiveHidden()
            } else if (event == Lifecycle.Event.ON_START && hidden) {
                hidden = false
                if (live && !viewModel.onLiveShown()) player.rejoinLive()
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

/** Error de pantalla centrado: en directo, o en VOD ya arrancado. */
private fun screenErrorText(ui: PlayerUiState, isLive: Boolean): String? =
    ui.error?.takeIf { isLive || ui.startParams != null }

/** Menú Opciones del VOD, solo mientras está abierto. */
@Composable
private fun VodOptions(
    open:        Boolean,
    player:      androidx.media3.exoplayer.ExoPlayer,
    state:       PlayerOptionsState,
    onFit:       (VideoFit) -> Unit,
    onSubtitles: (SubtitleAppearance) -> Unit,
    onDismiss:   () -> Unit,
    onSource:    (Int) -> Unit,
) {
    if (open) {
        PlayerOptionsSheet(
            player      = player,
            state       = state,
            onFit       = onFit,
            onSubtitles = onSubtitles,
            onDismiss   = onDismiss,
            onSource    = onSource,
        )
    }
}

/**
 * Qué pasó cuando el stream no arranca o se corta. Antes la pantalla se
 * quedaba en negro sin decir nada (el error del reproductor no se pintaba).
 */
@Composable
private fun PlaybackErrorMessage(
    playerError: String?,
    screenError: String?,
    isLive:      Boolean,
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
                    isLive     -> R.string.player_live_unavailable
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
    state:     com.alex.hubplay.player.PlayerState,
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

private const val ERROR_SCRIM_ALPHA = 0.7f
private const val ERROR_HINT_ALPHA = 0.75f
