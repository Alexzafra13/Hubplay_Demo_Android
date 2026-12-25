package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.key
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant

/** En qué parte de la pantalla está el mando. */
internal enum class LiveArea { Reorder, Categories, Channels }

/** Dónde está el mando dentro de la pantalla y cómo se pasa de una zona a otra. */
@Stable
internal class LiveBoardState(
    private val scope:  CoroutineScope,
    private val slotPx: Int,
    start:              LivePlace,
) {
    var sectionKey by mutableStateOf(start.sectionKey)
        private set
    var channelId by mutableStateOf(start.channelId)
    val place: LivePlace get() = LivePlace(sectionKey, channelId)
    var column by mutableStateOf(LiveColumn.Now)
    var area = LiveArea.Channels
        private set
    private var below = LiveArea.Channels

    val list = LazyListState()
    val categories = LazyListState()
    val row = FocusRequester()
    val category = FocusRequester()
    val reorder = FocusRequester()

    /** A dónde se vuelve desde el menú. */
    val entry: () -> FocusRequester = { requesterOf(area) }

    private fun requesterOf(area: LiveArea) = when (area) {
        LiveArea.Reorder    -> reorder
        LiveArea.Categories -> category
        LiveArea.Channels   -> row
    }

    fun onFocus(focused: LiveArea) {
        if (focused != LiveArea.Reorder) below = focused
        area = focused
    }

    fun toReorder() = go(LiveArea.Reorder)
    fun toCategories() {
        column = LiveColumn.Now
        go(LiveArea.Categories)
    }

    fun toBelow() = go(below)

    private fun go(target: LiveArea) {
        scope.launch { requestWhenReady(requesterOf(target)) }
    }

    /** ← en un canal: siguiente, ahora, logo y, por último, los bloques. */
    fun left(from: LiveColumn?, repeated: Boolean) {
        when (from) {
            LiveColumn.Next -> column = LiveColumn.Now
            LiveColumn.Now  -> column = LiveColumn.Logo
            else            -> if (!repeated) toCategories()
        }
    }

    fun right(from: LiveColumn?) {
        column = if (from == LiveColumn.Logo) LiveColumn.Now else LiveColumn.Next
    }

    /** Enseña un bloque por el canal [channelId] sin tocar el foco. */
    suspend fun show(section: LiveSection, channelId: String? = firstChannelId(section.channels)) {
        sectionKey = section.key
        this.channelId = channelId
        // Un frame para que la lista tenga ya los canales del bloque y otro para que exista la fila.
        withFrameNanos { }
        list.scrollToItem(section.indexOf(channelId), -slotPx)
        withFrameNanos { }
    }

    /** Entra en un bloque; si ya es el que se ve, por donde estaba. */
    fun enter(section: LiveSection) {
        column = LiveColumn.Now
        if (section.key == sectionKey) go(LiveArea.Channels) else enter(section, firstChannelId(section.channels))
    }

    /** Entra en un bloque por un canal y, ya con el foco en él, hace [then]. */
    fun enter(section: LiveSection, channelId: String?, then: () -> Unit = {}) {
        scope.launch {
            show(section, channelId)
            requestWhenReady(row)
            then()
        }
    }

    /** ← en los bloques: a Favoritos, por muy abajo que se esté; false = ya se está ahí o encima, o no hay. */
    fun toFavorites(sections: LiveSections, from: String?): Boolean {
        val favorites = sections.favorites ?: return false
        if (from == favorites.key || from == sections.all.key) return false
        scope.launch {
            categories.scrollToItem(0)
            show(favorites)
            requestWhenReady(category)
        }
        return true
    }
}

/** Una fila: en qué bloque y qué canal (el mismo sale en varios). */
@Immutable
internal data class LivePlace(val sectionKey: String, val channelId: String?)

/**
 * A qué fila se vuelve desde otra pantalla. Del reproductor: al mismo
 * bloque, en el canal que se estuviera viendo. De ordenar: a la misma fila.
 * Desde otra pestaña no hay vuelta y se entra de nuevo, por el canal 1.
 */
@Stable
internal class LiveReturn(
    private val section: MutableState<String?>,
    private val channel: MutableState<String?>,
    private val played:  MutableState<Boolean>,
) {
    fun leave(place: LivePlace, toPlayer: Boolean) {
        section.value = place.sectionKey
        channel.value = place.channelId
        played.value = toPlayer
    }

    fun take(sections: LiveSections, tunedId: String?): LivePlace {
        val saved = section.value ?: return LivePlace(sections.all.key, firstChannelId(sections.all.channels))
        section.value = null
        val channelId = if (played.value) tunedId else channel.value
        // Quitado del bloque entretanto (un favorito): se le busca entre todos.
        val shown = sections.of(saved).takeIf { channelId in it } ?: sections.all
        return LivePlace(shown.key, channelId)
    }
}

@Composable
internal fun rememberLiveReturn(): LiveReturn {
    val section = rememberSaveable { mutableStateOf<String?>(null) }
    val channel = rememberSaveable { mutableStateOf<String?>(null) }
    val played = rememberSaveable { mutableStateOf(false) }
    return remember { LiveReturn(section, channel, played) }
}

/**
 * La fila actual. Se pasa entera y cada parte lee solo lo suyo: al moverse
 * se recomponen la fila que pierde el foco y la que lo gana, no la pantalla.
 */
@Stable
internal class CurrentRow(val sections: LiveSections, state: LiveBoardState) {
    val section by derivedStateOf { sections.of(state.sectionKey) }
    val index by derivedStateOf { section.indexOf(state.channelId) }
    val channel: LiveChannel get() = section.channels[index]
}

/** Lo que cambia en las filas sin moverse: la guía, la hora y los favoritos. */
@Immutable
internal class LiveRowData(
    private val schedule:  Map<String, List<EpgProgram>>,
    private val favorites: Set<String>,
    nowEpoch:              Long,
) {
    private val time: Instant = Instant.ofEpochMilli(nowEpoch)

    /** Sin "a continuación" (canales sin guía), esa columna cae en la de ahora. */
    fun rowState(channel: LiveChannel, column: LiveColumn?): LiveRowState {
        val programs = schedule[channel.id]
        val next = programs?.firstOrNull { it.startTime.isAfter(time) }
        return LiveRowState(
            now        = programs?.firstOrNull { it.isLiveAt(time) },
            next       = next,
            time       = time,
            isFavorite = channel.id in favorites,
            isLoading  = programs == null,
            column     = if (column == LiveColumn.Next && next == null) LiveColumn.Now else column,
        )
    }
}
