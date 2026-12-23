package com.alex.hubplay.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HeroInfo
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * Explorar (Descubrir en la web): las películas y series de las fuentes
 * online del servidor, con el mismo lenguaje que Inicio: backdrop del
 * título enfocado a pantalla completa, su ficha breve arriba y las filas
 * debajo (la enfocada sube y asoma la siguiente). El buscador es una
 * píldora arriba a la derecha; con texto, la rejilla de resultados
 * sustituye al hero y a las filas.
 */
@Composable
fun ExploreScreen(viewModel: ExploreViewModel, actions: ExploreActions) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.refreshContinueWatching() }

    // El título enfocado: solo lo leen el backdrop y el hero (State, no
    // valor), así mover el foco no recompone las filas.
    val hero = remember { mutableStateOf<Content?>(null) }
    val searching = ui.query.isNotBlank()

    TvShell(
        selectedTab     = Tab.Explore,
        onNavigateToTab = actions.onTabSelected,
        onOpenSettings  = actions.onSettings,
        padContent      = false,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(BgBase)) {
            if (!searching) ExploreBackdrop(hero)

            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
                val heroHeight = (maxHeight - RailSlotHeight - NextRailPeek).coerceAtLeast(MinHeroHeight)
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxWidth().height(if (searching) TopBarHeight else heroHeight)) {
                        if (!searching) ExploreHero(hero, modifier = Modifier.fillMaxSize())
                        ExploreTopBar(
                            query       = ui.query,
                            isSearching = ui.isSearching,
                            onChange    = viewModel::onQueryChange,
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        when {
                            searching             -> SearchResults(ui, actions.onOpenTitle)
                            ui.isLoading          -> LoadingRails()
                            ui.error != null && ui.rails.isEmpty() -> ErrorBanner(ui.error!!, onRetry = viewModel::load)
                            ui.isEmpty            -> Note(stringResource(R.string.explore_empty))
                            else                  -> ExploreRows(
                                ui            = ui,
                                actions       = actions,
                                hero          = hero,
                                onListVisible = viewModel::ensureList,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─── Fondo y hero ───────────────────────────────────────────────────────────

@Composable
private fun ExploreBackdrop(hero: State<Content?>) {
    val item = hero.value
    HomeBackdrop(
        url      = item?.let { it.backdropUrl ?: it.posterUrl },
        alpha    = { 1f },
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(LEFT_SCRIM_FRACTION)
            .background(LeftScrim),
    )
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(BOTTOM_SCRIM_FRACTION)
                .background(BottomScrim),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TopBarHeight + 24.dp)
            .background(TopScrim),
    )
}

@Composable
private fun ExploreHero(hero: State<Content?>, modifier: Modifier = Modifier) {
    HeroInfo(
        item                = hero.value,
        onPlay              = {},
        onDetails           = {},
        showControls        = false,
        requestInitialFocus = false,
        modifier            = modifier,
    )
}

// ─── Búsqueda ───────────────────────────────────────────────────────────────

@Composable
private fun SearchResults(ui: ExploreUiState, onOpen: (OnlineTitle) -> Unit) {
    val results = ui.results
    when {
        ui.searchError                       -> Note(stringResource(R.string.explore_error))
        results == null                      -> Centered {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        results.isEmpty() && !ui.isSearching -> Note(stringResource(R.string.explore_no_results))
        else -> Column {
            Text(
                text     = stringResource(R.string.explore_results, ui.query.trim()),
                style    = MaterialTheme.typography.titleMedium,
                color    = TextSecondary,
                modifier = Modifier.padding(start = 32.dp, top = 4.dp, bottom = 4.dp),
            )
            TitleGrid(results, onOpen)
        }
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

// ─── Estados ────────────────────────────────────────────────────────────────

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

internal sealed interface ExploreRow {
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

/** Encabezado + carátula + título: lo que mide un rail de carátulas de Inicio. */
internal val RailSlotHeight: Dp = 46.dp + RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT + 7.dp
private val NextRailPeek = 74.dp

private val MinHeroHeight = 150.dp
internal val TopBarHeight = 64.dp

// Los mismos fundidos que Inicio: legible a la izquierda, abajo y bajo la barra.
private val LeftScrim = Brush.horizontalGradient(
    0f to BgBase.copy(alpha = 0.94f),
    0.55f to BgBase.copy(alpha = 0.72f),
    1f to Color.Transparent,
)
private val BottomScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.20f to BgBase.copy(alpha = 0.55f),
    0.45f to BgBase.copy(alpha = 0.90f),
    1f to BgBase,
)
private val TopScrim = Brush.verticalGradient(0f to BgBase.copy(alpha = 0.75f), 1f to Color.Transparent)

private const val LEFT_SCRIM_FRACTION = 0.60f
private const val BOTTOM_SCRIM_FRACTION = 0.62f
