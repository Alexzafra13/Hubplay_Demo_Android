package com.alex.hubplay.ui.series

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.unused
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test

/** Qué temporada se abre, qué pone Reproducir y qué pasa cuando algo no carga. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesViewModelTest {

    private val repo = FakeSeries()

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a new series opens and starts on season one, not on the specials`() = runTest {
        val data = open().ui.value.data

        assertThat(data?.selectedSeasonId).isEqualTo("season1")
        assertThat(data?.resume?.episodeId).isEqualTo("s1e1")
        // El selector dice cuántos episodios tiene cada una.
        assertThat(data?.episodesBySeasonId?.mapValues { it.value.size })
            .containsExactly("season0", 1, "season1", 2, "season2", 2)
    }

    @Test
    fun `it opens on the season being watched`() = runTest {
        repo.watching = listOf(episode(2, 1, resumeSec = 300))

        val data = open().ui.value.data

        assertThat(data?.selectedSeasonId).isEqualTo("season2")
        assertThat(data?.resume?.mode).isEqualTo(SeriesResumeMode.RESUME)
        assertThat(data?.resume?.resumeSec).isEqualTo(300)
    }

    @Test
    fun `coming back from the player updates what to resume`() = runTest {
        val vm = open()
        repo.watching = listOf(episode(1, 2, resumeSec = 60))

        vm.refresh()
        advanceUntilIdle()

        assertThat(vm.ui.value.data?.resume?.episodeId).isEqualTo("s1e2")
    }

    @Test
    fun `a failed refresh keeps what was on screen`() = runTest {
        val vm = open()
        repo.failing = setOf("series")

        vm.refresh()
        advanceUntilIdle()

        assertThat(vm.ui.value.error).isNull()
        assertThat(vm.ui.value.data?.series?.id).isEqualTo("series")
    }

    @Test
    fun `a series that cannot be loaded says so`() = runTest {
        repo.failing = setOf("series")

        val ui = open().ui.value

        assertThat(ui.error).isNotNull()
        assertThat(ui.isLoading).isFalse()
    }

    @Test
    fun `a season that cannot be loaded ends up empty instead of loading forever`() = runTest {
        repo.failing = setOf("season2")
        val vm = open()
        assertThat(vm.ui.value.data?.episodesBySeasonId).doesNotContainKey("season2")

        vm.selectSeason("season2")
        advanceUntilIdle()

        assertThat(vm.ui.value.data?.episodesBySeasonId?.get("season2")).isEmpty()
    }

    private fun TestScope.open(): SeriesViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return SeriesViewModel(repo, "series").also { advanceUntilIdle() }
    }

    private fun episode(season: Int, number: Int, resumeSec: Long = 0) = Content.Episode(
        id = "s${season}e$number", title = "Episodio $number", seriesId = "series",
        seasonNumber = season, episodeNumber = number, resumePosSec = resumeSec,
    )

    private inner class FakeSeries : HomeRepository by unused() {
        var watching: List<Content.Resumable> = emptyList()

        /** Ids que fallan (la serie o una temporada). */
        var failing: Set<String> = emptySet()

        override suspend fun fetchItemDetail(itemId: String): Content {
            check(itemId !in failing) { "boom" }
            return Content.Series(id = itemId, title = "Marea")
        }

        override suspend fun fetchChildren(parentId: String): List<Content> = when (parentId) {
            in failing -> error("boom")
            "series"   -> (2 downTo 0).map { Content.Season(id = "season$it", title = "Temporada $it", seasonNumber = it) }
            "season0"  -> listOf(episode(0, 1))
            else       -> parentId.removePrefix("season").toInt().let { listOf(episode(it, 2), episode(it, 1)) }
        }

        override suspend fun fetchContinueWatching() = watching
        override suspend fun fetchNextUp() = emptyList<Content.Episode>()
        override suspend fun fetchRecommendations(itemId: String) = emptyList<Content>()
        override suspend fun fetchCanEditMetadata() = false
        override val artwork = null
        override val trash = null
    }
}
