package com.alex.hubplay.ui.explore

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HeroInfo
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.HomeRail
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextMuted
import com.alex.hubplay.ui.theme.TextPrimary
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

/** "Explorar" a la izquierda y la píldora de búsqueda a la derecha. */
@Composable
private fun ExploreTopBar(query: String, isSearching: Boolean, onChange: (String) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier
            .fillMaxWidth()
            .height(TopBarHeight)
            .padding(start = 24.dp, end = 32.dp),
    ) {
        Icon(
            imageVector        = Icons.Default.Explore,
            contentDescription = null,
            tint               = Accent,
            modifier           = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text       = stringResource(R.string.explore_title),
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color      = TextPrimary,
        )
        Spacer(Modifier.weight(1f))
        SearchPill(query = query, isSearching = isSearching, onChange = onChange)
    }
}

/**
 * Buscador compacto de TV: píldora translúcida que se ilumina con el foco
 * (borde de acento y fondo más claro), sin el recuadro de Material, que en
 * la tele quedaba enorme y plano.
 */
@Composable
private fun SearchPill(query: String, isSearching: Boolean, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val glow by animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(SEARCH_FOCUS_MS, easing = FastOutSlowInEasing),
        label         = "search-focus",
    )
    val width = if (focused || query.isNotEmpty()) SearchWidthOpen else SearchWidthIdle
    val shape = RoundedCornerShape(percent = PILL_PERCENT)
    BasicTextField(
        value           = query,
        onValueChange   = onChange,
        singleLine      = true,
        textStyle       = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
        cursorBrush     = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction      = ImeAction.Search,
        ),
        modifier        = Modifier
            .width(width)
            .height(SearchHeight)
            .onFocusChanged { focused = it.isFocused },
        decorationBox   = { field ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier          = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = SEARCH_BG_IDLE + (SEARCH_BG_FOCUS - SEARCH_BG_IDLE) * glow), shape)
                    .border(
                        width = 2.dp,
                        color = Accent.copy(alpha = glow),
                        shape = shape,
                    )
                    .padding(horizontal = 16.dp),
            ) {
                Icon(
                    imageVector        = Icons.Default.Search,
                    contentDescription = null,
                    tint               = if (focused) TextPrimary else TextSecondary,
                    modifier           = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text     = stringResource(R.string.explore_search_placeholder),
                            style    = MaterialTheme.typography.bodyLarge,
                            color    = TextSecondary,
                            maxLines = 1,
                        )
                    }
                    field()
                }
                when {
                    isSearching -> CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier    = Modifier.size(18.dp),
                        color       = TextSecondary,
                    )
                    query.isNotEmpty() -> Icon(
                        imageVector        = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_clear),
                        tint               = TextSecondary,
                        modifier           = Modifier
                            .size(20.dp)
                            .clickable { onChange("") },
                    )
                }
            }
        },
    )
}

// ─── Filas ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExploreRows(
    ui:            ExploreUiState,
    actions:       ExploreActions,
    hero:          MutableState<Content?>,
    onListVisible: (OnlineList) -> Unit,
) {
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
    val onFocused = remember(hero) { { item: Content -> hero.value = item } }

    // Como en Inicio: el rail con foco sube arriba del todo y asoma el siguiente.
    val listState = rememberLazyListState()
    var focusedRow by remember { mutableIntStateOf(-1) }
    LaunchedEffect(focusedRow) { if (focusedRow >= 0) listState.animateScrollToItem(focusedRow) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // También la última fila sube arriba del todo: si no, se quedaba a
        // medias con la anterior cortada asomando encima.
        val bottomPad = (maxHeight - RailSlotHeight).coerceAtLeast(16.dp)
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoVerticalBringIntoView) {
            LazyColumn(
                state          = listState,
                contentPadding = PaddingValues(bottom = bottomPad),
                modifier       = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    Box(modifier = Modifier.onFocusChanged { if (it.hasFocus) focusedRow = index }) {
                        val requester = if (index == 0) firstRail else null
                        when (row) {
                            is ExploreRow.Continue -> RailSlot {
                                ContinueRail(row.items, actions.onResume, onFocused, requester)
                            }
                            is ExploreRow.Featured -> RailSlot {
                                TitlesRail(
                                    title     = featuredTitle(row.id),
                                    items     = row.items,
                                    onOpen    = actions.onOpenTitle,
                                    onFocused = onFocused,
                                    requester = requester,
                                )
                            }
                            is ExploreRow.Source   -> SourceRail(
                                list      = row.list,
                                rail      = ui.listRails[row.list.key],
                                actions   = actions,
                                onFocused = onFocused,
                                requester = requester,
                                onVisible = onListVisible,
                            )
                        }
                    }
                }
            }
        }
        // Fundido del rail que asoma abajo.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(PeekFadeHeight)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to BgBase)),
        )
    }
}

