package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Las filas de Inicio: las mismas reglas que `homeRows.ts` de la web. */
class HomeRowsTest {

    private fun list(addon: String, id: String, platform: String? = null) =
        OnlineList(addon, addon, "movie", id, id, paged = true, defaultHidden = false, platform = platform)

    private fun section(type: String, visible: Boolean, key: String? = null, unavailable: Boolean = false) =
        HomeSectionDto(id = "$type:$key", type = type, visible = visible, key = key, unavailable = unavailable)

    private fun List<HomeRow>.on() = filter { it.visible }.map { it.id }

    @Test
    fun `without anything saved the eight rows show in the default order`() {
        assertThat(homeRows(emptyList(), lists = null)).isEqualTo(HomeRowId.ALL.map { HomeRow(it) })
    }

    @Test
    fun `saved order wins, new rows go last and new add-on lists start off`() {
        val rows = homeRows(
            saved = listOf(HomeRow(HomeRowId.CINEMA), HomeRow(HomeRowId.LIVE, visible = false)),
            lists = listOf(list("trakt", "watchlist"), list("tmdb", "trending")),
        )

        assertThat(rows.take(2)).containsExactly(HomeRow(HomeRowId.CINEMA), HomeRow(HomeRowId.LIVE, false)).inOrder()
        // Las de TMDb ya tienen su fila: no salen sueltas.
        assertThat(rows.last()).isEqualTo(HomeRow("list:trakt/movie/watchlist", visible = false))
        assertThat(rows).hasSize(HomeRowId.ALL.size + 1)
    }

    @Test
    fun `an add-on list that is gone is dropped only once the lists are known`() {
        val saved = listOf(HomeRow("list:trakt/movie/old"))

        assertThat(homeRows(saved, lists = null).first().id).isEqualTo("list:trakt/movie/old")
        assertThat(homeRows(saved, lists = emptyList()).map { it.id }).containsExactlyElementsIn(HomeRowId.ALL)
    }

    @Test
    fun `the old long layout keeps off what was fully off`() {
        val rows = rowsFromLayout(
            listOf(
                section("continue_watching", visible = false),
                section("next_up", visible = true), // la mitad encendida cuenta
                section("live_now", visible = false, unavailable = true), // la apagó el servidor
                section("peer_recent", visible = false),
                section("online_list", visible = false, key = "tmdb/all/provider:8"),
                section("online_list", visible = false, key = "tmdb/movie/now_playing"),
                section("online_list", visible = true, key = "tmdb/movie/upcoming"),
            ),
        )

        assertThat(rows.on()).containsExactly(
            HomeRowId.CONTINUE, HomeRowId.LIVE, HomeRowId.RECENT, HomeRowId.RECOMMENDED, HomeRowId.TRENDING, HomeRowId.CINEMA,
        ).inOrder()
    }

    @Test
    fun `preferences are read as the web writes them`() = runTest {
        val prefs = FakePreferences(
            stored = mutableMapOf(
                "home.rows" to """[{"id":"friends","visible":true},{"id":"live","visible":false}]""",
                "home.platform" to "\"provider:8\"",
                "home.region" to "\"MX\"",
            ),
        ).repository.load()

        assertThat(prefs.rows).containsExactly(HomeRow("friends"), HomeRow("live", visible = false)).inOrder()
        assertThat(prefs.platform).isEqualTo("provider:8")
        assertThat(prefs.region).isEqualTo("MX")
    }

    @Test
    fun `without saved rows the old layout decides, and saving announces the change`() = runTest {
        val fake = FakePreferences(layout = listOf(section("peer_recent", visible = false)))
        val repo = fake.repository

        assertThat(repo.load().rows).contains(HomeRow(HomeRowId.FRIENDS, visible = false))

        repo.save(listOf(HomeRow(HomeRowId.LIVE)))
        repo.savePlatform("provider:8")

        assertThat(repo.version.value).isEqualTo(1)
        assertThat(fake.stored["home.rows"]).isEqualTo("""[{"id":"live","visible":true}]""")
        assertThat(fake.stored["home.platform"]).isEqualTo("\"provider:8\"")
    }

    @Test
    fun `continue watching mixes everything by date without repeating a series`() {
        val episode = Content.Episode(id = "e1", title = "Dark", seriesId = "s1", lastPlayedAt = 30)
        val sources = ContinueSources(
            local  = listOf(episode, Content.Movie(id = "m1", title = "Dune", lastPlayedAt = 10)),
            nextUp = listOf(
                Content.Episode(id = "e2", title = "Dark", seriesId = "s1", lastPlayedAt = 40),
                Content.Episode(id = "e9", title = "Lost", seriesId = "s2", lastPlayedAt = 20),
            ),
            shared = listOf(Content.Shared(id = "p1", title = "El faro", peerId = "a", peerName = "Pedro", lastPlayedAt = 50)),
        )

        assertThat(sources.all.map { it.id }).containsExactly("p1", "e1", "e9", "m1").inOrder()
        assertThat(sources.canRemove(episode)).isTrue()
        assertThat(sources.all.filter { sources.canRemove(it) }.map { it.id }).containsExactly("e1", "m1")
    }

    @Test
    fun `server dates become epoch millis, and nonsense is zero`() {
        assertThat(epochMillis("1970-01-01T00:00:01Z")).isEqualTo(1_000L)
        assertThat(epochMillis("1970-01-01T01:00:01.5+01:00")).isEqualTo(1_500L)
        assertThat(epochMillis("ayer")).isEqualTo(0L)
        assertThat(epochMillis(null)).isEqualTo(0L)
    }
}
