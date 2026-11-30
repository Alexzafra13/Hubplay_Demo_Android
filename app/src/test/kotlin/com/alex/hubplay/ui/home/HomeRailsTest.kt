package com.alex.hubplay.ui.home

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeRailConfig
import com.alex.hubplay.data.HomeRailType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomeRailsTest {

    private fun movie(id: String) = Content.Movie(id = id, title = "T $id")

    private fun rail(id: String, type: HomeRailType, kind: String? = null) =
        HomeRailConfig(id = id, type = type, libraryId = null, title = id, libraryKind = kind)

    private val serverOrder = listOf(
        rail("cw", HomeRailType.ContinueWatching),
        rail("trending", HomeRailType.Trending),
        rail("live", HomeRailType.LiveNow),
        rail("latest-shows", HomeRailType.LatestInLibrary, "shows"),
        rail("latest-movies", HomeRailType.LatestInLibrary, "movies"),
        rail("collections", HomeRailType.Collections),
    )

    private val full = HomeData(
        continueWatching = listOf(movie("a")),
        trending         = listOf(movie("b")),
        liveNow          = listOf(Content.LiveChannel(id = "c", title = "C")),
        collections      = listOf(Content.Collection(id = "s", title = "Saga")),
        latestByRailId   = mapOf("latest-shows" to listOf(movie("d")), "latest-movies" to listOf(movie("e"))),
        rails            = serverOrder,
    )

    @Test
    fun `default shows continue, movies, series and live in that order`() {
        val ids = homeRailsToShow(full, emptySet()).map { it.id }
        assertThat(ids).containsExactly("cw", "latest-movies", "latest-shows", "live").inOrder()
    }

    @Test
    fun `enabled optional rails go after live channels`() {
        val ids = homeRailsToShow(full, setOf(HomeRailType.Collections, HomeRailType.Trending)).map { it.id }
        assertThat(ids).containsExactly("cw", "latest-movies", "latest-shows", "live", "trending", "collections")
            .inOrder()
    }

    @Test
    fun `continue watching only shows when something is pending`() {
        val ids = homeRailsToShow(full.copy(continueWatching = emptyList()), emptySet()).map { it.id }
        assertThat(ids).containsExactly("latest-movies", "latest-shows", "live").inOrder()
    }
}