/** Alto fijo por fila: así sube exacta al enfocarla y nada salta al cargar. */
@Composable
private fun RailSlot(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().height(RailSlotHeight)) { content() }
}

@Composable
private fun ContinueRail(
    items:     List<OnlineProgress>,
    onResume:  (OnlineProgress) -> Unit,
    onFocused: (Content) -> Unit,
    requester: FocusRequester?,
) {
    val cards = remember(items) { items.map { it.toContent() } }
    val byKey = remember(items) { items.associateBy { it.continueKey } }
    HomeRail(
        title              = stringResource(R.string.explore_continue),
        items              = cards,
        style              = CardStyle.PosterCompact,
        onFocused          = onFocused,
        onClick            = { card -> byKey[card.id]?.let(onResume) },
        railFocusRequester = requester,
    )
}

@Composable
private fun TitlesRail(
    title:     String,
    items:     List<OnlineTitle>,
    onOpen:    (OnlineTitle) -> Unit,
    onFocused: (Content) -> Unit,
    requester: FocusRequester?,
    badge:     String? = null,
    onSeeAll:  (() -> Unit)? = null,
) {
    val local = stringResource(R.string.online_badge_local)
    val other = stringResource(R.string.online_badge_other_lang)
    val cards = remember(items, local, other) { items.map { it.toContent(badgeOf(it, local, other)) } }
    val byKey = remember(items) { items.associateBy { it.key } }
    val extras = RailExtras(badge = badge, trailing = onSeeAll?.let { open -> { SeeAllCard(onClick = open) } })
    BaseRail(
        title              = title,
        items              = cards,
        onFocused          = onFocused,
        railFocusRequester = requester,
        extras             = extras,
    ) { item, onItemFocused, mod ->
        MediaCard(
            item      = item,
            style     = CardStyle.PosterCompact,
            slotWidth = railCardWidth(CardStyle.PosterCompact),
            onFocused = { onItemFocused(item) },
            onClick   = { byKey[item.id]?.let(onOpen) },
            modifier  = mod,
        )
    }
}

/** Fila de una lista de una fuente: se pide al componerse (al acercarse a la pantalla). */
@Composable
private fun SourceRail(
    list:      OnlineList,
    rail:      ListRail?,
    actions:   ExploreActions,
    onFocused: (Content) -> Unit,
    requester: FocusRequester?,
    onVisible: (OnlineList) -> Unit,
) {
    LaunchedEffect(list.key) { onVisible(list) }
    val badge = list.addonName.takeIf { it.isNotBlank() && it != list.name }
    when {
        rail == null || rail.isLoading -> RailSlot { SkeletonRail(title = list.name, badge = badge) }
        rail.items.isEmpty()           -> Unit // vacía o caída: no ocupa sitio
        else -> RailSlot {
            TitlesRail(
                title     = list.name,
                items     = rail.items,
                onOpen    = actions.onOpenTitle,
                onFocused = onFocused,
                requester = requester,
                badge     = badge,
                onSeeAll  = if (list.paged) ({ actions.onOpenList(list) }) else null,
            )
        }
    }
}

