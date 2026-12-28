package com.alex.hubplay.ui.search

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.OnlineTitle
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
import java.io.IOException

/** Buscar en varios sitios a la vez, cada uno a su ritmo. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `an answer to an older search is dropped`() = runTest {
        val slow = CompletableDeferred<List<Content>>()
        val vm = open(SearchSources(library = { if (it == "mar") slow.await() else listOf(movie("sol")) }))
        search(vm, "mar")
        search(vm, "sol")

        slow.complete(listOf(movie("mar")))
        advanceUntilIdle()

        assertThat(titles(vm)).containsExactly("sol")
        assertThat(vm.ui.value.isSearching).isFalse()
    }

    @Test
    fun `the library shows without waiting for online`() = runTest {
        val never = CompletableDeferred<List<OnlineTitle>>()
        val vm = open(SearchSources(library = { listOf(movie("mar")) }, online = { never.await() }))

        search(vm, "mar")

        assertThat(titles(vm)).containsExactly("mar")
        assertThat(vm.ui.value.isSearching).isTrue()
    }

    @Test
    fun `an online title already in the library shows once`() = runTest {
        val online = listOf(title("tt1", "Mar", localId = "mar"), title("tt2", "Marea"))
        val vm = open(SearchSources(library = { listOf(movie("mar")) }, online = { online }))

        search(vm, "mar")

        val hits = vm.ui.value.found.orEmpty().single().hits
        assertThat(hits.map { it.origin }).containsExactly(SearchOrigin.Library, SearchOrigin.Online).inOrder()
    }

    @Test
    fun `one place failing does not hide the others`() = runTest {
        val vm = open(SearchSources(library = { throw IOException() }, online = { listOf(title("tt2", "Marea")) }))

        search(vm, "mar")

        assertThat(titles(vm)).containsExactly("Marea")
        assertThat(vm.ui.value.failed).isFalse()
    }

    @Test
    fun `nothing found and something down is a failure`() = runTest {
        val vm = open(SearchSources(online = { throw IOException() }))

        search(vm, "mar")

        assertThat(vm.ui.value.failed).isTrue()
    }

    @Test
    fun `clearing the text goes back to the start`() = runTest {
        val vm = open(SearchSources(library = { listOf(movie("mar")) }))
        search(vm, "mar")

        vm.onQueryChange("")
        advanceUntilIdle()

        assertThat(vm.ui.value).isEqualTo(SearchUiState())
    }

    @Test
    fun `channels match without accents and the closest group goes first`() {
        val found = ChannelIndex(listOf(channel("Cine Telefé"), channel("Telefé"), channel("La 1"))).find("telefe")
        assertThat(found.map { it.title }).containsExactly("Telefé", "Cine Telefé").inOrder()

        val sections = Found("telefe", library = listOf(movie("Mi telefe")), channels = found).sections()
        assertThat(sections.map { it.group }).containsExactly(SearchGroup.Channels, SearchGroup.Movies).inOrder()
    }

    private fun TestScope.open(sources: SearchSources): SearchViewModel {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        return SearchViewModel(sources, dispatcher)
    }

    private fun TestScope.search(vm: SearchViewModel, text: String) {
        vm.onQueryChange(text)
        advanceUntilIdle()
    }

    private fun titles(vm: SearchViewModel) = vm.ui.value.found.orEmpty().flatMap { it.hits }.map { it.content.title }

    private fun movie(id: String) = Content.Movie(id = id, title = id)

    private fun title(id: String, name: String, localId: String? = null) =
        OnlineTitle(id = id, type = "movie", title = name, localId = localId)

    private fun channel(name: String) = LiveChannel(
        id = name, name = name, number = 1, groupName = "", category = "", logoUrl = null, logoInitials = null,
        logoBg = null, logoFg = null, libraryId = "l", isActive = true, healthStatus = "ok",
    )
}
