package com.alex.hubplay.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.BecauseYouWatched
import com.alex.hubplay.data.CollectionSummary
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeRailConfig
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.MeEvent
import com.alex.hubplay.data.MeEventsStream
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.RAIL_LIMIT
import com.alex.hubplay.data.homeRailTitle
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

@OptIn(FlowPreview::class)
class HomeViewModel(
    private val repository:  HomeRepository,
    private val eventsFlow:  Flow<MeEvent>,
    /** Federación; null en tests y capturas (sin rails de amigos). */
    private val peers:       PeersRepository? = null,
    /** Rails opcionales que el perfil activó en Ajustes → Inicio. */
    optionalRailsFlow:       Flow<Set<HomeRailType>> = flowOf(emptySet()),
) : ViewModel() {

    /** Rails opcionales activados (ver `OPTIONAL_HOME_RAILS`); Inicio filtra con esto. */
    val optionalRails: StateFlow<Set<HomeRailType>> =
        optionalRailsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _ui = MutableStateFlow(HomeUiState(isLoading = true))
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    // DOS flows desde el mismo focusBus, con debounces distintos:
    //  - focusedItemForUi (150ms): drive heroItem + backdrop. Snappy.
    //  - focusedItem (500ms): drive trailer fetch + activate. Evita spam
    //    de loads cuando el usuario hace D-pad rápido por las cards.
    // Esta separación es lo que da el "feel" de Netflix/Prime: la UI
    // (cover + sinopsis) cambia casi al instante, el trailer espera a
    // que el foco se estabilice.
    private val _focusedItemForUi = MutableStateFlow<Content?>(null)
    val focusedItemForUi: StateFlow<Content?> = _focusedItemForUi.asStateFlow()

    private val _focusedItem = MutableStateFlow<Content?>(null)

    /**
     * Trailer info for the currently focused item. Fetched lazily when
     * the focused item changes and cached by item id so repeated
     * focuses on the same card don't re-fetch.
     */
    private val _trailerInfo = MutableStateFlow<TrailerInfo?>(null)
    val trailerInfo: StateFlow<TrailerInfo?> = _trailerInfo.asStateFlow()

    /**
     * Hero carousel slide index — selects which trending item the hero
     * region renders when focus is NOT on a rail card. ←/→ on the hero
     * Play button shifts the index; an idle timer auto-rotates every
     * 8s when the hero loses focus (matches web client behaviour, see
     * web/src/components/home/HeroBanner.tsx).
     */
    private val _heroSlideIndex = MutableStateFlow(0)
    val heroSlideIndex: StateFlow<Int> = _heroSlideIndex.asStateFlow()

    /**
     * Shift the hero slide by `delta` (typically ±1). Clamps the index
     * to the current hero size; no-ops if the hero is empty.
     */
    fun shiftHeroSlide(delta: Int) {
        val size = _ui.value.data.hero.size
        if (size <= 0) return
        val current = _heroSlideIndex.value
        // Wrap-around so ← on slot 0 jumps to the last, → on the last
        // jumps back to 0. Mirrors web's dot navigation.
        val next = ((current + delta) % size + size) % size
        _heroSlideIndex.value = next
    }

    private val focusBus = MutableSharedFlow<Content?>(
        replay = 0, extraBufferCapacity = 16,
    )

    private val rebuildDebouncer = MutableSharedFlow<Unit>(
        replay = 0, extraBufferCapacity = 8,
    )

    // Two-collection cache. ConcurrentHashMap doesn't allow null values, so
    // we split "fetched and has a trailer" from "fetched and confirmed no
    // trailer" instead of using a nullable map. Without this, focusing a
    // live channel (or any item the server returns without trailer pair)
    // would crash with NPE inside ConcurrentHashMap.putVal.
    private val trailerCache       = java.util.concurrent.ConcurrentHashMap<String, TrailerInfo>()
    private val noTrailerItems     = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var refreshJob: Job? = null
    private var continueRefreshJob: Job? = null

    init {
        // Ajustes → Inicio guardó otro orden/visibilidad: se recarga entero.
        repository.layoutVersion
            .drop(1)
            .onEach { refresh() }
            .launchIn(viewModelScope)
        refresh()
        // Flow rápido para la UI: hero + backdrop deben sentirse instantáneos.
        focusBus
            .debounce(UI_FOCUS_DEBOUNCE_MS)
            .onEach { _focusedItemForUi.value = it }
            .launchIn(viewModelScope)

        // Flow lento para el trailer: evita reloads en navegación rápida.
        focusBus
            .debounce(FOCUS_DEBOUNCE_MS)
            .onEach { _focusedItem.value = it }
            .launchIn(viewModelScope)

        // `_focusedItem` ya viene estabilizado (debounce FOCUS_DEBOUNCE_MS
        // sobre `focusBus`), así que disparamos el fetch en cuanto cambia el
        // id. Un segundo debounce aquí solo sumaba ~600ms de latencia sin
        // ahorrar llamadas — `focusBus` ya está quieto cuando esto emite, y
        // la caché por id evita refetches sobre la misma card.
        _focusedItem
            .distinctUntilChangedBy { it?.id }
            .onEach { item -> fetchTrailerInfo(item) }
            .launchIn(viewModelScope)

        eventsFlow
            .onEach { event ->
                when (event) {
                    is MeEvent.ProgressUpdated, is MeEvent.PlayedToggled -> rebuildDebouncer.tryEmit(Unit)
                    is MeEvent.FavoriteToggled                            -> Unit
                    MeEvent.ChannelOrderUpdated                           -> Unit
                }
            }
            .launchIn(viewModelScope)
        // ProgressUpdated / PlayedToggled solo afectan a "Continuar viendo"
        // y "A continuación" — refrescamos ESOS dos rails en vez de recargar
        // layout + libraries + los 6-8 endpoints enteros. Si el Home está en
        // error (p.ej. arrancamos sin red), el evento SSE prueba que el
        // servidor ya responde, así que aprovechamos para un refresh completo
        // de recuperación.
        rebuildDebouncer
            .debounce(SSE_REFRESH_DEBOUNCE_MS)
            .onEach {
                if (_ui.value.error != null) refresh() else refreshContinueRails()
            }
            .launchIn(viewModelScope)
    }

    /**
     * Refresco selectivo disparado por SSE: solo re-fetcha "Continuar viendo"
     * + "A continuación" y los fusiona en el estado actual, dejando intactos
     * trending / latest / liveNow / layout. En fallo transitorio NO toca el
     * estado (no vacía los rails por un blip de red); el siguiente evento o
     * un refresh completo lo corrige.
     */
    private fun refreshContinueRails() {
        continueRefreshJob?.cancel()
        continueRefreshJob = viewModelScope.launch {
            runCatching {
                supervisorScope {
                    val cw     = async { repository.fetchContinueWatching() }
                    val nextUp = async { repository.fetchNextUp() }
                    cw.await() to nextUp.await()
                }
            }.onSuccess { (cw, nextUp) ->
                val current = _ui.value
                if (!current.isLoading && current.error == null) {
                    _ui.value = current.copy(
                        data = current.data.copy(
                            continueWatching = cw,
                            nextUp           = nextUp,
                        ),
                    )
                }
            }.onFailure { err ->
                Log.w("HomeViewModel", "continue rails refresh failed: ${err.message}")
            }
        }
    }

    private fun fetchTrailerInfo(item: Content?) {
        // Los items de un amigo no tienen ficha en nuestro servidor
        // (`/items/{id}` daría 404) ni tráiler que buscar.
        if (item == null || item is Content.Shared || item is Content.Collection) {
            _trailerInfo.value = null
            return
        }
        val cached = trailerCache[item.id]
        if (cached != null) {
            _trailerInfo.value = cached
            return
        }
        if (item.id in noTrailerItems) {
            _trailerInfo.value = null
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                // Only movies and series carry a trailer pair on the
                // /items/{id} response — episodes and live channels never
                // populate it. We pattern-match instead of using a nullable
                // common field so the type system reflects reality.
                val detail = repository.fetchItemDetail(item.id)
                val (key, site) = when (detail) {
                    is Content.Movie  -> detail.trailerKey to detail.trailerSite
                    is Content.Series -> detail.trailerKey to detail.trailerSite
                    else              -> null to null
                }
                if (key != null && site != null) {
                    TrailerInfo(itemId = item.id, key = key, site = site)
                } else null
            }
            val info = result.getOrNull()
            when {
                info != null     -> trailerCache[item.id] = info
                result.isSuccess -> noTrailerItems.add(item.id)
                // Un corte no dice que no tenga: se vuelve a pedir al enfocarla.
                else             -> Log.w("HomeViewModel", "trailer fetch failed for ${item.id}", result.exceptionOrNull())
            }
            if (_focusedItem.value?.id == item.id) {
                _trailerInfo.value = info
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _ui.value = _ui.value.copy(isLoading = true, error = null)
        refreshJob = viewModelScope.launch {
            var serverAnswers = true
            val data = supervisorScope {
                val layoutDef = async {
                    runCatching { repository.fetchHomeLayout() }
                        .getOrElse {
                            Log.w("HomeViewModel", "home layout fetch failed: ${it.message}")
                            serverAnswers = false
                            emptyList()
                        }
                }
                val librariesDef = async {
                    runCatching { repository.fetchLibraries() }
                        .getOrElse {
                            Log.w("HomeViewModel", "libraries fetch failed: ${it.message}")
                            emptyMap()
                        }
                }
                val cw          = async { safeFetch("continueWatching") { repository.fetchContinueWatching() } }
                val nextUp      = async { safeFetch("nextUp")           { repository.fetchNextUp() } }
                val trending    = async { safeFetch("trending")         { repository.fetchTrending() } }
                val recommended = async { safeFetch("recommended")      { repository.fetchRecommended(RAIL_LIMIT) } }
                val liveNow     = async { safeFetch("liveNow")          { repository.fetchLiveNow() } }
                // Latest "globally" for the hero — pulled without library
                // filter (server returns newest items across libraries) so
                // the first hero tier can show "Lo último añadido". The
                // per-library Latest rails below stay independent.
                val latestAll   = async {
                    safeFetch("latestAll") { repository.fetchLatest(limit = HERO_POOL_SIZE) }
                }
                val extras = async { fetchExtras() }

                val layout    = layoutDef.await()
                val libraries = librariesDef.await()

                val latestRailFetches = layout
                    .filter { it.type == HomeRailType.LatestInLibrary }
                    .map { config ->
                        async {
                            val type = libraries[config.libraryId]?.toLatestType()
                            val items = safeFetch("latest:${config.libraryId ?: "all"}") {
                                repository.fetchLatest(libraryId = config.libraryId, type = type)
                            }
                            config.id to items
                        }
                    }
                val latestByRailId = latestRailFetches.awaitAll().toMap()

                val trendingItems    = trending.await()
                val nextUpItems      = nextUp.await()
                val recommendedItems = recommended.await()
                val latestAllItems   = latestAll.await()
                val heroSlots        = buildHeroSlots(
                    latest      = latestAllItems,
                    trending    = trendingItems,
                    recommended = recommendedItems,
                )
                HomeData(
                    hero             = heroSlots,
                    continueWatching = cw.await(),
                    nextUp           = nextUpItems,
                    trending         = trendingItems,
                    liveNow          = liveNow.await(),
                    // A continuación y Tendencias son opcionales: van como
                    // rails de la app (si tienen algo) e Inicio decide si salen.
                    rails            = layout
                        .filter { it.type != HomeRailType.NextUp && it.type != HomeRailType.Trending }
                        .map { it.withLibraryKind(libraries) } + optionalServerRails(nextUpItems, trendingItems),
                    latestByRailId   = latestByRailId,
                ).withExtras(extras.await().copy(recommended = recommendedItems))
            }
            _ui.value = HomeUiState(
                isLoading = false,
                data      = data,
                error     = if (data.hasContent()) null else nothingToShow(serverAnswers),
            )
        }
    }

    private fun HomeData.hasContent(): Boolean = trending.isNotEmpty() || continueWatching.isNotEmpty()
        || nextUp.isNotEmpty() || liveNow.isNotEmpty()
        || latestByRailId.values.any { it.isNotEmpty() }
        || rails.any { it.type in CLIENT_RAILS }

    private fun nothingToShow(serverAnswers: Boolean): String = if (serverAnswers) {
        "Tu servidor aún no tiene nada que ver. Añade una biblioteca desde la web de HubPlay."
    } else {
        "No se pudo cargar el contenido. Comprueba tu conexión e inténtalo de nuevo."
    }

    /**
     * Lo que la app añade tras el layout del servidor, en paralelo:
     * "Porque viste X", colecciones, canales favoritos y los rails de
     * amigos. Cada uno es opcional: un fallo (o un servidor antiguo sin el
     * endpoint) solo deja ese rail vacío. Sin amigos emparejados el
     * servidor responde vacío al momento.
     */
    private suspend fun fetchExtras(): HomeExtras = supervisorScope {
        val because   = async { runCatching { repository.fetchBecauseYouWatched() }.getOrNull() }
        val sagas     = async { runCatching { repository.fetchCollections() }.getOrDefault(emptyList()) }
        val favorites = async { safeFetch("favoriteChannels") { repository.fetchFavoriteChannels() } }
        val sharedCw  = async { safeFetch("sharedContinue") { peers?.continueWatching().orEmpty() } }
        val recent    = async { safeFetch("sharedRecent") { peers?.recent().orEmpty() } }
        HomeExtras(
            because          = because.await(),
            collections      = sagas.await().map { it.toContent() },
            favoriteChannels = favorites.await(),
            sharedContinue   = sharedCw.await(),
            sharedRecent     = recent.await(),
        )
    }

    /** Rellena los rails de [extras] y los añade al final del layout, solo si tienen algo. */
    private fun HomeData.withExtras(extras: HomeExtras): HomeData = copy(
        becauseYouWatched = extras.because?.items.orEmpty(),
        recommended       = extras.recommended,
        collections       = extras.collections,
        favoriteChannels  = extras.favoriteChannels,
        sharedContinue    = extras.sharedContinue,
        sharedRecent      = extras.sharedRecent,
        rails             = rails + buildList {
            extras.because?.takeIf { it.items.isNotEmpty() }?.let {
                val title = homeRailTitle(HomeRailType.BecauseYouWatched, it.seedTitle)
                add(HomeRailConfig(id = BYW_ID, type = HomeRailType.BecauseYouWatched, libraryId = null, title = title))
            }
            if (extras.recommended.isNotEmpty()) add(clientRail(RECOMMENDED_ID, HomeRailType.Recommended))
            if (extras.collections.isNotEmpty()) add(clientRail(COLLECTIONS_ID, HomeRailType.Collections))
            if (extras.favoriteChannels.isNotEmpty()) add(clientRail(FAVORITES_ID, HomeRailType.FavoriteChannels))
        } + sharedRails(extras.sharedContinue, extras.sharedRecent),
    )

    /**
     * Quita [item] de Continuar viendo: optimista (desaparece ya) y, si el
     * servidor falla, vuelve a su sitio. El SSE de vuelta solo confirma.
     */
    fun removeFromContinueWatching(item: Content) {
        val before = _ui.value.data.continueWatching
        if (before.none { it.id == item.id }) return
        _ui.update { it.copy(data = it.data.copy(continueWatching = before.filterNot { c -> c.id == item.id })) }
        viewModelScope.launch {
            runCatching { repository.removeFromContinueWatching(item.id) }
                .onFailure { err ->
                    Log.w("HomeViewModel", "remove from continue watching ${item.id}: ${err.message}")
                    _ui.update { it.copy(data = it.data.copy(continueWatching = before)) }
                }
        }
    }

    /** Rails de amigos al final de Inicio, solo si tienen algo. */
    private fun sharedRails(cw: List<Content.Shared>, recent: List<Content.Shared>): List<HomeRailConfig> =
        buildList {
            if (cw.isNotEmpty()) add(clientRail(SHARED_CONTINUE_ID, HomeRailType.SharedContinue))
            if (recent.isNotEmpty()) add(clientRail(SHARED_RECENT_ID, HomeRailType.SharedRecent))
        }

    private fun CollectionSummary.toContent() = Content.Collection(
        id          = id,
        title       = name,
        subtitle    = itemCount.takeIf { it > 0 }?.let { if (it == 1) "1 película" else "$it películas" },
        posterUrl   = posterUrl,
        backdropUrl = backdropUrl ?: posterUrl,
    )

    private fun clientRail(id: String, type: HomeRailType) =
        HomeRailConfig(id = id, type = type, libraryId = null, title = homeRailTitle(type, null))

    /**
     * Al volver a Inicio (del reproductor o de una ficha): el progreso en
     * items de amigos no llega por SSE, así que se repide "Seguir viendo de
     * tus amigos" (consulta local en nuestro servidor). Si el rail aparece
     * o desaparece se recoloca al final.
     */
    fun refreshSharedContinue() {
        val repo = peers ?: return
        val current = _ui.value
        if (current.isLoading || current.error != null) return
        viewModelScope.launch {
            val cw = runCatching { repo.continueWatching() }.getOrNull() ?: return@launch
            val state = _ui.value
            if (state.isLoading || cw == state.data.sharedContinue) return@launch
            val serverRails = state.data.rails.filter {
                it.type != HomeRailType.SharedContinue && it.type != HomeRailType.SharedRecent
            }
            _ui.value = state.copy(
                data = state.data.copy(
                    sharedContinue = cw,
                    rails          = serverRails + sharedRails(cw, state.data.sharedRecent),
                ),
            )
        }
    }

    private fun optionalServerRails(nextUp: List<Content>, trending: List<Content>): List<HomeRailConfig> =
        buildList {
            if (nextUp.isNotEmpty()) add(clientRail(NEXT_UP_ID, HomeRailType.NextUp))
            if (trending.isNotEmpty()) add(clientRail(TRENDING_ID, HomeRailType.Trending))
        }

    private fun HomeRailConfig.withLibraryKind(libraries: Map<String, String>): HomeRailConfig =
        if (type == HomeRailType.LatestInLibrary) copy(libraryKind = libraries[libraryId]) else this

    private fun String.toLatestType(): String? = when (this) {
        "movies" -> "movie"
        "shows"  -> "series"
        else     -> null
    }

    /**
     * Build the hero carousel slots by merging the three discovery
     * sources web/src/components/home/HeroBanner.tsx uses, dedup'd by
     * id and capped at [HERO_MAX_SLOTS]. Mirror behaviour so Android +
     * web feel consistent.
     *
     * Priority order:
     *  1. Latest items added (this calendar year if any qualify; else
     *     the whole `latest` pool) — "Nuevo" tier.
     *  2. Trending — server-wide 7-day plays aggregate.
     *  3. Recommended — genre-affinity picks.
     *
     * Episodes are excluded from the hero (they don't make good landing
     * cards: low context, spoils which episode the user resumes on).
     * Web also filters them out — keeps the surface focused on titles.
     */
    private fun buildHeroSlots(
        latest:      List<Content>,
        trending:    List<Content>,
        recommended: List<Content>,
    ): List<Content> {
        val currentYear = java.time.Year.now().value
        val seen        = mutableSetOf<String>()
        val slots       = mutableListOf<Content>()

        // Tier 1 — "Nuevo": latest items added this year. If nothing
        // qualifies (cold catalogue), fall back to all latest so the
        // hero still has content from this source.
        // Ni episodios ni temporadas: un hero con "Season 1" como título
        // no dice nada; el hero es para títulos (película / serie).
        val titlesOnly   = latest.filter { it !is Content.Episode && it !is Content.Season }
        val thisYearOnly = titlesOnly.filter { it.year == currentYear }
        val newPool      = if (thisYearOnly.isNotEmpty()) thisYearOnly else titlesOnly

        // Tier 2 dedupes against Tier 1, Tier 3 against both. Sequence +
        // take() avoids the break/continue pattern detekt flags as too
        // jumpy, and keeps each tier's quota cap honest.
        appendUniqueHeroItems(newPool, slots, seen)
        appendUniqueHeroItems(trending, slots, seen)
        appendUniqueHeroItems(recommended, slots, seen)

        return slots
    }

    /**
     * Push items from [pool] into [slots] until the hero cap is reached,
     * skipping anything already present in [seen], plus Episode and
     * Unknown variants (too low-context for a hero slide).
     */
    private fun appendUniqueHeroItems(
        pool:  List<Content>,
        slots: MutableList<Content>,
        seen:  MutableSet<String>,
    ) {
        val remaining = HERO_MAX_SLOTS - slots.size
        if (remaining <= 0) return
        pool.asSequence()
            .filter { it !is Content.Episode && it !is Content.Unknown }
            .filter { it.id !in seen }
            .take(remaining)
            .forEach { item ->
                seen.add(item.id)
                slots.add(item)
            }
    }

    private inline fun <T : Content> safeFetch(label: String, block: () -> List<T>): List<T> {
        return runCatching(block).getOrElse { err ->
            Log.w("HomeViewModel", "rail '$label' failed: ${err.message}", err)
            emptyList()
        }
    }

    private val _trailerCurrentTimeSec = MutableStateFlow(0L)
    val trailerCurrentTimeSec: StateFlow<Long> = _trailerCurrentTimeSec.asStateFlow()

    fun onTrailerTimeUpdate(sec: Long) { _trailerCurrentTimeSec.value = sec }

    /** Card enfocada en un rail: manda en el hero (y, con calma, en el tráiler). */
    fun onCardFocused(item: Content?) {
        focusBus.tryEmit(item)
    }

    /**
     * Snapshot del estado de navegación del Home persistido en el VM para
     * sobrevivir Home → Detail → back. El NavHost guarda `rememberSaveable`
     * pero algunas piezas (qué item enfocado en cada rail) no caben ahí —
     * las guardamos aquí para que la recomposición tras back las pueda
     * leer y reanudar `LazyRow.scrollToItem` + `FocusRequester.requestFocus`.
     *
     * - [railIndex]: scroll vertical del `LazyColumn` de rails.
     * - [focusedItemIdByRail]: para cada rail (keyed por `config.id`),
     *   el `Content.id` que tenía el foco.
     */
    @androidx.compose.runtime.Immutable
    data class HomeScrollSnapshot(
        val railIndex:           Int = 0,
        val focusedItemIdByRail: Map<String, String> = emptyMap(),
    )

    private val _scrollSnapshot = MutableStateFlow(HomeScrollSnapshot())
    val scrollSnapshot: StateFlow<HomeScrollSnapshot> = _scrollSnapshot.asStateFlow()

    fun saveScrollSnapshot(railIndex: Int, focusedItemIdByRail: Map<String, String>) {
        _scrollSnapshot.value = HomeScrollSnapshot(railIndex, focusedItemIdByRail)
    }

    companion object {
        // UI snappy: heroItem/backdrop responden en 150ms tras el último focus.
        private const val UI_FOCUS_DEBOUNCE_MS = 150L
        // Trailer: 500ms para evitar spam de loads en barrido rápido.
        private const val FOCUS_DEBOUNCE_MS = 500L

        // Debounce del refresh por SSE. El camino normal ahora es selectivo
        // (solo Continuar viendo + A continuación), que es barato, así que
        // bajamos de 5s a 2s para que el sync cross-device se sienta más vivo
        // sin recargar todo el Home.
        private const val SSE_REFRESH_DEBOUNCE_MS = 2_000L

        /**
         * Cap del hero carousel. Coincide con MAX_SLOTS del web client
         * (HeroBanner.tsx) — 5 slots es el equilibrio entre variedad y
         * que la auto-rotación cubra un ciclo en ~40s.
         */
        private const val HERO_MAX_SLOTS = 5

        /**
         * Cuántos items "latest" pedir al servidor para alimentar la
         * primera tier del hero. Más que HERO_MAX_SLOTS para tener
         * margen tras el filtro de "year == currentYear".
         */
        private const val HERO_POOL_SIZE = 12

        private const val NEXT_UP_ID         = "client-next-up"
        private const val TRENDING_ID        = "client-trending"
        private const val BYW_ID             = "client-because-you-watched"
        private const val RECOMMENDED_ID     = "client-recommended"
        private const val COLLECTIONS_ID     = "client-collections"
        private const val FAVORITES_ID       = "client-favorite-channels"
        private const val SHARED_CONTINUE_ID = "client-shared-continue"
        private const val SHARED_RECENT_ID   = "client-shared-recent"

        fun factory(
            repository:     HomeRepository,
            meEventsStream: MeEventsStream,
            peers:          PeersRepository? = null,
            optionalRails:  Flow<Set<HomeRailType>> = flowOf(emptySet()),
        ) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(repository, meEventsStream.events(), peers, optionalRails) as T
                }
            }
    }
}

@androidx.compose.runtime.Immutable
data class HomeUiState(
    val isLoading: Boolean   = false,
    val data:      HomeData  = HomeData(),
    val error:     String?   = null,
)

@androidx.compose.runtime.Immutable
data class TrailerInfo(
    val itemId: String,
    val key:    String,
    val site:   String,
)

/** Rails que añade la app (no vienen del layout del servidor). */
private val CLIENT_RAILS = setOf(
    HomeRailType.BecauseYouWatched, HomeRailType.Recommended, HomeRailType.Collections,
    HomeRailType.FavoriteChannels, HomeRailType.SharedContinue, HomeRailType.SharedRecent,
)

/** Datos de los rails que la app añade tras el layout. */
private data class HomeExtras(
    val because:          BecauseYouWatched? = null,
    val recommended:      List<Content> = emptyList(),
    val collections:      List<Content.Collection> = emptyList(),
    val favoriteChannels: List<Content.LiveChannel> = emptyList(),
    val sharedContinue:   List<Content.Shared> = emptyList(),
    val sharedRecent:     List<Content.Shared> = emptyList(),
)