/** "Ver todo" al final de la fila, del tamaño de una carátula. */
@Composable
private fun SeeAllCard(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(SEARCH_FOCUS_MS, easing = FastOutSlowInEasing),
        label         = "see-all-focus",
    )
    val shape = RoundedCornerShape(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier            = Modifier
            .zIndex(if (focused) 1f else 0f)
            .width(railCardWidth(CardStyle.PosterCompact))
            .height(RAIL_CARD_HEIGHT)
            .graphicsLayer {
                val scale = 1f + (SEE_ALL_SCALE - 1f) * progress
                scaleX = scale
                scaleY = scale
            }
            .background(Color.White.copy(alpha = SEARCH_BG_IDLE + (SEARCH_BG_FOCUS - SEARCH_BG_IDLE) * progress), shape)
            .border(3.dp, Color.White.copy(alpha = progress), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication        = null,
                onClick           = onClick,
            ),
    ) {
        Icon(
            imageVector        = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint               = if (focused) TextPrimary else TextSecondary,
            modifier           = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text       = stringResource(R.string.explore_see_all),
            style      = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color      = if (focused) TextPrimary else TextSecondary,
        )
    }
}

/** Fila cargando: título y carátulas fantasma que laten, en lugar de "Cargando…". */
@Composable
private fun SkeletonRail(title: String?, badge: String? = null) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue  = SKELETON_ALPHA_MIN,
        targetValue   = SKELETON_ALPHA_MAX,
        animationSpec = infiniteRepeatable(tween(SKELETON_PULSE_MS), RepeatMode.Reverse),
        label         = "skeleton-alpha",
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier          = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 10.dp).height(28.dp),
        ) {
            if (title != null) {
                Text(
                    text       = title,
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color      = TextSecondary,
                )
                if (badge != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(badge, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                }
            } else {
                Box(
                    modifier = Modifier
                        .width(160.dp)
                        .height(18.dp)
                        .graphicsLayer { alpha = pulse }
                        .background(Color.White, RoundedCornerShape(6.dp)),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier              = Modifier.padding(start = 24.dp),
        ) {
            val w = railCardWidth(CardStyle.PosterCompact)
            repeat(SKELETON_CARDS) {
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(RAIL_CARD_HEIGHT)
                        .graphicsLayer { alpha = pulse }
                        .background(Color.White, RoundedCornerShape(8.dp)),
                )
            }
        }
    }
}

/** Carga inicial de Explorar: dos filas fantasma en vez de una rueda en el centro. */
@Composable
private fun LoadingRails() {
    Column {
        RailSlot { SkeletonRail(title = null) }
        RailSlot { SkeletonRail(title = null) }
    }
}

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

/** Encabezado + carátula + título: lo que mide un rail de carátulas de Inicio. */
private val RailSlotHeight: Dp = 46.dp + RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT + 7.dp
private val NextRailPeek = 74.dp
private val PeekFadeHeight = 56.dp
private val MinHeroHeight = 150.dp
private val TopBarHeight = 64.dp
private val SearchHeight = 42.dp
private val SearchWidthIdle = 320.dp
private val SearchWidthOpen = 420.dp

private const val PILL_PERCENT = 50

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
private const val SEARCH_FOCUS_MS = 180
private const val SEARCH_BG_IDLE = 0.12f
private const val SEARCH_BG_FOCUS = 0.16f
private const val SEE_ALL_SCALE = 1.07f
private const val SKELETON_CARDS = 9
private const val SKELETON_PULSE_MS = 900
private const val SKELETON_ALPHA_MIN = 0.04f
private const val SKELETON_ALPHA_MAX = 0.10f

/** Sin desplazamiento automático: lo hace [ExploreRows] al rail enfocado. */
@OptIn(ExperimentalFoundationApi::class)
private val NoVerticalBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
