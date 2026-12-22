package com.alex.hubplay.ui.search

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.unused
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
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

/** Paginar una búsqueda mientras el usuario sigue escribiendo. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val repo = FakeSearch()

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a page that arrives after changing the search is dropped`() = runTest {
        val vm = open()
        search(vm, "mar")
        repo.nextPage = CompletableDeferred()
        vm.loadMore()

        search(vm, "sol")
        repo.nextPage.complete(movies("mar", 60..70))
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.results.map { it.id }.filterNot { it.startsWith("sol") }).isEmpty()
        assertThat(ui.isLoadingMore).isFalse()
        assertThat(ui.canLoadMore).isTrue()
    }

    @Test
    fun `a page that arrives after clearing the search is dropped`() = runTest {
        val vm = open()
        search(vm, "mar")
        repo.nextPage = CompletableDeferred()
        vm.loadMore()

        vm.clear()
        repo.nextPage.complete(movies("mar", 60..70))
        advanceUntilIdle()

        assertThat(vm.ui.value).isEqualTo(SearchUiState())
    }

    @Test
    fun `a title repeated between pages shows once`() = runTest {
        val vm = open()
        search(vm, "mar")
        repo.nextPage = CompletableDeferred(movies("mar", 59..61))

        vm.loadMore()
        advanceUntilIdle()

        val ids = vm.ui.value.results.map { it.id }
        assertThat(ids).containsNoDuplicates()
        assertThat(ids).hasSize(62)
    }

    private fun TestScope.open(): SearchViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return SearchViewModel(repo)
    }

    private fun TestScope.search(vm: SearchViewModel, text: String) {
        vm.onQueryChange(text)
        advanceUntilIdle()
    }

    private class FakeSearch : HomeRepository by unused() {
        var nextPage = CompletableDeferred<List<Content>>(emptyList())

        override suspend fun searchItems(query: String, limit: Int, offset: Int): List<Content> =
            if (offset == 0) movies(query, 0 until limit) else nextPage.await()
    }

    private companion object {
        fun movies(query: String, numbers: IntRange): List<Content> =
            numbers.map { Content.Movie(id = "$query$it", title = "$query $it") }
    }
}
