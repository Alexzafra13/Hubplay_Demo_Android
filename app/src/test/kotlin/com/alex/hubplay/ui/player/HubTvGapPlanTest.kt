package com.alex.hubplay.ui.player

import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.ui.player.HubTvGapPlan.GapItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Qué se anuncia en un hueco y cuándo hay cartel. */
class HubTvGapPlanTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun slot(hourUtc: Int, kind: String = "movie") = HubTvSlot(
        start = Instant.parse("2026-12-22T00:00:00Z").plusSeconds(hourUtc * 3600L), end = Instant.EPOCH, kind = kind,
        itemId = "$hourUtc", title = "$hourUtc", subtitle = "", posterUrl = null, backdropUrl = null, logoUrl = null,
    )

    private fun board(vararg slots: HubTvSlot) =
        HubTvGapPlan.items(slots.toList(), madrid).filterIsInstance<GapItem.Board>().singleOrNull()

    @Test
    fun `what follows goes first and the board third`() {
        val items = HubTvGapPlan.items(listOf(slot(18), slot(20), slot(22), slot(23)), madrid)

        assertThat(items.first()).isEqualTo(GapItem.Promo(slot(18), first = true))
        assertThat(items[2]).isInstanceOf(GapItem.Board::class.java)
        assertThat(items).hasSize(5)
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
        assertThat(HubTvGapPlan.items(emptyList(), madrid)).isEmpty()
    }
}
