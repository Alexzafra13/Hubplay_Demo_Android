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

    /**
     * El hueco entero, en corto: "18" una promo, "18+t" con tráiler, "E1" un
     * estreno, "cartel". Cada tráiler dura [trailerS] y las tarjetas, 12 s.
     */
    private fun gap(
        seconds: Long,
        promos: List<HubTvSlot>,
        premieres: List<HubTvPremiere> = emptyList(),
        trailerS: Long = 140,
    ): List<String> {
        val shown = mutableListOf<String>()
        var left = seconds
        var turn: HubTvGapPlan.Turn? = null
        while (left > 0) {
            turn = HubTvGapPlan.next(turn, promos, premieres, Instant.EPOCH, left * 1000, madrid)
            val hasTrailer = turn.item?.trailerKey != null
            shown += name(turn.item)
            left -= if (hasTrailer) trailerS else 12
        }
        return shown
    }

    private fun name(item: GapItem?) = when (item) {
        is GapItem.Promo -> item.slot.title + if (item.trailerKey != null) "+t" else ""
        is GapItem.Premiere -> item.film.title
        is GapItem.Board -> "cartel"
        null -> "nada"
    }

    private fun board(vararg slots: HubTvSlot): GapItem.Board? {
        val first = HubTvGapPlan.next(null, slots.toList(), emptyList(), Instant.EPOCH, 0, madrid)
        return generateSequence(first) { HubTvGapPlan.next(it, slots.toList(), emptyList(), Instant.EPOCH, 0, madrid) }
            .take(slots.size + 1).map { it.item }.filterIsInstance<GapItem.Board>().firstOrNull()
    }

    @Test
    fun `like at the cinema, new films and then the trailer of what starts`() {
        assertThat(gap(480, listOf(slot(18)), films)).containsExactly("18", "E0", "E1", "18+t", "18", "18", "18", "18").inOrder()
    }

    @Test
    fun `a short break is the trailer of what starts`() {
        assertThat(gap(180, listOf(slot(18), slot(20)), films).take(3)).containsExactly("18+t", "18", "20").inOrder()
    }

    @Test
    fun `if what starts has no trailer, new films go on until the end`() {
        val episode = slot(18, kind = "episode").copy(trailerKey = null)

        assertThat(gap(320, listOf(episode), films).take(3)).containsExactly("18", "E0", "E1").inOrder()
    }

    @Test
    fun `a long gap also has the films of later, each trailer once and the one that starts last`() {
        val shown = gap(1200, listOf(slot(18), slot(20)), films)

        assertThat(shown.take(6)).containsExactly("18", "E0", "E1", "cartel", "E2", "20+t").inOrder()
        assertThat(shown.filter { it.endsWith("+t") }).containsExactly("20+t", "18+t").inOrder()
        assertThat(shown.takeLastWhile { it != "18+t" }.size).isAtMost(9)
    }

    @Test
    fun `without time for a trailer there are only cards`() {
        assertThat(gap(60, listOf(slot(18), slot(20)), films)).containsExactly("18", "18", "18", "cartel", "18").inOrder()
    }

    @Test
    fun `a new film leaves room for the trailer of what starts`() {
        val first = HubTvGapPlan.next(null, listOf(slot(18)), films, Instant.EPOCH, 480_000, madrid)
        val film = HubTvGapPlan.next(first, listOf(slot(18)), films, Instant.EPOCH, 468_000, madrid)

        assertThat(film.reserveMs).isEqualTo(150_000)
    }

    @Test
    fun `turns that repeat what is on screen are skipped`() {
        val items = listOf("a", "a", "b").map { GapItem.Promo(slot(1).copy(title = it), first = false) }
        val first = HubTvGapPlan.Turn(0, items[0])

        val next = HubTvGapPlan.following(first) { HubTvGapPlan.Turn(it.number + 1, items[(it.number + 1) % 3]) }
        assertThat(next?.number).isEqualTo(2)
        assertThat(HubTvGapPlan.following(first) { HubTvGapPlan.Turn(it.number + 1, items[0]) }).isNull()
    }

    @Test
    fun `another gap starts with another premiere`() {
        val start = Instant.ofEpochSecond(60)
        val first = HubTvGapPlan.next(null, listOf(slot(18)), films, start, 480_000, madrid)

        assertThat(name(HubTvGapPlan.next(first, listOf(slot(18)), films, start, 468_000, madrid).item)).isEqualTo("E1")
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
        assertThat(gap(12, emptyList())).containsExactly("nada")
    }
}
