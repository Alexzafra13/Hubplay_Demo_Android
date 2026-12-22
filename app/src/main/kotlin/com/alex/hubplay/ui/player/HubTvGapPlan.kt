package com.alex.hubplay.ui.player

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.HubTvSlot
import java.time.ZoneId

/** Qué se enseña en un hueco y en qué orden (como `gapItem` en la web). Puro, para probarlo. */
internal object HubTvGapPlan {

    sealed interface GapItem {
        /** Un programa con su hora; [first] = el que viene ahora. */
        @Immutable
        data class Promo(val slot: HubTvSlot, val first: Boolean) : GapItem

        /** El cartel: dos o tres películas a la vez. */
        @Immutable
        data class Board(val slots: List<HubTvSlot>, val tonight: Boolean) : GapItem
    }

    /** Las promos en orden y el cartel en tercer lugar; luego se repite. */
    fun items(promos: List<HubTvSlot>, zone: ZoneId = ZoneId.systemDefault()): List<GapItem> {
        val items = promos.mapIndexedTo(mutableListOf<GapItem>()) { i, s -> GapItem.Promo(s, first = i == 0) }
        board(promos, zone)?.let { items.add(minOf(BOARD_TURN, items.size), it) }
        return items
    }

    /** Las de esta noche si hay al menos dos; si no, las que vengan. Con una sola no hay cartel. */
    private fun board(promos: List<HubTvSlot>, zone: ZoneId): GapItem.Board? {
        val movies = promos.filter { it.isMovie }
        val night = movies.filter { isNight(it, zone) }
        val tonight = night.size >= 2
        val shown = (if (tonight) night else movies).take(BOARD_MAX)
        return if (shown.size >= 2) GapItem.Board(shown, tonight) else null
    }

    fun isNight(slot: HubTvSlot, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        slot.start.atZone(zone).hour.let { it >= NIGHT_FROM || it < NIGHT_TO }

    private const val BOARD_TURN = 2
    private const val BOARD_MAX = 3
    private const val NIGHT_FROM = 20
    private const val NIGHT_TO = 6
}
