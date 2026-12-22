package com.alex.hubplay.ui.home

import com.alex.hubplay.data.BecauseYouWatched
import com.alex.hubplay.data.CollectionDetail
import com.alex.hubplay.data.CollectionSummary
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.FakePeersApi
import com.alex.hubplay.data.HomeRailConfig
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.data.MeEvent
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.PersonDetail
import com.alex.hubplay.data.StudioDetail
import com.alex.hubplay.data.api.dto.PeerItemDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test

/**
 * Unit tests for [HomeViewModel]. Uses a [FakeHomeRepository] so we can
 * control what each fetch returns (or throws) without hitting the network.
 *
 * Dispatcher: [Dispatchers.Main] is swapped to an [UnconfinedTestDispatcher]
 * that **shares the scheduler** with [runTest]'s TestScope. This means
 * `advanceUntilIdle()` advances the same virtual clock that drives
 * `viewModelScope` — debounce, delay, and other time-based operators
 * work correctly without separate time sources fighting each other.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh populates ui with data from repository`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository(
            trending = listOf(movie("t1"), movie("t2")),
            continueWatching = listOf(movie("cw1")),
        ))
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.isLoading).isFalse()
        assertThat(ui.error).isNull()
        assertThat(ui.data.trending).hasSize(2)
        assertThat(ui.data.continueWatching).hasSize(1)
    }

    @Test
    fun `refresh shows error when all fetches fail`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository(throwOnAll = true))
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.isLoading).isFalse()
        assertThat(ui.error).isNotNull()
        assertThat(ui.error).contains("conexión")
    }

    @Test
    fun `an empty catalogue is not reported as a connection problem`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository())
        advanceUntilIdle()

        assertThat(vm.ui.value.error).contains("biblioteca")
    }

    @Test
    fun `a failed trailer lookup is tried again the next time`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repo = FakeHomeRepository(trending = listOf(movie("t1"), movie("t2")))
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.onCardFocused(movie("t1")) // la primera la traga la puerta del primer foco

        // "lost" no está en el fake: su ficha falla, como en un corte de red.
        for (id in listOf("lost", "t2", "lost")) {
            vm.onCardFocused(movie(id))
            advanceUntilIdle()
        }

        assertThat(repo.detailRequests.count { it == "lost" }).isEqualTo(2)
    }

    @Test
    fun `refresh shows partial data when some fetches fail`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository(
            trending = listOf(movie("t1")),
            throwOnContinueWatching = true,
        ))
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.isLoading).isFalse()
        assertThat(ui.error).isNull()
        assertThat(ui.data.trending).hasSize(1)
        assertThat(ui.data.continueWatching).isEmpty()
    }

    @Test
    fun `hero is first 5 trending items`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val trending = (1..8).map { movie("t$it") }
        val vm = viewModel(FakeHomeRepository(trending = trending))
        advanceUntilIdle()

        assertThat(vm.ui.value.data.hero).hasSize(5)
        assertThat(vm.ui.value.data.hero.map { it.id })
            .containsExactly("t1", "t2", "t3", "t4", "t5").inOrder()
    }

    @Test
    fun `focused card drives the hero`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository(trending = listOf(movie("t1"))))
        advanceUntilIdle()

        vm.onCardFocused(movie("t1"))
        advanceUntilIdle()

        assertThat(vm.focusedItemForUi.value?.id).isEqualTo("t1")
    }

    @Test
    fun `saveScrollSnapshot persists and exposes snapshot`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository())
        advanceUntilIdle()

        val focused = mapOf("rail-1" to "item-a", "rail-2" to "item-b")
        vm.saveScrollSnapshot(railIndex = 2, focusedItemIdByRail = focused)

        val snap = vm.scrollSnapshot.value
        assertThat(snap.railIndex).isEqualTo(2)
        assertThat(snap.focusedItemIdByRail).isEqualTo(focused)
    }

    @Test
    fun `progress event refreshes only the continue-watching rail`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val events = MutableSharedFlow<MeEvent>(extraBufferCapacity = 8)
        val repo = FakeHomeRepository(
            trending = listOf(movie("t1"), movie("t2")),
            continueWatching = listOf(movie("cw1")),
        )
        val vm = HomeViewModel(repo, events)
        advanceUntilIdle()
        assertThat(vm.ui.value.data.continueWatching).hasSize(1)
        val trendingBefore = vm.ui.value.data.trending

        // El servidor pasa a tener 2 items en Continuar viendo; un
        // ProgressUpdated debe refrescar SOLO ese rail tras el debounce,
        // dejando trending intacto (sin recargar el Home entero).
        repo.continueWatchingOverride = listOf(movie("cw1"), movie("cw2"))
        events.tryEmit(MeEvent.ProgressUpdated(itemId = "cw1", positionTicks = 1L, completed = false))
        advanceUntilIdle()

        assertThat(vm.ui.value.data.continueWatching).hasSize(2)
        assertThat(vm.ui.value.data.trending).isEqualTo(trendingBefore)
    }

    @Test
    fun `onTrailerTimeUpdate updates trailerCurrentTimeSec`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository())
        advanceUntilIdle()

        vm.onTrailerTimeUpdate(42)
        assertThat(vm.trailerCurrentTimeSec.value).isEqualTo(42L)
    }

    @Test
    fun `friends rails are appended after the server layout only when they have items`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val layout = listOf(HomeRailConfig("cw", HomeRailType.ContinueWatching, null, "Continuar viendo"))
        val peers = PeersRepository(
            FakePeersApi(
                recent = listOf(PeerItemDto(id = "m1", type = "movie", title = "Dune", peerId = "p1", peerName = "Pedro")),
            ),
        ) { "https://hub.example" }
        val vm = HomeViewModel(
            FakeHomeRepository(trending = listOf(movie("t1")), layout = layout),
            emptyFlow(),
            peers,
        )
        advanceUntilIdle()

        val data = vm.ui.value.data
        // "Seguir viendo de tus amigos" está vacío: no sale ese rail.
        assertThat(data.rails.map { it.type })
            .containsExactly(HomeRailType.ContinueWatching, HomeRailType.Trending, HomeRailType.SharedRecent).inOrder()
        assertThat(data.sharedRecent.single().peerName).isEqualTo("Pedro")
    }

    @Test
    fun `focusing a friend's item never asks our server for its detail`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repo = FakeHomeRepository(trending = listOf(movie("t1")))
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.onCardFocused(movie("t1")) // la primera la traga la puerta del primer foco

        vm.onCardFocused(Content.Shared(id = "m1", title = "Dune", peerId = "p1", peerName = "Pedro"))
        advanceUntilIdle()

        // `/items/{id}` de un item de un amigo daría 404 en nuestro servidor.
        assertThat(repo.detailRequests).doesNotContain("m1")
        assertThat(vm.trailerInfo.value).isNull()
    }

    @Test
    fun `home actions route channels, friends' items and our catalogue`() {
        val calls = mutableListOf<String>()
        val actions = HomeActions(
            onOpenItem      = { id, _ -> calls += "open:$id" },
            onPlayItem      = { id, pos -> calls += "play:$id@$pos" },
            onPlayChannel   = { id -> calls += "channel:$id" },
            onOpenShared    = { calls += "openShared:${it.peerId}/${it.id}" },
            onPlayShared    = { item, pos -> calls += "playShared:${item.peerId}/${item.id}@$pos" },
            onNavigateToTab = {},
        )
        val shared = Content.Shared(id = "m1", title = "Dune", resumePosSec = 90, peerId = "p1", peerName = "Pedro")

        actions.play(shared)
        actions.open(shared)
        actions.play(Content.LiveChannel(id = "c1", title = "La 1"))
        actions.open(Content.LiveChannel(id = "c1", title = "La 1"))
        actions.play(Content.Movie(id = "mv", title = "X", resumePosSec = 30))
        actions.open(Content.Movie(id = "mv", title = "X"))

        assertThat(calls).containsExactly(
            "playShared:p1/m1@90",
            "openShared:p1/m1",
            "channel:c1",
            "channel:c1",
            "play:mv@30",
            "open:mv",
        ).inOrder()
    }

    @Test
    fun `removing from continue watching is optimistic and reverts when the server fails`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repo = FakeHomeRepository(
            trending = listOf(movie("t1")),
            continueWatching = listOf(movie("cw1"), movie("cw2")),
        )
        val vm = viewModel(repo)
        advanceUntilIdle()

        vm.removeFromContinueWatching(movie("cw1"))
        advanceUntilIdle()
        assertThat(vm.ui.value.data.continueWatching.map { it.id }).containsExactly("cw2")
        assertThat(repo.removed).containsExactly("cw1")

        repo.failRemove = true
        vm.removeFromContinueWatching(movie("cw2"))
        advanceUntilIdle()
        assertThat(vm.ui.value.data.continueWatching.map { it.id }).containsExactly("cw2")
    }

    @Test
    fun `discovery rails follow the server layout in the web order and skip the empty ones`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val layout = listOf(HomeRailConfig("cw", HomeRailType.ContinueWatching, null, "Continuar viendo"))
        val vm = viewModel(
            FakeHomeRepository(trending = listOf(movie("t1")), layout = layout).apply {
                because     = BecauseYouWatched(seedTitle = "Dune", items = listOf(movie("b1"), movie("b2")))
                recommended = listOf(movie("r1"))
                collections = listOf(CollectionSummary("c1", "Saga Dune", 2, posterUrl = null, backdropUrl = null))
            },
        )
        advanceUntilIdle()

        val data = vm.ui.value.data
        // Sin canales favoritos: ese rail no sale.
        assertThat(data.rails.map { it.type }).containsExactly(
            HomeRailType.ContinueWatching,
            HomeRailType.Trending,
            HomeRailType.BecauseYouWatched,
            HomeRailType.Recommended,
            HomeRailType.Collections,
        ).inOrder()
        assertThat(data.rails[2].title).isEqualTo("Porque viste Dune")
        assertThat(data.becauseYouWatched.map { it.id }).containsExactly("b1", "b2").inOrder()
        assertThat(data.collections.single().kind).isEqualTo(MediaKind.Collection)
    }

    @Test
    fun `a failing discovery rail does not take the rest of home down`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(
            FakeHomeRepository(trending = listOf(movie("t1"))).apply {
                favorites      = listOf(Content.LiveChannel(id = "ch1", title = "La 1"))
                throwOnBecause = true
            },
        )
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.error).isNull()
        assertThat(ui.data.trending).hasSize(1)
        assertThat(ui.data.rails.map { it.type }).containsExactly(HomeRailType.Trending, HomeRailType.FavoriteChannels)
    }

    // ─── Helpers ────────────────────────────────────────────────────────

    private fun viewModel(repo: HomeRepository) =
        HomeViewModel(repo, emptyFlow<MeEvent>())

    private fun movie(id: String): Content.Movie =
        Content.Movie(id = id, title = "Title $id")

    private class FakeHomeRepository(
        private val trending: List<Content> = emptyList(),
        private val continueWatching: List<Content.Resumable> = emptyList(),
        private val nextUp: List<Content.Episode> = emptyList(),
        private val liveNow: List<Content.LiveChannel> = emptyList(),
        private val layout: List<HomeRailConfig> = emptyList(),
        private val libraries: Map<String, String> = emptyMap(),
        private val throwOnAll: Boolean = false,
        private val throwOnContinueWatching: Boolean = false,
    ) : HomeRepository {

        // Rails de descubrimiento: propiedades y no parámetros, para no
        // estirar más el constructor (ya está en el baseline de detekt).
        var because: BecauseYouWatched? = null
        var recommended: List<Content> = emptyList()
        var collections: List<CollectionSummary> = emptyList()
        var favorites: List<Content.LiveChannel> = emptyList()
        var throwOnBecause = false

        /** Permite cambiar el rail de Continuar viendo tras construir el
         *  fake, para verificar el refresco selectivo por SSE. */
        var continueWatchingOverride: List<Content.Resumable>? = null

        override suspend fun fetchTrending(limit: Int): List<Content> {
            if (throwOnAll) throw RuntimeException("network")
            return trending
        }
        override suspend fun fetchRecommended(limit: Int): List<Content> {
            if (throwOnAll) throw RuntimeException("network")
            return recommended
        }
        override suspend fun fetchBecauseYouWatched(limit: Int): BecauseYouWatched? {
            if (throwOnAll || throwOnBecause) throw RuntimeException("network")
            return because
        }
        override suspend fun fetchFavoriteChannels(): List<Content.LiveChannel> {
            if (throwOnAll) throw RuntimeException("network")
            return favorites
        }
        override suspend fun fetchContinueWatching(): List<Content.Resumable> {
            if (throwOnAll || throwOnContinueWatching) throw RuntimeException("network")
            return continueWatchingOverride ?: continueWatching
        }
        override suspend fun fetchNextUp(): List<Content.Episode> {
            if (throwOnAll) throw RuntimeException("network")
            return nextUp
        }
        override suspend fun fetchLiveNow(limit: Int): List<Content.LiveChannel> {
            if (throwOnAll) throw RuntimeException("network")
            return liveNow
        }
        override suspend fun fetchHomeLayout(): List<HomeRailConfig> {
            if (throwOnAll) throw RuntimeException("network")
            return layout
        }
        override suspend fun fetchLibraries(): Map<String, String> {
            if (throwOnAll) throw RuntimeException("network")
            return libraries
        }
        override suspend fun fetchLatest(libraryId: String?, type: String?, limit: Int): List<Content> {
            if (throwOnAll) throw RuntimeException("network")
            return emptyList()
        }

        /** Ids pedidos a `/items/{id}` (lo usa la búsqueda de tráiler). */
        val detailRequests = mutableListOf<String>()

        val removed = mutableListOf<String>()
        var failRemove = false

        override suspend fun removeFromContinueWatching(itemId: String) {
            if (failRemove) throw RuntimeException("network")
            removed += itemId
        }

        override suspend fun fetchItemDetail(itemId: String): Content {
            detailRequests += itemId
            if (throwOnAll) throw RuntimeException("network")
            return trending.firstOrNull { it.id == itemId }
                ?: throw RuntimeException("not found")
        }
        override suspend fun fetchChildren(parentId: String) = emptyList<Content>()
        override suspend fun fetchCatalogue(type: String, limit: Int, offset: Int, sortBy: String, sortOrder: String) = emptyList<Content>()
        override suspend fun fetchCollections() = collections
        override suspend fun fetchCollectionDetail(id: String): CollectionDetail = throw RuntimeException("unused")
        override suspend fun toggleItemFavorite(itemId: String) = false
        override suspend fun setItemWatched(itemId: String, watched: Boolean) {}
        override suspend fun fetchCanEditMetadata(): Boolean = false
        override suspend fun refreshItemMetadata(itemId: String) {}
        override suspend fun fetchIdentifyCandidates(itemId: String, query: String?, year: Int?) =
            emptyList<IdentifyCandidate>()
        override suspend fun identifyItem(itemId: String, externalId: String) {}
        override suspend fun fetchPerson(personId: String): PersonDetail = throw RuntimeException("unused")
        override suspend fun fetchStudio(slug: String): StudioDetail = throw RuntimeException("unused")
        override suspend fun fetchRecommendations(itemId: String) = emptyList<Content>()
        override suspend fun searchItems(query: String, limit: Int, offset: Int) = emptyList<Content>()
    }
}
