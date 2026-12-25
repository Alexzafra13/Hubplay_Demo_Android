package com.alex.hubplay.ui.explore

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.GhostCards
import com.alex.hubplay.ui.home.components.HomeRail
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.SeeAllCard
import com.alex.hubplay.ui.home.components.ghostPulse
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextMuted
import com.alex.hubplay.ui.theme.TextSecondary

// ─── Filas ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ExploreRows(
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

/** Fila cargando: título y carátulas fantasma que laten, en lugar de "Cargando…". */
@Composable
private fun SkeletonRail(title: String?, badge: String? = null) {
    val pulse = ghostPulse()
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
                        .graphicsLayer { alpha = pulse.value }
                        .background(Color.White, RoundedCornerShape(6.dp)),
                )
            }
        }
        GhostCards()
    }
}

/** Carga inicial de Explorar: dos filas fantasma en vez de una rueda en el centro. */
@Composable
internal fun LoadingRails() {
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

private val PeekFadeHeight = 56.dp

/** Sin desplazamiento automático: lo hace [ExploreRows] al rail enfocado. */
@OptIn(ExperimentalFoundationApi::class)
private val NoVerticalBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
