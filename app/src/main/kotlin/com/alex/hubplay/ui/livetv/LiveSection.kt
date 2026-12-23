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

/** Un tramo de la lista de canales, y su entrada en la columna de categorías. */
@Immutable
internal data class LiveSection(val key: String, val label: String, val channels: List<LiveChannel>)

/** Una línea de la lista: el título de una sección ([channel] null) o un canal. */
@Immutable
internal data class LiveItem(val section: LiveSection, val channel: LiveChannel? = null) {
    /** Un canal sale en varias secciones (Favoritos, su grupo…): la clave lleva las dos cosas. */
    val key: String = "${section.key}/${channel?.id.orEmpty()}"
}

/**
 * Las líneas de la lista, con índice: con miles de canales, buscar en ella
 * en cada pulsación se notaba en el mando.
 */
@Immutable
internal class LiveRows(val sections: List<LiveSection>) {
    val items: List<LiveItem> = sections.flatMap { section ->
        listOf(LiveItem(section)) + section.channels.map { LiveItem(section, it) }
    }

    /** El canal de cada línea; null, un título. */
    val channels: List<LiveChannel?> = items.map { it.channel }

    private val byKey = HashMap<String, Int>(items.size * 2)
    private val byChannel = HashMap<String, Int>(items.size * 2)
    private val bySection = HashMap<String, Int>()

    init {
        items.forEachIndexed { i, item ->
            val channel = item.channel ?: return@forEachIndexed
            byKey.putIfAbsent(item.key, i)
            byChannel.putIfAbsent(channel.id, i)
            bySection.putIfAbsent(item.section.key, i)
        }
    }

    /** Línea del primer canal. */
    val first: Int = channels.indexOfFirst { it != null }

    /** Línea del primer canal de una sección. */
    fun firstOf(section: LiveSection): Int = bySection.getValue(section.key)

    /** Fila en la que se entra: Favoritos, en el último canal visto si está; sin favoritos, ese canal donde salga. */
    fun entry(lastChannelId: String?): Int {
        val favorites = bySection[FAVORITES_KEY] ?: return indexOf(null, lastChannelId)
        return byKey["$FAVORITES_KEY/$lastChannelId"] ?: favorites
    }

    /** Fila guardada; si ya no existe, la primera del canal en el que se entra; si no, la primera. */
    fun indexOf(rowKey: String?, channelId: String?): Int = byKey[rowKey] ?: byChannel[channelId] ?: first
}

internal const val FAVORITES_KEY = "favorites"
private const val RECENT_KEY = "recent"
private const val OTHER_KEY = "other"

/**
 * Favoritos, Recientes, los grupos (en su orden, y los de otros países
 * detrás) y, al final, los canales sin grupo. Nada vacío.
 */
internal fun liveSections(
    ui:        LiveTvUiState,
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
        add(LiveSection(FAVORITES_KEY, favorites, ui.channels.filter { it.id in ui.favorites }))
        add(LiveSection(RECENT_KEY, recent, ui.recentChannels))
        groups.forEach { add(LiveSection("group:${group(it)}", labels.getValue(it), byGroup[group(it)].orEmpty())) }
        add(LiveSection(OTHER_KEY, other, ui.channels.filter { group(it.groupName) !in known }))
    }.filter { it.channels.isNotEmpty() }
}

@Composable
internal fun rememberLiveRows(ui: LiveTvUiState): LiveRows {
    val favorites = stringResource(R.string.livetv_filter_favorites)
    val recent = stringResource(R.string.livetv_filter_recent)
    val other = stringResource(R.string.livetv_section_other)
    return remember(ui.channels, ui.groups, ui.favorites, ui.recentIds, favorites) {
        LiveRows(liveSections(ui, favorites, recent, other))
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
