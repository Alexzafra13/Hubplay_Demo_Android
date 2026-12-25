package com.alex.hubplay.ui.livetv

import androidx.compose.runtime.mutableStateOf
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Las secciones de TV en directo y el canal en el que se entra. */
class LiveTvUiStateTest {

    @Test
    fun `sections go all, favorites, recent, groups and ungrouped, without empty ones`() {
        val ui = LiveTvUiState(
            channels  = listOf(channel("c1", "Cine"), channel("c2", "deportes"), channel("c3"), channel("c4", "Cine")),
            groups    = listOf("Deportes", "Vacío", "Cine"),
            favorites = setOf("c4", "c1"),
            recentIds = listOf("c3", "gone", "c1"),
        )

        val sections = sectionsOf(ui).map { it.label to it.channels.map(LiveChannel::id) }

        assertThat(sections).containsExactly(
            "Todos" to listOf("c1", "c2", "c3", "c4"),
            "Favoritos" to listOf("c1", "c4"),
            "Recientes" to listOf("c3", "c1"),
            "Deportes" to listOf("c2"),
            "Cine" to listOf("c1", "c4"),
            "Otros" to listOf("c3"),
        ).inOrder()
    }

    @Test
    fun `without favorites or history only all and the groups are left`() {
        val ui = LiveTvUiState(channels = listOf(channel("c1", "Cine")), groups = listOf("Cine"))

        assertThat(sectionsOf(ui).map { it.label }).containsExactly("Todos", "Cine").inOrder()
    }

    @Test
    fun `the backdrop on entry is the last watched channel that still exists`() {
        val channels = listOf(channel("c1"), channel("c2"))

        assertThat(lastWatchedId(channels, listOf("gone", "c2", "c1"))).isEqualTo("c2")
        assertThat(lastWatchedId(channels, emptyList())).isNull()
    }

    @Test
    fun `enters on channel 1, with the HubPlay TV ones above`() {
        assertThat(firstChannelId(listOf(channel("hubtv:a"), channel("c1"), channel("c2")))).isEqualTo("c1")
        assertThat(firstChannelId(listOf(channel("hubtv:a")))).isEqualTo("hubtv:a")
        assertThat(firstChannelId(emptyList())).isNull()
    }

    @Test
    fun `finds the row of a channel, else the first`() {
        val section = LiveSection("group:cine", "Cine", listOf(channel("c1"), channel("c2")))

        assertThat(section.indexOf("c2")).isEqualTo(1)
        assertThat(section.indexOf("gone")).isEqualTo(0)
    }

    @Test
    fun `groups from other countries go after the ones from here`() {
        val names = listOf("8K| SPORT", "AR| CINE", "ES| CINE ᴿᴬᵂ", "Pluto")
        val ui = LiveTvUiState(channels = names.mapIndexed { i, name -> channel("c$i", name) }, groups = names)

        assertThat(liveSections(ui, "Todos", "Favoritos", "Recientes", "Otros", "ES").map { it.label })
            .containsExactly("Todos", "CINE", "Pluto", "8K| SPORT", "AR| CINE").inOrder()
    }

    @Test
    fun `comes back to the same block, or to all if the channel is no longer there`() {
        val (c1, c2, c3) = listOf(channel("c1"), channel("c2"), channel("c3"))
        val sections = LiveSections(
            listOf(LiveSection("all", "Todos", listOf(c1, c2, c3)), LiveSection(FAVORITES_KEY, "Favoritos", listOf(c1, c3))),
        )
        val back = LiveReturn(mutableStateOf(null), mutableStateOf(null), mutableStateOf(false))
        fun afterPlaying(watched: String): LivePlace {
            back.leave(LivePlace(FAVORITES_KEY, "c1"), toPlayer = true)
            return back.take(sections, tunedId = watched)
        }

        assertThat(afterPlaying("c3")).isEqualTo(LivePlace(FAVORITES_KEY, "c3"))
        assertThat(afterPlaying("c2")).isEqualTo(LivePlace("all", "c2"))
        // Sin haber salido desde aquí se entra de nuevo, por el primero.
        assertThat(back.take(sections, tunedId = "c3")).isEqualTo(LivePlace("all", "c1"))
        assertThat(sections.of("group:gone")).isEqualTo(sections.all)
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

    private fun sectionsOf(ui: LiveTvUiState) = liveSections(ui, "Todos", "Favoritos", "Recientes", "Otros")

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
