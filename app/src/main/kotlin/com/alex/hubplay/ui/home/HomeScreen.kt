package com.alex.hubplay.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.data.IdleController
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.ReportContentReady
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.ShellContentEntry
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.RemoveFromContinueOverlay
import com.alex.hubplay.ui.home.components.Tab
import kotlinx.coroutines.flow.filterNotNull
import okhttp3.OkHttpClient

/**
 * Inicio. Las capas, de abajo arriba: el fondo de lo que tiene el foco
 * ([HomeHeroBackground]) y los rails, cada uno con su título encima
 * ([HomeRailsColumn]), con el menú lateral de [TvShell] por encima.
 */
@Composable
fun HomeScreen(
    viewModel:      HomeViewModel,
    actions:        HomeActions,
    authState:      AuthState? = null,
    okHttpClient:   OkHttpClient? = null,
    idleController: IdleController? = null,
) {
    val ui by viewModel.ui.collectAsState()
    ReportContentReady(ready = !ui.isLoading)
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { }
    }

    val rails = ui.data.visible
    when {
        rails.isNotEmpty() -> {
            val live = remember(authState, okHttpClient) {
                if (authState != null && okHttpClient != null) HomeLivePreview(authState, okHttpClient) else null
            }
            HomeContent(rails, viewModel, actions, live, idleController)
        }
        // Con el menú puesto: sin servidor hay que poder llegar a Ajustes.
        ui.error != null   -> TvShell(Tab.Home, actions.onNavigateToTab, actions.onOpenSettings) {
            ErrorState(message = ui.error.orEmpty(), onRetry = viewModel::refresh)
        }
        else               -> CenteredSpinner()
    }
}

@Composable
private fun HomeContent(
    rails:          List<HomeRailContent>,
    viewModel:      HomeViewModel,
    actions:        HomeActions,
    live:           HomeLivePreview?,
    idleController: IdleController?,
) {
    val state = remember { HomeRailsState(viewModel.focusSnapshot) }
    DisposableEffect(state) { onDispose { viewModel.focusSnapshot = state.snapshot() } }

    // Mantener OK en Continuar viendo → "¿Quitar de Continuar viendo?".
    var pendingRemoval by remember { mutableStateOf<Content?>(null) }
    val currentRails by rememberUpdatedState(rails)
    val focused = viewModel.focusedItem.collectAsState()
    // Hasta que el foco llegue a una tarjeta, el fondo es ya el de la primera.
    val hero = remember { derivedStateOf { focused.value ?: currentRails.firstOrNull()?.items?.firstOrNull() } }
    // Con los rails en marcha no se cambia: cargarlo y fundirlo les quitaba fotogramas.
    val backdrop = remember { mutableStateOf(hero.value) }
    LaunchedEffect(state) {
        snapshotFlow { hero.value.takeUnless { state.isMoving } }.filterNotNull().collect { backdrop.value = it }
    }

    Box(Modifier.fillMaxSize()) {
        TvShell(
            selectedTab     = Tab.Home,
            onNavigateToTab = actions.onNavigateToTab,
            onOpenSettings  = actions.onOpenSettings,
            padContent      = false,
        ) {
            // → desde el menú lateral: al rail en el que estabas, sin mover el scroll.
            ShellContentEntry(remember(state) { { state.entry(currentRails) } })
            HomeHeroBackground(backdrop, viewModel, idleController, live)
            BoxWithConstraints(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
                HomeRailsColumn(
                    rails         = rails,
                    state         = state,
                    heroHeight    = maxHeight - PosterRailHeight - NEXT_RAIL_PEEK,
                    actions       = actions,
                    onItemFocused = viewModel::onCardFocused,
                    onLongSelect  = { pendingRemoval = it },
                )
            }
        }
        pendingRemoval?.let { item ->
            RemoveFromContinueOverlay(
                title     = item.title,
                onConfirm = {
                    viewModel.removeFromContinueWatching(item)
                    pendingRemoval = null
                },
                onDismiss = { pendingRemoval = null },
            )
        }
        RefocusWhenClosed(isOpen = pendingRemoval != null) { state.requestFocus(currentRails) }
    }
}

/** Al cerrarse el aviso, con lo que se haya elegido, el foco vuelve a los rails. */
@Composable
private fun RefocusWhenClosed(isOpen: Boolean, refocus: () -> Unit) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isOpen) {
        if (wasOpen && !isOpen) {
            withFrameNanos { }
            refocus()
        }
        wasOpen = isOpen
    }
}
