package com.alex.hubplay.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay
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

/**
 * Live-mode overlay + input layer. A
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
internal fun LiveLayer(
    viewModel:  PlayerViewModel,
    /** La cortinilla de HubPlay TV ya dice el canal y el programa: sin rótulos encima. */
    identOn:    Boolean,
    positionMs: () -> Long,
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
                        viewModel.live.surfChannel(-1)
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionDown -> {
                        viewModel.live.surfChannel(+1)
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionLeft -> {
                        viewModel.live.toggleFavorite()
                        chromeState = ChromeState.Visible
                        true
                    }
                    Key.DirectionCenter,
                    Key.Enter,
                    Key.NumPadEnter -> {
                        chromeState = if (chromeState == ChromeState.Hidden) ChromeState.Visible else ChromeState.Hidden
                        true
                    }
                    else -> false
                }
            },
    ) {
        val chrome = chromeState != ChromeState.Hidden && !identOn
        HubTvLayers(ui, identOn, chrome, positionMs)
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
