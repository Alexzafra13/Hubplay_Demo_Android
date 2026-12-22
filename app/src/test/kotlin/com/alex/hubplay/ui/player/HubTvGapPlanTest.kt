package com.alex.hubplay.ui.player

import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.ui.player.HubTvGapPlan.GapItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Qué se anuncia en un hueco y cuándo hay cartel. */
class HubTvGapPlanTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun slot(hourUtc: Int, kind: String = "movie") = HubTvSlot(
        start = Instant.parse("2026-12-22T00:00:00Z").plusSeconds(hourUtc * 3600L), end = Instant.EPOCH, kind = kind,
        itemId = "$hourUtc", title = "$hourUtc", subtitle = "", posterUrl = null, backdropUrl = null, logoUrl = null,
        trailerKey = "t$hourUtc",
    )

    private fun film(n: Int) = HubTvPremiere("E$n", LocalDate.of(2026, 12, 25), inTheaters = false, trailerKey = "e$n")
    private val films = listOf(film(0), film(1), film(2), film(3))

    /** Los turnos seguidos, en corto: "18" una promo, "18+t" con tráiler, "E1" un estreno, "cartel". */
    private fun turns(count: Int, promos: List<HubTvSlot>, premieres: List<HubTvPremiere> = emptyList(), fits: Boolean = true) =
        List(count) { turn ->
            when (val item = HubTvGapPlan.item(turn, promos, premieres, Instant.EPOCH, fits, madrid)) {
                is GapItem.Promo -> item.slot.title + if (item.trailerKey != null) "+t" else ""
                is GapItem.Premiere -> item.film.title
                is GapItem.Board -> "cartel"
                null -> "nada"
            }
        }

    private fun board(vararg slots: HubTvSlot) =
        List(slots.size + 1) { HubTvGapPlan.item(it, slots.toList(), emptyList(), Instant.EPOCH, fits = false, madrid) }
            .filterIsInstance<GapItem.Board>().firstOrNull()

    @Test
    fun `promos bring their trailer once, then go round without it`() {
        assertThat(turns(7, listOf(slot(18), slot(20), slot(22))))
            .containsExactly("18+t", "20+t", "cartel", "22+t", "18", "20", "22").inOrder()
    }

    @Test
    fun `premieres alternate with promos and what follows goes without trailer`() {
        assertThat(turns(8, listOf(slot(18), slot(20)), films))
            .containsExactly("18", "E0", "cartel", "20+t", "E1", "E2", "18", "20").inOrder()
    }

    @Test
    fun `without time for a trailer there are only cards`() {
        assertThat(turns(5, listOf(slot(18), slot(20)), films, fits = false))
            .containsExactly("18", "18", "cartel", "20", "18").inOrder()
    }

    @Test
    fun `turns that repeat what is on screen are skipped`() {
        val items = listOf("a", "a", "b").map { GapItem.Promo(slot(1).copy(title = it), first = false) }

        assertThat(HubTvGapPlan.following(0, items[0]) { items[it % 3] }).isEqualTo(2)
        assertThat(HubTvGapPlan.following(0, items[0]) { items[0] }).isNull()
    }

    @Test
    fun `another gap starts with another premiere`() {
        val later = HubTvGapPlan.item(1, listOf(slot(18)), films, Instant.ofEpochSecond(60), fits = true, madrid)

        assertThat((later as GapItem.Premiere).film.title).isEqualTo("E1")
    }

    @Test
    fun `with two films at night the board is tonight's, in the local time`() {
        // Las 19:00 UTC son las 20:00 en Madrid: ya es de noche.
        val board = board(slot(12), slot(19), slot(21))

        assertThat(board?.tonight).isTrue()
        assertThat(board?.slots?.map { it.title }).containsExactly("19", "21").inOrder()
    }

    @Test
    fun `without two at night it shows what comes, at most three films`() {
        val board = board(slot(8), slot(9, kind = "episode"), slot(10), slot(12), slot(14))

        assertThat(board?.tonight).isFalse()
        assertThat(board?.slots?.map { it.title }).containsExactly("8", "10", "12").inOrder()
    }

    @Test
    fun `a single film has no board`() {
        assertThat(board(slot(21), slot(22, kind = "episode"))).isNull()
        assertThat(turns(1, emptyList())).containsExactly("nada")
    }
}
