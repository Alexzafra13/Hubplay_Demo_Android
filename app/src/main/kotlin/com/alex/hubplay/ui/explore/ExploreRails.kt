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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.zIndex
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HomeRail
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextMuted
import com.alex.hubplay.ui.theme.TextPrimary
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
    // Foco inicial en una tarjeta (no en el buscador): la última en la que se
    // estuvo, al volver de una ficha, o la primera.
    var lastRow by rememberSaveable { mutableStateOf<String?>(null) }
    var lastItem by rememberSaveable { mutableStateOf<String?>(null) }
    val entryRow = remember { rows.firstOrNull { it.key == lastRow }?.key ?: rows.firstOrNull()?.key }
    val entryItem = remember { lastItem }
    val entryRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { entryRequester.requestFocus() }
    }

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
                        val isEntry = row.key == entryRow
                        val focus = RailFocus(
                            requester = entryRequester.takeIf { isEntry },
                            itemId    = entryItem.takeIf { isEntry },
                            onFocused = { item ->
                                hero.value = item
                                lastRow = row.key
                                lastItem = item.id
                            },
                        )
                        when (row) {
                            is ExploreRow.Continue -> RailSlot {
                                ContinueRail(row.items, actions.onResume, focus)
                            }
                            is ExploreRow.Featured -> RailSlot {
                                TitlesRail(
                                    title     = featuredTitle(row.id),
                                    items     = row.items,
                                    onOpen    = actions.onOpenTitle,
                                    focus     = focus,
                                )
                            }
                            is ExploreRow.Source   -> SourceRail(
                                list      = row.list,
                                rail      = ui.listRails[row.list.key],
                                actions   = actions,
                                focus     = focus,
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

/** El foco de una fila: por dónde entrar ([requester] y [itemId], solo en la de entrada) y a quién avisar. */
private class RailFocus(
    val requester: FocusRequester?,
    val itemId:    String?,
    val onFocused: (Content) -> Unit,
)

/** Alto fijo por fila: así sube exacta al enfocarla y nada salta al cargar. */
@Composable
private fun RailSlot(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().height(RailSlotHeight)) { content() }
}

@Composable
private fun ContinueRail(
    items:     List<OnlineProgress>,
    onResume:  (OnlineProgress) -> Unit,
    focus:     RailFocus,
) {
    val cards = remember(items) { items.map { it.toContent() } }
    val byKey = remember(items) { items.associateBy { it.continueKey } }
    HomeRail(
        title              = stringResource(R.string.explore_continue),
        items              = cards,
        style              = CardStyle.PosterCompact,
        onFocused          = focus.onFocused,
        initialFocusedItemId = focus.itemId,
        onClick            = { card -> byKey[card.id]?.let(onResume) },
        railFocusRequester = focus.requester,
    )
}

@Composable
private fun TitlesRail(
    title:     String,
    items:     List<OnlineTitle>,
    onOpen:    (OnlineTitle) -> Unit,
    focus:     RailFocus,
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
        onFocused          = focus.onFocused,
        initialFocusedItemId = focus.itemId,
        railFocusRequester = focus.requester,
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
    focus:     RailFocus,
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
                focus     = focus,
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
