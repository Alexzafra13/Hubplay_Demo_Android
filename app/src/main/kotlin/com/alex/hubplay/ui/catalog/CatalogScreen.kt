package com.alex.hubplay.ui.catalog

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.Tab

@Composable
fun CatalogScreen(
    selectedTab:   Tab,
    title:         String,
    items:         List<Content>,
    isLoading:     Boolean,
    isLoadingMore: Boolean        = false,
    canLoadMore:   Boolean        = false,
    error:         String?,
    onRetry:       () -> Unit,
    onLoadMore:    () -> Unit     = {},
    onTabSelected: (Tab) -> Unit,
    onSettings:    () -> Unit     = {},
    emptyText:     String?        = null,
    cardContent:   @Composable (Content) -> Unit,
) {
    TvShell(
        selectedTab     = selectedTab,
        onNavigateToTab = onTabSelected,
        onOpenSettings  = onSettings,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text       = title,
                style      = MaterialTheme.typography.headlineMedium,
                color      = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                modifier   = Modifier.padding(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 12.dp),
            )
            when {
                isLoading && items.isEmpty() -> CenteredSpinner()
                error != null && items.isEmpty() -> ErrorState(message = error, onRetry = onRetry)
                items.isEmpty() -> EmptyBanner(emptyText)
                else -> CatalogGrid(
                    items         = items,
                    isLoadingMore = isLoadingMore,
                    canLoadMore   = canLoadMore,
                    onLoadMore    = onLoadMore,
                    cardContent   = cardContent,
                )
            }
        }
    }
}

/** Rejilla del catálogo: foco inicial, paginación y paso rápido por letras. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CatalogGrid(
    items:         List<Content>,
    isLoadingMore: Boolean,
    canLoadMore:   Boolean,
    onLoadMore:    () -> Unit,
    cardContent:   @Composable (Content) -> Unit,
) {
    val gridState = rememberLazyGridState()

    val nearBottom by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && last >= total - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearBottom) {
        if (nearBottom && canLoadMore) onLoadMore()
    }
    // La tarjeta en la que se estaba, también al volver de una ficha (la
    // rejilla ya recuerda su scroll). La primera vez, la primera.
    var lastId by rememberSaveable { mutableStateOf<String?>(null) }
    val entryId = remember { lastId?.takeIf { id -> items.any { it.id == id } } ?: items.first().id }
    val entryRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { entryRequester.requestFocus() }
    }

    val fastScroll = rememberFastScrollState()
    val currentItems by rememberUpdatedState(items)
    val titleAt = remember { { i: Int -> currentItems.getOrNull(i)?.title } }

    // Mantener ↑/↓ = paso rápido: la rejilla pasa atenuada de
    // fondo y en el centro sale la letra por la que vas.
    // ↑/↓ nunca salen de la rejilla: al llegar al final de lo
    // cargado (con la página siguiente en camino) ↓ se
    // escapaba al menú lateral, que queda "debajo" en pantalla.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .fastScrollKeys(fastScroll)
            .focusProperties {
                exit = { direction ->
                    if (direction == FocusDirection.Down || direction == FocusDirection.Up) {
                        FocusRequester.Cancel
                    } else {
                        FocusRequester.Default
                    }
                }
            }
            .focusGroup(),
    ) {
        LazyVerticalGrid(
            columns               = GridCells.Adaptive(minSize = 160.dp),
            state                 = gridState,
            contentPadding        = PaddingValues(start = 32.dp, end = 32.dp, top = 12.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement   = Arrangement.spacedBy(14.dp),
            modifier              = Modifier.fillMaxSize().fastScrollBackdrop(fastScroll),
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                // Foco inicial en una tarjeta: sin esto el
                // sistema lo deja en el menú lateral y la rejilla
                // parece muerta hasta que el usuario pulsa →.
                // propagateMinConstraints: sin él la Box soltaba
                // el ancho de la celda y la carátula salía 10 dp
                // más estrecha que las demás.
                Box(
                    modifier = Modifier
                        .then(if (item.id == entryId) Modifier.focusRequester(entryRequester) else Modifier)
                        .onFocusChanged {
                            if (it.hasFocus) {
                                fastScroll.focusedIndex = index
                                lastId = item.id
                            }
                        },
                    propagateMinConstraints = true,
                ) {
                    cardContent(item)
                }
            }
            if (isLoadingMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        FastScrollScrim(fastScroll)
        FastScrollLetter(fastScroll, titleAt)
    }
}

// Margen amplio: en paso rápido se baja muchas filas por segundo y con 8 la
// rejilla se quedaba esperando a la página siguiente.
private const val LOAD_MORE_THRESHOLD = 40

@Composable
private fun EmptyBanner(text: String?) {
    Box(
        modifier         = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text  = text ?: stringResource(R.string.catalog_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun PortraitCatalogCard(
    item:       Content,
    onOpen:     (String, MediaKind) -> Unit,
) {
    MediaCard(
        item      = item,
        style     = CardStyle.Portrait,
        onFocused = {},
        onClick   = { onOpen(it.id, it.kind) },
    )
}
