package com.alex.hubplay.ui.components

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.metadata.ItemMetadataController
import com.alex.hubplay.ui.metadata.MetadataToolsState

/** Lo que abre ⋮ en una ficha: el menú y las pantallas a las que lleva. */
@Composable
internal fun ItemToolsOverlay(
    state:     MetadataToolsState,
    tools:     ItemMetadataController,
    title:     String,
    year:      Int?,
    deletable: Content.Movie? = null,
) {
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
            var step by remember { mutableStateOf(ToolsStep.Menu) }
            SidePanel(
                title     = if (step == ToolsStep.Menu) shownTitle else stringResource(R.string.delete_movie_ask, shownTitle),
                onDismiss = tools::closeMenu,
                level     = PanelLevel(key = step, onBack = ({ step = ToolsStep.Menu }).takeIf { step != ToolsStep.Menu }),
                tall      = true,
            ) {
                when (step) {
                    ToolsStep.Menu   -> ToolsMenu(
                        state    = state,
                        tools    = tools,
                        title    = title,
                        year     = year,
                        onDelete = ({ step = ToolsStep.Ask }).takeIf { deletable != null },
                    )
                    ToolsStep.Ask    -> DeleteStep(
                        text      = R.string.delete_movie_explain,
                        sizeBytes = deletable?.sizeBytes ?: 0L,
                        action    = R.string.delete_movie_continue,
                        onCancel  = { step = ToolsStep.Menu },
                        onConfirm = { step = ToolsStep.Really },
                    )
                    ToolsStep.Really -> DeleteStep(
                        text      = R.string.delete_movie_everyone,
                        action    = R.string.delete_movie,
                        onCancel  = { step = ToolsStep.Menu },
                        onConfirm = tools::delete,
                    )
                }
            }
        }
    }
}

private enum class ToolsStep { Menu, Ask, Really }

@Composable
private fun ToolsMenu(
    state:    MetadataToolsState,
    tools:    ItemMetadataController,
    title:    String,
    year:     Int?,
    onDelete: (() -> Unit)?,
) {
    if (state.canChangeArtwork) {
        PanelRow(stringResource(R.string.artwork_title), onClick = { tools.artwork?.open() }, chevron = true)
    }
    if (state.canEditMetadata) {
        PanelRow(stringResource(R.string.identify_title), onClick = { tools.openIdentify(title, year) }, chevron = true)
        PanelRow(stringResource(R.string.detail_action_refresh_metadata), onClick = tools::refreshMetadata)
    }
    if (state.canDelete && onDelete != null) {
        PanelRow(stringResource(R.string.delete_movie), onClick = onDelete, chevron = true)
    }
}

/** Una de las dos preguntas antes de borrar: el foco cae en no hacerlo. */
@Composable
private fun DeleteStep(
    @StringRes text:   Int,
    @StringRes action: Int,
    onCancel:          () -> Unit,
    onConfirm:         () -> Unit,
    sizeBytes:         Long = 0L,
) {
    if (sizeBytes > 0) {
        val size = Formatter.formatShortFileSize(LocalContext.current, sizeBytes)
        PanelNote(stringResource(R.string.delete_movie_size, size))
    }
    PanelNote(stringResource(text))
    PanelRow(stringResource(R.string.action_cancel), onClick = onCancel)
    PanelRow(stringResource(action), onClick = onConfirm)
}

/** Por encima de la ficha y sus filas. */
private const val TOOLS_Z_INDEX = 50f
