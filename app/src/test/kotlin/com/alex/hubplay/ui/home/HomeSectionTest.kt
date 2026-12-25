package com.alex.hubplay.ui.home

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.ContinueSources
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeOnline
import com.alex.hubplay.data.HomeRow
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.OnlineList
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Qué filas pinta Inicio con lo que ha llegado. */
class HomeSectionTest {

    private val movie = Content.Movie(id = "m1", title = "Dune")

    private fun tmdb(id: String, platform: String? = null) =
        OnlineList("tmdb", "TMDb", "movie", id, "Popular $id", paged = true, defaultHidden = false, platform = platform)

    private val netflix = tmdb("provider:8", "Netflix")
    private val prime = tmdb("provider:119", "Prime Video")

    private fun data(vararg ids: String, online: HomeOnline = HomeOnline()) =
        HomeData(rows = ids.map { HomeRow(it) }, online = online)

    @Test
    fun `rows follow the chosen order and the empty ones are not painted`() {
        val sections = homeSections(
            data(HomeRowId.RECENT, HomeRowId.LIVE, HomeRowId.CONTINUE)
                .copy(recent = listOf(movie), continueSources = ContinueSources(local = listOf(movie))),
        )

        assertThat(sections.map { it.id }).containsExactly(HomeRowId.RECENT, HomeRowId.CONTINUE).inOrder()
        assertThat(sections.map { it.isLandscape }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `platforms show the chosen one, or the first if it is gone`() {
        val online = HomeOnline(lists = listOf(netflix, prime), titles = mapOf(prime.key to listOf(movie)))

        val chosen = homeSections(data(HomeRowId.PLATFORMS, online = online.copy(platform = prime.id))).single()
        assertThat(chosen.list).isEqualTo(prime)
        assertThat(chosen.items).containsExactly(movie)
        assertThat(chosen.choices).containsExactly(netflix, prime).inOrder()
        assertThat(chosen.isLoading).isFalse()

        val gone = homeSections(data(HomeRowId.PLATFORMS, online = online.copy(platform = "provider:0"))).single()
        assertThat(gone.list).isEqualTo(netflix)
        assertThat(gone.isLoading).isTrue()
    }

    @Test
    fun `an empty list keeps its row only when there is another to choose`() {
        val upcoming = tmdb("upcoming")
        val trending = tmdb("trending")
        val empty = mapOf(upcoming.key to emptyList<Content>(), trending.key to emptyList())
        val lists = listOf(tmdb("now_playing"), upcoming, trending)
        val online = HomeOnline(lists, titles = empty, cinema = "upcoming")

        assertThat(homeSections(data(HomeRowId.TRENDING, HomeRowId.CINEMA, online = online)).map { it.id })
            .containsExactly(HomeRowId.CINEMA)
    }

    @Test
    fun `without tmdb trending falls back to the first row of an add-on`() {
        val sections = homeSections(
            data(HomeRowId.TRENDING, HomeRowId.CINEMA, HomeRowId.PLATFORMS, online = HomeOnline(emptyList(), listOf(movie))),
        )

        assertThat(sections.single().id).isEqualTo(HomeRowId.TRENDING)
        assertThat(sections.single().items).containsExactly(movie)
    }
}
