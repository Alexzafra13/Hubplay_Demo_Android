package com.alex.hubplay.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.GhostCards
import com.alex.hubplay.ui.home.components.LiveNowRail
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RailCards
import com.alex.hubplay.ui.home.components.RailContentPadding
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.RailTitle
import com.alex.hubplay.ui.home.components.SeeAllCard
import com.alex.hubplay.ui.home.components.onLongSelect
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.livetv.livePill
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * Una fila de Inicio. [requester] es por donde entra el foco: las tarjetas
 * o, si aún no hay, los botones.
 */
@Composable
internal fun HomeSectionRail(
    section:              HomeSection,
    events:               SectionEvents,
    initialFocusedItemId: String?,
    requester:            FocusRequester,
    first:                Boolean,
) {
    val actions = events.actions
    val title = homeRowTitle(section.id, section.list, section.popularInstead)
    if (section.id == HomeRowId.LIVE) {
        LiveNowRail(
            title                = title,
            items                = section.items.filterIsInstance<Content.LiveChannel>(),
            onFocused            = events.onCardFocused,
            onClick              = { actions.onPlayChannel(it.id) },
            initialFocusedItemId = initialFocusedItemId,
            railFocusRequester   = requester,
        )
        return
    }
    val list = section.list?.takeIf { it.paged }
    val seeAll: (@Composable () -> Unit)? = list?.let { { SeeAllCard(onClick = { actions.online.onOpenList(it) }) } }
    val resumes = section.id == HomeRowId.CONTINUE
    val style = if (section.isLandscape) CardStyle.Landscape else CardStyle.PosterCompact
    val card: @Composable (Content, (Content) -> Unit, Modifier) -> Unit = { item, onItemFocused, modifier ->
        MediaCard(
            item      = item,
            style     = style,
            slotWidth = railCardWidth(style),
            onFocused = { onItemFocused(item) },
            onClick   = { if (resumes) actions.play(item) else actions.open(item) },
            modifier  = modifier,
        )
    }

    if (section.choices.isNotEmpty()) {
        ChoiceRail(section, events, initialFocusedItemId, requester, first, seeAll, card)
        return
    }
    if (section.items.isEmpty()) {
        // Cargando: no hay nada que enfocar y el foco pasa a la fila siguiente.
        Column {
            RailTitle(title)
            GhostCards()
        }
        return
    }
    // Tarjeta con foco: la pulsación larga actúa sobre ella.
    var focused by remember { mutableStateOf<Content?>(null) }
    BaseRail(
        title                = title,
        items                = section.items,
        onFocused            = {
            focused = it
            events.onCardFocused(it)
        },
        modifier             = if (resumes) Modifier.onLongSelect { focused?.let(events.onLongSelect) } else Modifier,
        initialFocusedItemId = initialFocusedItemId,
        railFocusRequester   = requester,
        extras               = RailExtras(trailing = seeAll),
        card                 = card,
    )
}

/** Cine y Plataformas: el título, los botones para elegir lista y sus tarjetas. */
@Composable
private fun ChoiceRail(
    section:              HomeSection,
    events:               SectionEvents,
    initialFocusedItemId: String?,
    requester:            FocusRequester,
    first:                Boolean,
    seeAll:               (@Composable () -> Unit)?,
    card:                 @Composable (Content, (Content) -> Unit, Modifier) -> Unit,
) {
    val hasCards = section.items.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RailTitle(homeRowTitle(section.id, section.list))
            ListPills(
                choices  = section.choices,
                selected = section.list,
                onChoose = events.onChoose,
                first    = first,
                modifier = if (hasCards) Modifier else Modifier.focusRequester(requester),
            )
        }
        when {
            // Otra lista empieza por su primera tarjeta, no por donde iba la anterior.
            hasCards          -> key(section.list?.key) {
                RailCards(section.items, events.onCardFocused, initialFocusedItemId, requester, seeAll, card)
            }
            section.isLoading -> GhostCards()
            else              -> Text(
                text     = stringResource(R.string.home_row_empty),
                style    = MaterialTheme.typography.bodyMedium,
                color    = TextSecondary,
                modifier = Modifier.padding(horizontal = RailContentPadding, vertical = 12.dp),
            )
        }
    }
}

/** OK elige, no el foco: pasar por encima no pide listas que no se van a mirar. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ListPills(
    choices:  List<OnlineList>,
    selected: OnlineList?,
    onChoose: (OnlineList) -> Unit,
    first:    Boolean,
    modifier: Modifier = Modifier,
) {
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides PillsBringIntoView) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier              = modifier
                .focusProperties { enter = { selected?.let { requesters[it.key] } ?: FocusRequester.Default } }
                .focusGroup()
                .horizontalScroll(rememberScrollState()),
        ) {
            choices.forEach { list ->
                key(list.key) {
                    ListPill(
                        label    = list.platform ?: list.name,
                        selected = list.key == selected?.key,
                        onClick  = { onChoose(list) },
                        modifier = Modifier
                            .focusRequester(requesters.getOrPut(list.key) { FocusRequester() })
                            // Encima de la primera fila no hay nada: ↑ no escapa al menú.
                            .focusProperties { if (first) up = FocusRequester.Cancel },
                    )
                }
            }
            Spacer(Modifier.width(RailContentPadding))
        }
    }
}

@Composable
private fun ListPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier         = modifier
            .height(28.dp)
            .livePill(focused, selected)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Text(
            text       = label,
            color      = when {
                focused  -> BgBase
                selected -> Color.White
                else     -> TextSecondary
            },
            fontSize   = 13.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines   = 1,
        )
    }
}

/**
 * Inicio anula el desplazamiento automático (las filas las mueve la
 * pantalla); los botones sí lo necesitan cuando no caben todos.
 */
@OptIn(ExperimentalFoundationApi::class)
private val PillsBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < 0f                    -> offset
        offset + size > containerSize  -> offset + size - containerSize
        else                           -> 0f
    }
}
