package com.alex.hubplay.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRailConfig
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HomeRail
import com.alex.hubplay.ui.home.components.LANDSCAPE_RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.LiveNowRail
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.onLongSelect

/** Cabecera del rail y aire de debajo. */
private val RailChrome: Dp = 46.dp + 7.dp

/** Altura FIJA de un rail de carátulas: así la columna sabe dónde cae cada uno sin medir. */
internal val PosterRailHeight: Dp = RailChrome + RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT

/** Rails de tarjetas apaisadas (Continuar viendo, canales): más bajos. */
private val LandscapeRailHeight: Dp = RailChrome + LANDSCAPE_RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT

private val LANDSCAPE_RAILS = setOf(
    HomeRailType.ContinueWatching, HomeRailType.NextUp, HomeRailType.LiveNow, HomeRailType.FavoriteChannels,
)

internal val HomeRailConfig.isLandscape: Boolean get() = type in LANDSCAPE_RAILS

internal val HomeRailConfig.height: Dp get() = if (isLandscape) LandscapeRailHeight else PosterRailHeight

/** Un rail de Inicio: los de canales con su tarjeta; el resto, igual salvo la forma y lo que hace OK. */
@Composable
internal fun HomeRailRow(
    rail:          HomeRailContent,
    actions:       HomeActions,
    initialItemId: String?,
    requester:     FocusRequester,
    onFocused:     (Content) -> Unit,
    onLongSelect:  (Content) -> Unit,
) {
    val config = rail.config
    if (config.type == HomeRailType.LiveNow || config.type == HomeRailType.FavoriteChannels) {
        LiveNowRail(
            title                = config.title,
            items                = remember(rail.items) { rail.items.filterIsInstance<Content.LiveChannel>() },
            onFocused            = onFocused,
            onClick              = actions::open,
            initialFocusedItemId = initialItemId,
            railFocusRequester   = requester,
        )
        return
    }
    // Tarjeta con foco de este rail: la pulsación larga actúa sobre ella.
    var focused by remember { mutableStateOf<Content?>(null) }
    // Solo de Continuar viendo se puede quitar algo (es nuestro progreso).
    val removable = config.type == HomeRailType.ContinueWatching
    HomeRail(
        title                = config.title,
        items                = rail.items,
        style                = if (config.isLandscape) CardStyle.Landscape else CardStyle.PosterCompact,
        onFocused            = { item ->
            focused = item
            onFocused(item)
        },
        onClick              = { actions.select(config.type, it) },
        modifier             = if (removable) Modifier.onLongSelect { focused?.let(onLongSelect) } else Modifier,
        initialFocusedItemId = initialItemId,
        railFocusRequester   = requester,
    )
}

/** OK sobre una tarjeta: lo que está a medias se reproduce; lo demás abre su ficha. */
private fun HomeActions.select(type: HomeRailType, item: Content) = when (type) {
    HomeRailType.ContinueWatching, HomeRailType.SharedContinue -> play(item)
    HomeRailType.NextUp                                        -> onPlayItem(item.id, 0L)
    else                                                       -> open(item)
}
