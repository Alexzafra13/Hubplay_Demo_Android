package com.alex.hubplay.ui.home

import com.alex.hubplay.data.CollectionDetail
import com.alex.hubplay.data.CollectionSummary
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.FakePeersApi
import com.alex.hubplay.data.FakePreferences
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.HomeRow
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.data.MeEvent
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.PersonDetail
import com.alex.hubplay.data.StudioDetail
import com.alex.hubplay.data.api.dto.OnlineHomeDto
import com.alex.hubplay.data.api.dto.OnlineListDto
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import com.alex.hubplay.data.api.dto.PeerItemDto
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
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
        assertThat(ui.data.recommended).hasSize(2)
        assertThat(ui.data.continueSources.all).hasSize(1)
    }

    @Test
    fun `refresh shows error when all fetches fail`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val prefs = FakePreferences().apply { fails = true }
        val vm = viewModel(FakeHomeRepository(throwOnAll = true), prefs)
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
        assertThat(ui.data.recommended).hasSize(1)
        assertThat(ui.data.continueSources.all).isEmpty()
    }

    @Test
    fun `the hero is what the server picks`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository().apply { hero = listOf(movie("h1"), movie("h2")) })
        advanceUntilIdle()

        assertThat(vm.ui.value.data.hero.map { it.id }).containsExactly("h1", "h2").inOrder()
    }

    @Test
    fun `without recommendations that row shows what is popular here`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repo = FakeHomeRepository(trending = listOf(movie("t1")))
        val cold = viewModel(repo)
        advanceUntilIdle()
        assertThat(cold.ui.value.sections.single().popularInstead).isTrue()

        repo.recommended = listOf(movie("r1"))
        cold.refresh()
        advanceUntilIdle()
        assertThat(cold.ui.value.sections.single().items.map { it.id }).containsExactly("r1")
        assertThat(cold.ui.value.sections.single().popularInstead).isFalse()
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
        vm.saveScrollSnapshot(railId = "rail-2", focusedItemIdByRail = focused)

        val snap = vm.scrollSnapshot.value
        assertThat(snap.railId).isEqualTo("rail-2")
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
        val vm = HomeViewModel(HomeFeed(repo, FakePreferences().repository), events)
        advanceUntilIdle()
        assertThat(vm.ui.value.data.continueSources.all).hasSize(1)
        val recommendedBefore = vm.ui.value.data.recommended

        // El servidor pasa a tener 2 items en Seguir viendo; un
        // ProgressUpdated debe refrescar SOLO ese rail tras el debounce,
        // dejando lo demás intacto (sin recargar el Home entero).
        repo.continueWatchingOverride = listOf(movie("cw1"), movie("cw2"))
        events.tryEmit(MeEvent.ProgressUpdated(itemId = "cw1", positionTicks = 1L, completed = false))
        advanceUntilIdle()

        assertThat(vm.ui.value.data.continueSources.all).hasSize(2)
        assertThat(vm.ui.value.data.recommended).isEqualTo(recommendedBefore)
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
    fun `only the visible rows are asked for`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val peers = PeersRepository(
            FakePeersApi(
                recent = listOf(PeerItemDto(id = "m1", type = "movie", title = "Dune", peerId = "p1", peerName = "Pedro")),
            ),
        ) { "https://hub.example" }
        val feed = HomeFeed(
            catalog = FakeHomeRepository(trending = listOf(movie("t1")), continueWatching = listOf(movie("cw1"))),
            prefs   = FakePreferences.only(HomeRowId.FRIENDS).repository,
            peers   = peers,
        )
        val vm = HomeViewModel(feed, emptyFlow())
        advanceUntilIdle()

        val ui = vm.ui.value
        assertThat(ui.sections.single().items.map { it.title }).containsExactly("Dune")
        assertThat(ui.data.recommended).isEmpty()
        assertThat(ui.data.continueSources.all).isEmpty()
    }

    @Test
    fun `everything off is not an error`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = viewModel(FakeHomeRepository(trending = listOf(movie("t1"))), FakePreferences.only())
        advanceUntilIdle()

        assertThat(vm.ui.value.error).isNull()
        assertThat(vm.ui.value.isLoading).isFalse()
        assertThat(vm.ui.value.sections).isEmpty()
    }

    @Test
    fun `saving other rows in settings reloads home with them`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val prefs = FakePreferences()
        val repo = FakeHomeRepository(trending = listOf(movie("t1")), continueWatching = listOf(movie("cw1")))
        val vm = viewModel(repo, prefs)
        advanceUntilIdle()
        assertThat(vm.ui.value.sections.map { it.id }).containsExactly(HomeRowId.CONTINUE, HomeRowId.RECOMMENDED).inOrder()

        prefs.repository.save(HomeRowId.ALL.map { HomeRow(it, visible = it == HomeRowId.RECOMMENDED) })
        advanceUntilIdle()

        assertThat(vm.ui.value.sections.map { it.id }).containsExactly(HomeRowId.RECOMMENDED)
    }

    @Test
    fun `choosing another platform loads its list and is remembered`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val prefs = FakePreferences.only(HomeRowId.PLATFORMS)
        val vm = HomeViewModel(HomeFeed(FakeHomeRepository(), prefs.repository, online = online()), emptyFlow())
        advanceUntilIdle()

        val first = vm.ui.value.sections.single()
        assertThat(first.list?.platform).isEqualTo("Netflix")
        // El que ya tienes es el tuyo; el otro se abre en la ficha online.
        assertThat(first.items.map { it::class }).containsExactly(Content.Movie::class, Content.Online::class).inOrder()
        assertThat(first.items.first().id).isEqualTo("item-9")

        vm.chooseList(HomeRowId.PLATFORMS, first.choices[1])
        advanceUntilIdle()

        assertThat(vm.ui.value.sections.single().items.map { it.title }).containsExactly("Los anillos")
        assertThat(prefs.stored["home.platform"]).isEqualTo("\"provider:119\"")
    }

    @Test
    fun `an online title halfway is in continue watching and can be removed`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val prefs = FakePreferences.only(HomeRowId.CONTINUE)
        val repo = FakeHomeRepository(continueWatching = listOf(movie("cw1")))
        val api = onlineApi()
        val vm = HomeViewModel(HomeFeed(repo, prefs.repository, online = online(api)), emptyFlow())
        advanceUntilIdle()

        val items = vm.ui.value.sections.single().items
        assertThat(items.map { it.title }).containsExactly("Oscuro", "Title cw1").inOrder()

        vm.removeFromContinueWatching(items.first())
        advanceUntilIdle()

        assertThat(vm.ui.value.sections.single().items.map { it.id }).containsExactly("cw1")
        assertThat(repo.removed).isEmpty()
        assertThat(api.deleted).containsExactly("series/tt2")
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
    fun `home actions route channels, friends' items, online titles and our catalogue`() {
        val calls = mutableListOf<String>()
        val actions = HomeActions(
            onOpenItem      = { id, _ -> calls += "open:$id" },
            onPlayItem      = { id, pos -> calls += "play:$id@$pos" },
            onPlayChannel   = { id -> calls += "channel:$id" },
            shared          = HomeActions.SharedActions(
                onOpen = { calls += "openShared:${it.peerId}/${it.id}" },
                onPlay = { item, pos -> calls += "playShared:${item.peerId}/${item.id}@$pos" },
            ),
            online          = HomeActions.OnlineActions(
                onOpen     = { type, id -> calls += "openOnline:$type/$id" },
                onResume   = {},
                onOpenList = {},
            ),
            onNavigateToTab = {},
        )
        val shared = Content.Shared(id = "m1", title = "Dune", resumePosSec = 90, peerId = "p1", peerName = "Pedro")

        actions.play(shared)
        actions.open(shared)
        actions.play(Content.LiveChannel(id = "c1", title = "La 1"))
        actions.open(Content.LiveChannel(id = "c1", title = "La 1"))
        actions.play(Content.Movie(id = "mv", title = "X", resumePosSec = 30))
        actions.open(Content.Movie(id = "mv", title = "X"))
        actions.play(Content.Online(id = "movie:tt1", title = "Y", onlineType = "movie", onlineId = "tt1"))

        assertThat(calls).containsExactly(
            "playShared:p1/m1@90",
            "openShared:p1/m1",
            "channel:c1",
            "channel:c1",
            "play:mv@30",
            "open:mv",
            "openOnline:movie/tt1", // sin nada a medias no hay qué reanudar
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
        assertThat(vm.ui.value.data.continueSources.all.map { it.id }).containsExactly("cw2")
        assertThat(repo.removed).containsExactly("cw1")

        repo.failRemove = true
        vm.removeFromContinueWatching(movie("cw2"))
        advanceUntilIdle()
        assertThat(vm.ui.value.data.continueSources.all.map { it.id }).containsExactly("cw2")
    }

    // ─── Helpers ────────────────────────────────────────────────────────

    private fun viewModel(repo: HomeRepository, prefs: FakePreferences = FakePreferences()) =
        HomeViewModel(HomeFeed(repo, prefs.repository), emptyFlow<MeEvent>())

    /** Dos plataformas y un episodio online a medias. */
    private fun onlineApi(): FakeOnlineApi {
        fun platform(id: String, name: String) =
            OnlineListDto(addon = "tmdb", type = "all", id = id, name = "Popular en $name", platform = name, paged = true)
        return FakeOnlineApi(
            home = OnlineHomeDto(lists = listOf(platform("provider:8", "Netflix"), platform("provider:119", "Prime Video"))),
            lists = mapOf(
                "provider:8" to listOf(
                    OnlineTitleDto(id = "tt1", type = "movie", title = "Matrix", source = "local", localId = "item-9"),
                    OnlineTitleDto(id = "tt2", type = "series", title = "Oscuro", source = "online"),
                ),
                "provider:119" to listOf(OnlineTitleDto(id = "tt3", type = "series", title = "Los anillos")),
            ),
            continueWatching = listOf(
                OnlineProgressDto(type = "series", titleId = "tt2", title = "Oscuro", updatedAt = "2026-12-24T10:00:00Z"),
            ),
        )
    }

    private fun online(api: FakeOnlineApi = onlineApi()) =
        OnlineRepository(api, api, Moshi.Builder().build(), { "https://hub.example" }, { "es" })

    private fun movie(id: String): Content.Movie =
        Content.Movie(id = id, title = "Title $id")

    private class FakeHomeRepository(
        private val trending: List<Content> = emptyList(),
        private val continueWatching: List<Content.Resumable> = emptyList(),
        private val nextUp: List<Content.Episode> = emptyList(),
        private val liveNow: List<Content.LiveChannel> = emptyList(),
        private val throwOnAll: Boolean = false,
        private val throwOnContinueWatching: Boolean = false,
    ) : HomeRepository {

        var hero: List<Content> = emptyList()
        var recommended: List<Content> = emptyList()

        /** Permite cambiar el rail de Seguir viendo tras construir el
         *  fake, para verificar el refresco selectivo por SSE. */
        var continueWatchingOverride: List<Content.Resumable>? = null

        override suspend fun fetchHero(): List<Content> = hero
        override suspend fun fetchTrending(limit: Int): List<Content> {
            if (throwOnAll) throw RuntimeException("network")
            return trending
        }
        override suspend fun fetchRecommended(limit: Int): List<Content> {
            if (throwOnAll) throw RuntimeException("network")
            return recommended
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
        override suspend fun fetchCollections() = emptyList<CollectionSummary>()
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
