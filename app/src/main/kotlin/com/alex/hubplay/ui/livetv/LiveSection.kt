package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.groupLabels
import com.alex.hubplay.data.homeCountry
import com.alex.hubplay.data.isForeignGroup
import com.alex.hubplay.ui.theme.BgBase
import java.util.Locale

/** Un bloque de canales: todos, los favoritos, un grupo… La lista enseña uno cada vez. */
@Immutable
internal data class LiveSection(val key: String, val label: String, val channels: List<LiveChannel>) {
    /** Con miles de canales, buscar en la lista en cada pulsación se notaba en el mando. */
    private val positions: Map<String, Int> by lazy {
        HashMap<String, Int>(channels.size * 2).apply { channels.forEachIndexed { i, channel -> put(channel.id, i) } }
    }

    operator fun contains(channelId: String?): Boolean = channelId in positions

    /** Fila de un canal; la primera si no está. */
    fun indexOf(channelId: String?): Int = positions[channelId] ?: 0
}

/** Los bloques que hay; el primero es siempre el de todos los canales. */
@Immutable
internal class LiveSections(val list: List<LiveSection>) {
    val all: LiveSection get() = list.first()
    val favorites: LiveSection? = list.find { it.key == FAVORITES_KEY }

    private val byKey = list.associateBy { it.key }

    /** El bloque [key]; si se ha quedado sin canales, el de todos. */
    fun of(key: String?): LiveSection = byKey[key] ?: all
}

/** Canal en el que se entra: el 1. Los de HubPlay TV (0-1, 0-2…) quedan justo encima. */
internal fun firstChannelId(channels: List<LiveChannel>): String? =
    (channels.firstOrNull { !it.isHubTv } ?: channels.firstOrNull())?.id

private const val ALL_KEY = "all"
internal const val FAVORITES_KEY = "favorites"
private const val RECENT_KEY = "recent"
private const val OTHER_KEY = "other"

/**
 * Todos en el orden del usuario, Favoritos, Recientes, los grupos (en su orden, y los de otros países
 * detrás) y, al final, los canales sin grupo. Nada vacío.
 */
internal fun liveSections(
    ui:        LiveTvUiState,
    all:       String,
    favorites: String,
    recent:    String,
    other:     String,
    country:   String = homeCountry(),
): List<LiveSection> {
    fun group(name: String) = name.lowercase(Locale.ROOT)
    val byGroup = ui.channels.groupBy { group(it.groupName) }
    val groups = ui.groups.filter { it.isNotBlank() }.distinctBy(::group).sortedBy { isForeignGroup(it, country) }
    val labels = groupLabels(groups, country)
    val known = groups.mapTo(HashSet(), ::group)
    return buildList {
        add(LiveSection(ALL_KEY, all, ui.channels))
        add(LiveSection(FAVORITES_KEY, favorites, ui.channels.filter { it.id in ui.favorites }))
        add(LiveSection(RECENT_KEY, recent, ui.recentChannels))
        groups.forEach { add(LiveSection("group:${group(it)}", labels.getValue(it), byGroup[group(it)].orEmpty())) }
        add(LiveSection(OTHER_KEY, other, ui.channels.filter { group(it.groupName) !in known }))
    }.filter { it.channels.isNotEmpty() }
}

@Composable
internal fun rememberLiveSections(ui: LiveTvUiState): LiveSections {
    val all = stringResource(R.string.livetv_filter_all)
    val favorites = stringResource(R.string.livetv_filter_favorites)
    val recent = stringResource(R.string.livetv_filter_recent)
    val other = stringResource(R.string.livetv_section_other)
    return remember(ui.channels, ui.groups, ui.favorites, ui.recentIds, favorites) {
        LiveSections(liveSections(ui, all, favorites, recent, other))
    }
}

/** Foco = blanco, como los canales y el menú; lo elegido, solo el contorno. */
internal fun Modifier.livePill(focused: Boolean, selected: Boolean): Modifier = this
    .clip(CircleShape)
    .background(if (focused) Color.White else Color.Transparent)
    .then(if (selected && !focused) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape) else Modifier)

@Composable
internal fun LiveCategoryRow(label: String, selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CATEGORY_HEIGHT)
            .livePill(focused, selected)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text       = label,
            color      = if (focused) BgBase else Color.White,
            fontSize   = 14.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
    }
}

internal val CATEGORY_HEIGHT = 30.dp
