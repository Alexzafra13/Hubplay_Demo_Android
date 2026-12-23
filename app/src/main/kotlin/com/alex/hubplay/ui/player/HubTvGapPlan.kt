package com.alex.hubplay.ui.player

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvSlot
import java.time.Instant
import java.time.ZoneId

/** Qué se enseña en un hueco y en qué orden (como `gapItem` en la web). Puro, para probarlo. */
internal object HubTvGapPlan {

    sealed interface GapItem {
        /** El tráiler que lleva, si lo lleva. */
        val trailerKey: String?

        /** Un programa con su hora; [first] = el que viene ahora. */
        @Immutable
        data class Promo(val slot: HubTvSlot, val first: Boolean, override val trailerKey: String? = null) : GapItem

        /** Un estreno de cine: solo su tráiler. */
        @Immutable
        data class Premiere(val film: HubTvPremiere) : GapItem {
            override val trailerKey: String get() = film.trailerKey
        }

        /** El cartel: dos o tres películas a la vez. */
        @Immutable
        data class Board(val slots: List<HubTvSlot>, val tonight: Boolean) : GapItem {
            override val trailerKey: String? get() = null
        }
    }

    /**
     * Lo que toca en el turno [turn]. Primera vuelta: promos y estrenos
     * alternados, con su tráiler si da tiempo ([fits]), y el cartel en
     * tercer lugar; después, las promos sin tráiler y el cartel. Cada hueco
     * empieza por otro estreno (según [start]). Habiendo estrenos, lo que
     * viene se anuncia sin su tráiler: está a punto de empezar.
     */
    fun item(
        turn: Int,
        promos: List<HubTvSlot>,
        premieres: List<HubTvPremiere>,
        start: Instant,
        fits: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): GapItem? {
        val cards = promos.mapIndexed { i, s -> GapItem.Promo(s, first = i == 0) }
        val board = board(promos, zone)
        val firstPass = firstPass(cards, premieres, start, board)
        if (turn < firstPass.size) {
            val item = firstPass[turn]
            return when {
                item is GapItem.Promo && fits && !(item.first && premieres.isNotEmpty()) ->
                    item.copy(trailerKey = item.slot.trailerKey)
                // Ya no da tiempo a un estreno: lo que viene.
                item is GapItem.Premiere && !fits -> cards.firstOrNull()
                else -> item
            }
        }
        val loop = cards + listOfNotNull(board)
        return if (loop.isEmpty()) null else loop[(turn - firstPass.size) % loop.size]
    }

    /** El siguiente turno que enseña otra cosa que [current]; null si no hay más que eso. */
    fun following(turn: Int, current: GapItem?, itemAt: (Int) -> GapItem?): Int? =
        (turn + 1..turn + LOOKAHEAD).firstOrNull { itemAt(it) != current }

    private fun firstPass(
        cards: List<GapItem.Promo>,
        premieres: List<HubTvPremiere>,
        start: Instant,
        board: GapItem.Board?,
    ): List<GapItem> {
        val count = minOf(premieres.size, PREMIERES_PER_GAP)
        val from = (start.epochSecond / SECONDS_PER_MINUTE).toInt()
        val items = mutableListOf<GapItem>()
        for (i in 0 until maxOf(cards.size, count)) {
            cards.getOrNull(i)?.let { items += it }
            if (i < count) items += GapItem.Premiere(premieres[(from + i) % premieres.size])
        }
        if (board != null) items.add(minOf(BOARD_TURN, items.size), board)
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

    /** Con menos hueco que esto ni se prueba un tráiler: solo se ven los que caben enteros. */
    const val MIN_TRAILER_MS = 90_000L

    private const val PREMIERES_PER_GAP = 3
    private const val SECONDS_PER_MINUTE = 60
    private const val LOOKAHEAD = 12
    private const val BOARD_TURN = 2
    private const val BOARD_MAX = 3
    private const val NIGHT_FROM = 20
    private const val NIGHT_TO = 6
}
