package com.alex.hubplay.ui.catalog

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.StageBackdrop
import com.alex.hubplay.ui.components.StageInfo
import com.alex.hubplay.ui.components.stageText
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard

/**
 * Los títulos de un estudio o de una persona. Como en las sagas, el que tiene
 * el foco llena la pantalla; en rejilla, porque pueden ser muchos.
 */
@Composable
internal fun TitleStage(
    items:      List<Content>,
    empty:      String,
    onOpenItem: (String, MediaKind) -> Unit,
    header:     @Composable () -> Unit,
) {
    var focusedId by rememberSaveable { mutableStateOf<String?>(null) }
    val current = items.firstOrNull { it.id == focusedId } ?: items.firstOrNull()
    Box(Modifier.fillMaxSize()) {
        StageBackdrop(current?.backdropUrl)
        Column(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
            Box(Modifier.padding(start = EDGE, top = 24.dp, bottom = 14.dp)) { header() }
            StageInfo(current?.let { stageText(it) }, Modifier.weight(1f).padding(start = EDGE), Alignment.TopStart)
            if (current == null) {
                Text(
                    text     = empty,
                    style    = MaterialTheme.typography.bodyLarge,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).align(Alignment.CenterHorizontally),
                )
            } else {
                TitleGrid(items, current.id, onFocused = { focusedId = it.id }, onClick = { onOpenItem(it.id, it.kind) })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TitleGrid(items: List<Content>, currentId: String, onFocused: (Content) -> Unit, onClick: (Content) -> Unit) {
    val entry = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { entry.requestFocus() }
    }
    val top = with(LocalDensity.current) { GRID_TOP.toPx() }
    val anchored = remember(top) { RowOnTop(top) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides anchored) {
        LazyVerticalGrid(
            columns               = GridCells.Adaptive(CARD_WIDTH),
            contentPadding        = PaddingValues(start = EDGE, end = EDGE, top = GRID_TOP, bottom = NEXT_ROW),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement   = Arrangement.spacedBy(ROW_GAP),
            modifier              = Modifier
                .fillMaxWidth()
                .height(GRID_TOP + CARD_WIDTH / CardStyle.PosterCompact.aspect + CARD_CAPTION_HEIGHT + ROW_GAP + NEXT_ROW)
                // Al volver del menú, en el que se estaba.
                .focusProperties { onEnter = { entry.requestFocus() } }
                .focusGroup(),
        ) {
            items(items, key = { it.id }) { item ->
                MediaCard(
                    item      = item,
                    style     = CardStyle.PosterCompact,
                    slotWidth = CARD_WIDTH,
                    onFocused = onFocused,
                    onClick   = onClick,
                    modifier  = if (item.id == currentId) Modifier.focusRequester(entry) else Modifier,
                )
            }
        }
    }
}

/** La fila con el foco sube siempre al mismo sitio y la siguiente asoma debajo. */
@OptIn(ExperimentalFoundationApi::class)
private class RowOnTop(private val top: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - top
}

/** Ocho por fila. */
private val CARD_WIDTH = 96.dp

/** El mismo margen que las filas de Inicio. */
private val EDGE = 24.dp

/** Aire para que la carátula con foco crezca sin cortarse. */
private val GRID_TOP = 10.dp
private val ROW_GAP = 12.dp
private val NEXT_ROW = 40.dp
