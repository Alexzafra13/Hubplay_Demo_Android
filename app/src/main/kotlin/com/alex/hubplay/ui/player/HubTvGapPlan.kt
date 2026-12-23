package com.alex.hubplay.ui.player

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvSlot
import java.time.Instant
import java.time.ZoneId

/** Qué se enseña en un hueco y en qué orden (como `nextGapTurn` en la web). Puro, para probarlo. */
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

    /** Un turno: cada uno es distinto aunque enseñe lo mismo. */
    data class Turn(
        val number: Int,
        val item: GapItem?,
        /** Lo que su tráiler deja libre para el de lo que viene. */
        val reserveMs: Long = 0,
        /** En qué turno salió el tráiler de lo que viene. */
        val ownAt: Int? = null,
    )

    /**
     * Lo que toca después de [prev], como en el cine: lo que viene (sin
     * tráiler), los estrenos, las demás promos con el suyo y, al final,
     * cuando ya no cabe otro, el tráiler de lo que viene. Un hueco corto
     * empieza por él. Después, las promos sin tráiler y el cartel.
     * [leftMs]: lo que hay para tráileres. Cada hueco empieza por otro
     * estreno (según [start]).
     */
    fun next(
        prev: Turn?,
        promos: List<HubTvSlot>,
        premieres: List<HubTvPremiere>,
        start: Instant,
        leftMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Turn {
        val number = prev?.let { it.number + 1 } ?: 0
        val ownAt = prev?.ownAt
        val cards = promos.mapIndexed { i, s -> GapItem.Promo(s, first = i == 0) }
        val ownKey = promos.firstOrNull()?.trailerKey.takeIf { ownAt == null }
        if (ownKey != null && leftMs in MIN_TRAILER_MS until OWN_TRAILER_MS + MIN_TRAILER_MS) {
            return Turn(number, cards.first().copy(trailerKey = ownKey), ownAt = number)
        }
        val reserve = if (ownKey != null) OWN_TRAILER_MS else 0L
        val board = board(promos, zone)
        val planned = if (ownAt == null) firstPass(cards, premieres, start, board).getOrNull(number) else null
        if (planned != null) {
            val fits = leftMs - reserve >= MIN_TRAILER_MS
            val item = when {
                planned is GapItem.Promo && fits && !planned.first -> planned.copy(trailerKey = planned.slot.trailerKey)
                // Ya no da tiempo a un estreno: lo que viene.
                planned is GapItem.Premiere && !fits -> cards.firstOrNull()
                else -> planned
            }
            return Turn(number, item, reserve)
        }
        val loop = cards + listOfNotNull(board)
        val index = if (ownAt == null) number else number - ownAt - 1
        return Turn(number, loop.getOrNull(index % maxOf(loop.size, 1)), reserve, ownAt)
    }

    /** El siguiente turno que enseña otra cosa que [current]; null si no hay más que eso. */
    fun following(current: Turn, nextOf: (Turn) -> Turn): Turn? =
        generateSequence(nextOf(current), nextOf).take(LOOKAHEAD).firstOrNull { it.item != current.item }

    private fun firstPass(
        cards: List<GapItem.Promo>,
        premieres: List<HubTvPremiere>,
        start: Instant,
        board: GapItem.Board?,
    ): List<GapItem> {
        val count = minOf(premieres.size, PREMIERES_PER_GAP)
        val from = (start.epochSecond / SECONDS_PER_MINUTE).toInt()
        val films = List(count) { GapItem.Premiere(premieres[(from + it) % premieres.size]) }
        val items = (cards.take(1) + films + cards.drop(1)).toMutableList()
        // El cartel, entre medias: con estrenos, tras los dos primeros.
        if (board != null) items.add(minOf(if (count > 0) BOARD_AFTER_FILMS else BOARD_TURN, items.size), board)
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

    /** Lo que se guarda al final para el tráiler de lo que viene. */
    private const val OWN_TRAILER_MS = 150_000L

    private const val PREMIERES_PER_GAP = 3
    private const val SECONDS_PER_MINUTE = 60
    private const val LOOKAHEAD = 12
    private const val BOARD_TURN = 2
    private const val BOARD_AFTER_FILMS = 3
    private const val BOARD_MAX = 3
    private const val NIGHT_FROM = 20
    private const val NIGHT_TO = 6
}
