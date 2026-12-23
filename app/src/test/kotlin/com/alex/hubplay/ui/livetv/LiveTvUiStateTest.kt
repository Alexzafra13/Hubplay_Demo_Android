package com.alex.hubplay.ui.livetv

import com.alex.hubplay.data.LiveChannel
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
