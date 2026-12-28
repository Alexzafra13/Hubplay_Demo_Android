package com.alex.hubplay.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard

/**
 * Pósters de una persona, un estudio o una saga. El foco entra en el primero
 * y, al volver de una ficha, en el que se había abierto.
 */
@Composable
internal fun PosterGrid(
    items:          List<Content>,
    onOpenItem:     (String, MediaKind) -> Unit,
    contentPadding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 40.dp),
    minCell:        Dp = 150.dp,
    header:         (@Composable () -> Unit)? = null,
) {
    var lastId by rememberSaveable { mutableStateOf<String?>(null) }
    val entryId = remember { lastId?.takeIf { id -> items.any { it.id == id } } ?: items.firstOrNull()?.id }
    val entry = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { entry.requestFocus() }
    }
    LazyVerticalGrid(
        columns               = GridCells.Adaptive(minSize = minCell),
        contentPadding        = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement   = Arrangement.spacedBy(14.dp),
        modifier              = Modifier.fillMaxSize(),
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(items, key = { it.id }) { item ->
            MediaCard(
                item      = item,
                style     = CardStyle.Portrait,
                onFocused = { lastId = it.id },
                onClick   = { onOpenItem(it.id, it.kind) },
                modifier  = if (item.id == entryId) Modifier.focusRequester(entry) else Modifier,
            )
        }
    }
}
