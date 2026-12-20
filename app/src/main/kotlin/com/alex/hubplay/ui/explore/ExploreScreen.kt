package com.alex.hubplay.ui.explore

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HomeRail
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.Tab

/**
 * Explorar (Descubrir en la web): las películas y series de las fuentes
 * online del servidor, una fila por fuente, con buscador arriba.
 */
@Composable
fun ExploreScreen(viewModel: ExploreViewModel, actions: ExploreActions) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.refreshContinueWatching() }

    TvShell(
        selectedTab     = Tab.Explore,
        onNavigateToTab = actions.onTabSelected,
        onOpenSettings  = actions.onSettings,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExploreHeader(
                query       = ui.query,
                isSearching = ui.isSearching,
                onChange    = viewModel::onQueryChange,
            )
            when {
                ui.query.isNotBlank() -> SearchResults(ui, actions.onOpenTitle)
                ui.isLoading          -> Centered { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
                ui.error != null && ui.rails.isEmpty() -> ErrorBanner(ui.error!!, onRetry = viewModel::load)
                ui.isEmpty            -> Note(stringResource(R.string.explore_empty))
                else                  -> ExploreRows(ui, actions, onListVisible = viewModel::ensureList)
            }
        }
    }
}

@Composable
private fun ExploreHeader(query: String, isSearching: Boolean, onChange: (String) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text       = stringResource(R.string.explore_title),
                style      = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text  = stringResource(R.string.explore_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value         = query,
            onValueChange = onChange,
            singleLine    = true,
            placeholder   = { Text(stringResource(R.string.explore_search_placeholder)) },
            leadingIcon   = {
                Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            trailingIcon  = {
                when {
                    isSearching -> CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier    = Modifier.size(20.dp),
                        color       = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    query.isNotEmpty() -> IconButton(onClick = { onChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape           = RoundedCornerShape(14.dp),
            modifier        = Modifier.width(SearchFieldWidth),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExploreRows(ui: ExploreUiState, actions: ExploreActions, onListVisible: (OnlineList) -> Unit) {
    val rows = remember(ui.continueWatching, ui.rails, ui.lists) {
        buildList {
            if (ui.continueWatching.isNotEmpty()) add(ExploreRow.Continue(ui.continueWatching))
            ui.rails.forEach { add(ExploreRow.Featured(it.id, it.items)) }
            ui.lists.forEach { add(ExploreRow.Source(it)) }
        }
    }
    // Foco inicial en la primera tarjeta (no en el buscador: abriría el teclado).
    val firstRail = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstRail.requestFocus() } }

    // Como en Inicio: el rail con foco sube arriba del todo.
    val listState = rememberLazyListState()
    var focusedRow by remember { mutableIntStateOf(-1) }
    LaunchedEffect(focusedRow) { if (focusedRow >= 0) listState.animateScrollToItem(focusedRow) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val bottomPad = (maxHeight - RailHeight).coerceAtLeast(0.dp)
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoVerticalBringIntoView) {
            LazyColumn(
                state               = listState,
                contentPadding      = PaddingValues(start = 8.dp, top = 4.dp, bottom = bottomPad),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier            = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    Box(modifier = Modifier.onFocusChanged { if (it.hasFocus) focusedRow = index }) {
                        val requester = if (index == 0) firstRail else null
                        when (row) {
                            is ExploreRow.Continue -> ContinueRail(row.items, actions.onResume, requester)
                            is ExploreRow.Featured -> TitlesRail(featuredTitle(row.id), row.items, actions.onOpenTitle, requester)
                            is ExploreRow.Source   -> SourceRail(
                                list          = row.list,
                                rail          = ui.listRails[row.list.key],
                                actions       = actions,
                                requester     = requester,
                                onVisible     = onListVisible,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueRail(items: List<OnlineProgress>, onResume: (OnlineProgress) -> Unit, requester: FocusRequester?) {
    val cards = remember(items) { items.map { it.toContent() } }
    val byKey = remember(items) { items.associateBy { it.continueKey } }
    HomeRail(
        title              = stringResource(R.string.explore_continue),
        items              = cards,
        style              = CardStyle.PosterCompact,
        onFocused          = {},
        onClick            = { card -> byKey[card.id]?.let(onResume) },
        railFocusRequester = requester,
    )
}

@Composable
private fun TitlesRail(
    title:     String,
    items:     List<OnlineTitle>,
    onOpen:    (OnlineTitle) -> Unit,
    requester: FocusRequester?,
) {
    val local = stringResource(R.string.online_badge_local)
    val other = stringResource(R.string.online_badge_other_lang)
    val cards = remember(items, local, other) { items.map { it.toContent(badgeOf(it, local, other)) } }
    val byKey = remember(items) { items.associateBy { it.key } }
    HomeRail(
        title              = title,
        items              = cards,
        style              = CardStyle.PosterCompact,
        onFocused          = {},
        onClick            = { card -> byKey[card.id]?.let(onOpen) },
        railFocusRequester = requester,
    )
}

/** Fila de una lista de una fuente: se pide al componerse (al acercarse a la pantalla). */
@Composable
private fun SourceRail(
    list:      OnlineList,
    rail:      ListRail?,
    actions:   ExploreActions,
    requester: FocusRequester?,
    onVisible: (OnlineList) -> Unit,
) {
    LaunchedEffect(list.key) { onVisible(list) }
    val title = sourceTitle(list)
    when {
        rail == null || rail.isLoading -> RailNote(title, stringResource(R.string.explore_list_loading))
        rail.items.isEmpty()           -> Unit // vacía o caída: no ocupa sitio
        else -> Column {
            TitlesRail(title, rail.items, actions.onOpenTitle, requester)
            if (list.paged) {
                TextButton(onClick = { actions.onOpenList(list) }, modifier = Modifier.padding(start = 16.dp)) {
                    Text(stringResource(R.string.explore_see_all))
                }
            }
        }
    }
}

/** "Popular en Netflix · TMDb": la lista y de qué fuente viene. */
private fun sourceTitle(list: OnlineList): String =
    if (list.addonName.isBlank() || list.addonName == list.name) list.name else "${list.name} · ${list.addonName}"

@Composable
private fun featuredTitle(id: String): String = stringResource(
    when (id) {
        "new" -> R.string.explore_rail_new
        "top" -> R.string.explore_rail_top
        else  -> R.string.explore_rail_trending
    },
)

internal fun badgeOf(title: OnlineTitle, local: String, other: String): String? = when {
    title.localId != null -> local
    title.otherLang       -> other
    else                  -> null
}

@Composable
private fun SearchResults(ui: ExploreUiState, onOpen: (OnlineTitle) -> Unit) {
    val results = ui.results
    when {
        ui.searchError                     -> Note(stringResource(R.string.explore_error))
        results == null                    -> Centered { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
        results.isEmpty() && !ui.isSearching -> Note(stringResource(R.string.explore_no_results))
        else                               -> TitleGrid(results, onOpen)
    }
}

@Composable
internal fun TitleGrid(items: List<OnlineTitle>, onOpen: (OnlineTitle) -> Unit, onNearEnd: (() -> Unit)? = null) {
    val local = stringResource(R.string.online_badge_local)
    val other = stringResource(R.string.online_badge_other_lang)
    val cards = remember(items, local, other) {
        items.distinctBy { it.key }.map { it to it.toContent(badgeOf(it, local, other)) }
    }
    LazyVerticalGrid(
        columns               = GridCells.Adaptive(minSize = 150.dp),
        contentPadding        = PaddingValues(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement   = Arrangement.spacedBy(14.dp),
        modifier              = Modifier.fillMaxSize(),
    ) {
        items(cards, key = { it.first.key }) { (title, card) ->
            if (onNearEnd != null && title.key == cards.lastOrNull()?.first?.key) {
                LaunchedEffect(title.key) { onNearEnd() }
            }
            MediaCard(item = card, style = CardStyle.Portrait, onFocused = {}, onClick = { onOpen(title) })
        }
    }
}

@Composable
private fun RailNote(title: String, note: String) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        Text(
            text       = title,
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color      = MaterialTheme.colorScheme.onBackground,
        )
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun Note(text: String) {
    Centered {
        Text(
            text      = text,
            style     = MaterialTheme.typography.bodyLarge,
            color     = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier  = Modifier.padding(32.dp),
        )
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Column(
        modifier            = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

private sealed interface ExploreRow {
    val key: String

    class Continue(val items: List<OnlineProgress>) : ExploreRow {
        override val key = "continue"
    }

    class Featured(val id: String, val items: List<OnlineTitle>) : ExploreRow {
        override val key = "rail:$id"
    }

    class Source(val list: OnlineList) : ExploreRow {
        override val key = "list:${list.key}"
    }
}

private val SearchFieldWidth = 360.dp

/** Por debajo del alto real de un rail: así el último también sube arriba. */
private val RailHeight = 200.dp

/** Sin desplazamiento automático: lo hace [ExploreRows] al rail enfocado. */
@OptIn(ExperimentalFoundationApi::class)
private val NoVerticalBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
