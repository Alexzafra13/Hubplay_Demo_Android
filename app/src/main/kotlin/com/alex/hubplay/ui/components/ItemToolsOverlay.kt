package com.alex.hubplay.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import com.alex.hubplay.R
import com.alex.hubplay.ui.metadata.ItemMetadataController
import com.alex.hubplay.ui.metadata.MetadataToolsState

/** Lo que abre ⋮ en una ficha: el menú y las pantallas a las que lleva. */
@Composable
internal fun ItemToolsOverlay(state: MetadataToolsState, tools: ItemMetadataController, title: String, year: Int?) {
    Box(Modifier.fillMaxSize().zIndex(TOOLS_Z_INDEX)) {
        val identify = state.identify
        val artwork = state.artwork
        if (identify != null) {
            IdentifyOverlay(
                state     = identify,
                onSearch  = tools::searchCandidates,
                onPick    = tools::applyIdentify,
                onDismiss = tools::closeIdentify,
            )
        }
        if (artwork != null) tools.artwork?.let { ArtworkOverlay(artwork, it) }
        // El último: al elegir, se aparta y deja ver la pantalla que ha abierto.
        PanelTransition(title.takeIf { state.menuOpen }) { shownTitle ->
            SidePanel(title = shownTitle, onDismiss = tools::closeMenu, tall = true) {
                if (state.canChangeArtwork) {
                    PanelRow(stringResource(R.string.artwork_title), onClick = { tools.artwork?.open() }, chevron = true)
                }
                if (state.canEditMetadata) {
                    PanelRow(stringResource(R.string.identify_title), onClick = { tools.openIdentify(title, year) }, chevron = true)
                    PanelRow(stringResource(R.string.detail_action_refresh_metadata), onClick = tools::refreshMetadata)
                }
            }
        }
    }
}

/** Por encima de la ficha y sus filas. */
private const val TOOLS_Z_INDEX = 50f
