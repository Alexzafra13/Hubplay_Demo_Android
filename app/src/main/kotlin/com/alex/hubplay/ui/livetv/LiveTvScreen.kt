package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary
import okhttp3.OkHttpClient

/** Pantallas a las que se sale desde TV en directo. */
@Immutable
class LiveTvShortcuts(
    val onOpenGuide:       () -> Unit = {},
    val onReorderChannels: () -> Unit = {},
    val onOpenSettings:    () -> Unit = {},
)

/** Lo que la pantalla le pide al ViewModel. */
@Immutable
class LiveTvActions(
    val onFocusChannel:   (LiveChannel) -> Unit = {},
    /** El canal y los de su sección: por ellos se zapea. */
    val onPlay:           (LiveChannel, List<LiveChannel>) -> Unit = { _, _ -> },
    val onToggleFavorite: (LiveChannel) -> Unit = {},
    val onRetry:          () -> Unit = {},
    /** Canales a la vista: se pide su guía. */
    val onShow:           (List<String>) -> Unit = {},
)

/**
 * TV en directo, con la estructura de Plex ([LiveTvBoard]): arriba la ficha
 * de lo enfocado y el canal puesto en vídeo; debajo, categorías y canales.
 * El vídeo no cambia al moverse, solo al abrir otro canal con OK.
 */
@Composable
fun LiveTvScreen(
    viewModel:     LiveTvViewModel,
    authState:     AuthState,
    okHttpClient:  OkHttpClient,
    onPlayChannel: (String) -> Unit,
    onTabSelected: (Tab) -> Unit,
    shortcuts:     LiveTvShortcuts = LiveTvShortcuts(),
) {
    val ui by viewModel.ui.collectAsState()
    val play by rememberUpdatedState(onPlayChannel)
    val actions = remember(viewModel) {
        LiveTvActions(
            onFocusChannel   = { viewModel.setFocusedChannel(it.id) },
            onPlay           = { channel, section ->
                viewModel.open(channel.id, section.map { it.id })
                play(channel.id)
            },
            onToggleFavorite = { viewModel.toggleFavorite(it.id) },
            onRetry          = viewModel::load,
            onShow           = viewModel::showGuide,
        )
    }
    // Lo visto desde otro aparato; lo de este ya lo cuenta el reproductor.
    LaunchedEffect(viewModel) { viewModel.refreshRecents() }
    TvShell(
        selectedTab     = Tab.LiveTv,
        onNavigateToTab = onTabSelected,
        onOpenSettings  = shortcuts.onOpenSettings,
        padContent      = false,
    ) {
        LiveTvContent(ui, actions, shortcuts, authState, okHttpClient)
    }
}

/** El contenido sin ViewModel (también para las capturas). Va dentro de [TvShell]. */
@Composable
fun LiveTvContent(
    ui:           LiveTvUiState,
    actions:      LiveTvActions,
    shortcuts:    LiveTvShortcuts,
    authState:    AuthState,
    okHttpClient: OkHttpClient,
) {
    val holder = remember { FocusHolder() }
    Box(modifier = Modifier.fillMaxSize().background(BgBase)) {
        FocusHolderNode(holder)
        when {
            ui.channels.isNotEmpty() -> {
                val tuned = ui.tunedChannel
                LiveTvBackdrop(
                    channel      = tuned,
                    program      = tuned?.let { ui.nowProgramFor(it.id) },
                    authState    = authState,
                    okHttpClient = okHttpClient,
                    modifier     = Modifier.fillMaxSize(),
                )
                LiveTvBoard(ui, actions, shortcuts, holder)
            }
            ui.isLoading -> CircularProgressIndicator(color = Accent, modifier = Modifier.align(Alignment.Center))
            ui.error != null -> ErrorMessage(message = ui.error, holder = holder, onRetry = actions.onRetry)
            else -> Message(
                title    = stringResource(R.string.livetv_empty_title),
                subtitle = stringResource(R.string.livetv_empty_subtitle),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun ErrorMessage(message: String, holder: FocusHolder, onRetry: () -> Unit) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestWhenReady(retry) }
    Column(
        modifier            = Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TvButton(
            label    = stringResource(R.string.action_retry),
            onClick  = {
                // El botón desaparece al recargar: el foco vuelve a la espera.
                runCatching { holder.requester.requestFocus() }
                onRetry()
            },
            modifier = Modifier.focusRequester(retry),
        )
    }
}

@Composable
private fun Message(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text       = title,
            color      = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize   = 18.sp,
            textAlign  = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(text = subtitle, color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}
