package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomePlanTest {

    private fun rail(id: String, type: HomeRailType, library: String? = null) =
        HomeRailConfig(id = id, type = type, libraryId = library, title = id)

    private val layout = listOf(
        rail("trending", HomeRailType.Trending),
        rail("live", HomeRailType.LiveNow),
        rail("latest-shows", HomeRailType.LatestInLibrary, "s"),
        rail("latest-movies", HomeRailType.LatestInLibrary, "m"),
        rail("cw", HomeRailType.ContinueWatching),
        rail("cw", HomeRailType.ContinueWatching),
    )
    private val libraries = mapOf("s" to "shows", "m" to "movies")

    @Test
    fun `continue, movies, series and live go in that order whatever the server says`() {
        val ids = planHome(layout, libraries, emptySet()).map { it.id }
        assertThat(ids.take(4)).containsExactly("cw", "latest-movies", "latest-shows", "live").inOrder()
    }

    @Test
    fun `optional rails only when enabled, after live and before friends`() {
        val optional = setOf(HomeRailType.Collections, HomeRailType.Trending)
        assertThat(planHome(layout, libraries, emptySet()).map { it.type }).doesNotContain(HomeRailType.Trending)
        assertThat(planHome(layout, libraries, optional).map { it.type }.drop(4)).containsExactly(
            HomeRailType.Trending, HomeRailType.Collections, HomeRailType.SharedContinue, HomeRailType.SharedRecent,
        ).inOrder()
    }

    @Test
    fun `planning again over the rails on screen gives the same plan`() {
        val plan = planHome(layout, libraries, setOf(HomeRailType.NextUp))
        assertThat(planHome(plan, emptyMap(), setOf(HomeRailType.NextUp))).isEqualTo(plan)
    }
}
