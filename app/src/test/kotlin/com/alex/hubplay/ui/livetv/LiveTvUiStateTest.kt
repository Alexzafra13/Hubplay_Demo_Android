package com.alex.hubplay.ui.livetv

import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Las secciones de TV en directo y el canal en el que se entra. */
class LiveTvUiStateTest {

    @Test
    fun `sections go favorites, recent, groups and ungrouped, without empty ones`() {
        val ui = LiveTvUiState(
            channels  = listOf(channel("c1", "Cine"), channel("c2", "deportes"), channel("c3"), channel("c4", "Cine")),
            groups    = listOf("Deportes", "Vacío", "Cine"),
            favorites = setOf("c4", "c1"),
            recentIds = listOf("c3", "gone", "c1"),
        )

        val sections = liveSections(ui, "Favoritos", "Recientes", "Otros").map { it.label to it.channels.map(LiveChannel::id) }

        assertThat(sections).containsExactly(
            "Favoritos" to listOf("c1", "c4"),
            "Recientes" to listOf("c3", "c1"),
            "Deportes" to listOf("c2"),
            "Cine" to listOf("c1", "c4"),
            "Otros" to listOf("c3"),
        ).inOrder()
    }

    @Test
    fun `without favorites or history only the groups are left`() {
        val ui = LiveTvUiState(channels = listOf(channel("c1", "Cine")), groups = listOf("Cine"))

        assertThat(liveSections(ui, "Favoritos", "Recientes", "Otros").map { it.label }).containsExactly("Cine")
    }

    @Test
    fun `entry channel is the last watched one that still exists`() {
        val channels = listOf(channel("c1"), channel("c2"))

        assertThat(entryChannelId(channels, listOf("gone", "c2", "c1"))).isEqualTo("c2")
        assertThat(entryChannelId(channels, emptyList())).isNull()
    }

    @Test
    fun `the current row is the saved one, else the entry channel, else the first`() {
        val both = channel("c2", "Cine")
        val rows = LiveRows(
            listOf(LiveSection("favorites", "Favoritos", listOf(both)), LiveSection("group:cine", "Cine", listOf(channel("c1"), both))),
        )

        // Títulos en 0 y 2; c2 sale dos veces.
        assertThat(rows.indexOf("group:cine/c2", "c1")).isEqualTo(4)
        assertThat(rows.indexOf("favorites/gone", "c2")).isEqualTo(1)
        assertThat(rows.indexOf(null, "c1")).isEqualTo(3)
        assertThat(rows.indexOf("group:cine/", "gone")).isEqualTo(1)
        assertThat(rows.firstOf(rows.sections[1])).isEqualTo(3)
        assertThat(LiveRows(emptyList()).first).isEqualTo(-1)
    }

    @Test
    fun `groups from other countries go after the ones from here`() {
        val names = listOf("8K| SPORT", "AR| CINE", "ES| CINE ᴿᴬᵂ", "Pluto")
        val ui = LiveTvUiState(channels = names.mapIndexed { i, name -> channel("c$i", name) }, groups = names)

        assertThat(liveSections(ui, "Favoritos", "Recientes", "Otros", "ES").map { it.label })
            .containsExactly("CINE", "Pluto", "8K| SPORT", "AR| CINE").inOrder()
    }

    @Test
    fun `enters on favorites, on the last watched channel if it is one`() {
        val (c1, c2, c3) = listOf(channel("c1"), channel("c2"), channel("c3"))
        val group = LiveSection("group:cine", "Cine", listOf(c1, c2, c3))
        val rows = LiveRows(listOf(LiveSection(FAVORITES_KEY, "Favoritos", listOf(c1, c3)), group))

        assertThat(rows.entry("c3")).isEqualTo(2)
        assertThat(rows.entry("c2")).isEqualTo(1)
        assertThat(LiveRows(listOf(group)).entry("c2")).isEqualTo(2)
    }

    @Test
    fun `what happens in the player reaches the list`() {
        val ui = LiveTvUiState(favorites = setOf("c1"), recentIds = listOf("c1", "c2"), tunedChannelId = "c1")

        assertThat(ui.after(LiveTvEvent.Playing("c3")).tunedChannelId).isEqualTo("c3")
        assertThat(ui.after(LiveTvEvent.Playing("c3")).recentIds).containsExactly("c1", "c2").inOrder()
        assertThat(ui.after(LiveTvEvent.Watched("c2")).recentIds).containsExactly("c2", "c1").inOrder()
        assertThat(ui.after(LiveTvEvent.Favorite("c2", on = true)).favorites).containsExactly("c1", "c2")
        assertThat(ui.after(LiveTvEvent.Favorite("c1", on = false)).favorites).isEmpty()
    }

    // ─── helpers ─────────────────────────────────────────────────────────

    private fun channel(id: String, group: String = "") = LiveChannel(
        id           = id,
        name         = "Channel $id",
        number       = 1,
        groupName    = group,
        category     = "",
        logoUrl      = null,
        logoInitials = null,
        logoBg       = null,
        logoFg       = null,
        libraryId    = "lib1",
        isActive     = true,
        healthStatus = "ok",
    )
}
