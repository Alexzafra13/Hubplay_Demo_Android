package com.alex.hubplay.data

import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.dto.HomeLayoutDto
import com.alex.hubplay.data.api.dto.HomeSectionDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Contract for the home / catalogue data surface. Screens and ViewModels
 * depend on this interface; the concrete [HomeRepositoryImpl] wires up
 * Retrofit + TokenStore. Tests swap in a [FakeHomeRepository].
 */
interface HomeRepository {
    /** Lo mismo, contestado al momento con lo guardado en disco; null si no hay caché (tests). */
    val saved: HomeRepository? get() = null

    suspend fun fetchContinueWatching(): List<Content.Resumable>
    suspend fun fetchTrending(limit: Int = 12): List<Content>
    suspend fun fetchRecommended(limit: Int = 5): List<Content>
    suspend fun fetchLatest(libraryId: String? = null, type: String? = null, limit: Int = 20): List<Content>
    suspend fun fetchLibraries(): Map<String, String>
    suspend fun fetchLiveNow(limit: Int = 10): List<Content.LiveChannel>
    suspend fun fetchHomeLayout(): List<HomeRailConfig>

    /** Todas las secciones del layout de Inicio, ocultas incluidas (Ajustes → Inicio). */
    suspend fun fetchHomeSections(): List<HomeSectionDto> = emptyList()

    /** Guarda orden y visibilidad en el servidor; devuelve lo que el servidor dejó. */
    suspend fun saveHomeSections(sections: List<HomeSectionDto>): List<HomeSectionDto> = sections

    /** Sube cada vez que se guarda el layout: Inicio lo observa para recargar. */
    val layoutVersion: StateFlow<Int> get() = MutableStateFlow(0)
    suspend fun fetchChildren(parentId: String): List<Content>
    suspend fun fetchNextUp(): List<Content.Episode>
    suspend fun fetchCatalogue(type: String, limit: Int = 60, offset: Int = 0, sortBy: String = "added_at", sortOrder: String = "desc"): List<Content>
    suspend fun fetchCollections(): List<CollectionSummary>
    suspend fun fetchCollectionDetail(id: String): CollectionDetail
    suspend fun fetchItemDetail(itemId: String): Content
    suspend fun fetchPerson(personId: String): PersonDetail
    suspend fun fetchStudio(slug: String): StudioDetail
    suspend fun fetchRecommendations(itemId: String): List<Content>
    suspend fun toggleItemFavorite(itemId: String): Boolean
    suspend fun setItemWatched(itemId: String, watched: Boolean)

    /** Quita un item de Continuar viendo sin marcarlo como visto. */
    suspend fun removeFromContinueWatching(itemId: String) = Unit

    /** "Porque viste X": recomendaciones a partir del último título terminado (null = sin semilla). */
    suspend fun fetchBecauseYouWatched(limit: Int = RAIL_LIMIT): BecauseYouWatched? = null

    /** Canales marcados con la estrella (rail "Canales favoritos"). */
    suspend fun fetchFavoriteChannels(): List<Content.LiveChannel> = emptyList()

    /** `true` si el usuario del token puede editar metadatos (admin o permiso explícito). */
    suspend fun fetchCanEditMetadata(): Boolean

    /** Cambiar carátula, fondo y logo; `null` = no se puede desde aquí. */
    val artwork: ArtworkSource? get() = null
    suspend fun fetchCanChangeArtwork(): Boolean = false

    /** Borrar películas; `null` = no se puede desde aquí. */
    val trash: TrashSource? get() = null
    suspend fun refreshItemMetadata(itemId: String)
    suspend fun fetchIdentifyCandidates(itemId: String, query: String?, year: Int?): List<IdentifyCandidate>
    suspend fun identifyItem(itemId: String, externalId: String)
    suspend fun searchItems(query: String, limit: Int = 60, offset: Int = 0): List<Content>
}

/**
 * Production implementation. Maps wire DTOs into UI-shaped domain types
 * so screens never see the API surface directly.
 */
class HomeRepositoryImpl(
    private val api:        HubplayApi,
    private val tokenStore: TokenStore,
    override val saved:     HomeRepository? = null,
    override val artwork:   ArtworkSource?  = null,
    override val trash:     TrashSource?    = null,
) : HomeRepository {

    override suspend fun fetchContinueWatching(): List<Content.Resumable> {
        val server = serverUrl()
        return api.getContinueWatching().data.orEmpty().mapNotNull { it.toResumable(server) }
    }

    override suspend fun fetchTrending(limit: Int): List<Content> {
        val server = serverUrl()
        return api.getTrending(limit).data?.items.orEmpty().map { it.toContent(server) }
    }

    override suspend fun fetchRecommended(limit: Int): List<Content> {
        val server = serverUrl()
        return api.getRecommended(limit).data?.items.orEmpty().map { it.toContent(server) }
    }

    /**
     * Latest items in a specific library, filtered by content type.
     *
     * Why both: passing `library_id` alone returns whatever was added
     * most recently — including individual episodes when a series
     * library got new content. The home rail wants the *series* card
     * with a "+N nuevos episodios" hint instead, which the server
     * synthesises when `type=series` + a single library_id are both
     * set. Same idea for movie libraries: `type=movie` strips out
     * orphan episodes that might exist in a mixed library.
     */
    override suspend fun fetchLatest(
        libraryId: String?,
        type:      String?,
        limit:     Int,
    ): List<Content> {
        val server = serverUrl()
        return api.getLatest(limit, libraryId, type)
            .data?.items.orEmpty()
            .map { it.toContent(server) }
    }

    /**
     * Library id → content_type ("movies" / "shows" / "livetv" / "mixed").
     * The home layout rails reference libraries by id; we need the type
     * to pick the right `type=` filter for `/items/latest`.
     */
    override suspend fun fetchLibraries(): Map<String, String> {
        return api.getLibraries().data.orEmpty().associate { lib ->
            lib.id to (lib.contentType ?: "mixed")
        }
    }

    override suspend fun fetchLiveNow(limit: Int): List<Content.LiveChannel> {
        val server = serverUrl()
        return api.getLiveNow(limit).data?.items.orEmpty().map { it.toContent(server) }
    }

    /**
     * Per-user home layout. Returns the rail order + visibility the
     * user configured on the web ("Personalizar inicio"). When no
     * layout is stored the server synthesises a sensible default;
     * either way we get a list of [HomeRailConfig] in display order.
     */
    private val _layoutVersion = MutableStateFlow(0)
    override val layoutVersion: StateFlow<Int> = _layoutVersion

    override suspend fun fetchHomeSections(): List<HomeSectionDto> =
        api.getHomeLayout().data?.sections.orEmpty()

    override suspend fun saveHomeSections(sections: List<HomeSectionDto>): List<HomeSectionDto> {
        val saved = api.putHomeLayout(HomeLayoutDto(version = 1, sections = sections)).data?.sections ?: sections
        _layoutVersion.update { it + 1 }
        return saved
    }

    override suspend fun fetchHomeLayout(): List<HomeRailConfig> {
        val data = api.getHomeLayout().data ?: return defaultHomeLayout()
        return data.sections
            .filter { it.visible }
            .mapNotNull { section ->
                HomeRailType.from(section.type)?.let { type ->
                    HomeRailConfig(
                        id        = section.id,
                        type      = type,
                        libraryId = section.libraryId,
                        title     = homeRailTitle(type, section.libraryName),
                    )
                }
            }
    }

    /**
     * /items/{id}/children — seasons of a series, or episodes of a season.
     * The list comes back in scanner order; SeriesScreen filters by type
     * and sorts by season_number / episode_number itself.
     */
    // En Default: la ficha de una serie pide los hijos de cada temporada y
    // mapear decenas de episodios en el hilo principal costaba 25-40 ms
    // justo mientras se compone el hero.
    override suspend fun fetchChildren(parentId: String): List<Content> = withContext(Dispatchers.Default) {
        val server = serverUrl()
        api.getChildren(parentId).data.orEmpty().map { it.toContent(server) }
    }

    /** /me/next-up — queued episodes across every series. */
    override suspend fun fetchNextUp(): List<Content.Episode> {
        val server = serverUrl()
        return api.getNextUp().data.orEmpty().map { it.toEpisode(server) }
    }

    /**
     * /items?type=movie|series — full catalogue listing for the
     * dedicated Movies / Series screens. Defaults: 60 items per page
     * ordered by added_at desc (newest first), which matches the
     * default the web client uses on /movies and /series.
     */
    override suspend fun fetchCatalogue(
        type:      String,
        limit:     Int,
        offset:    Int,
        sortBy:    String,
        sortOrder: String,
    ): List<Content> {
        val server = serverUrl()
        return api.listItems(
            type      = type,
            limit     = limit,
            offset    = offset,
            sortBy    = sortBy,
            sortOrder = sortOrder,
        ).data?.items.orEmpty().map { it.toContent(server) }
    }

    /**
     * GET /collections — the index of TMDb sagas matched by the
     * scanner. Repository absolutizes poster / backdrop URLs against
     * the paired server so Coil hits them directly without re-applying
     * BaseUrlInterceptor on every Image() composable.
     *
     * Empty list = backend resolved but has zero collections (legit on
     * a fresh deployment); failure throws. Caller distinguishes both
     * via runCatching.
     */
    override suspend fun fetchCollections(): List<CollectionSummary> {
        val server = serverUrl()
        return api.listCollections().data?.collections.orEmpty().map { it.toDomain(server) }
    }

    /**
     * GET /collections/{id} — saga hero + member movies in release
     * order. Wraps both in [CollectionDetail] for the screen.
     */
    override suspend fun fetchCollectionDetail(id: String): CollectionDetail {
        val server = serverUrl()
        val data = api.getCollection(id).data
            ?: error("collections/$id returned no data envelope")
        return data.toDomain(server)
    }

    override suspend fun fetchItemDetail(itemId: String): Content {
        val data = api.getItem(itemId).data
            ?: error("items/$itemId returned no data envelope")
        return data.toContent(serverUrl())
    }

    /**
     * Toggle the favourite flag on a movie / series / episode. Returns
     * the new state (true = now favourite). Doesn't try to be clever
     * about concurrent toggles — the server is the source of truth and
     * a stale optimistic update gets corrected on the next /me/events
     * tick.
     */
    override suspend fun toggleItemFavorite(itemId: String): Boolean {
        val resp = api.toggleItemFavorite(itemId)
        return resp.data?.isFavorite == true
    }

    /**
     * Mark an item played / unplayed from the Detail overflow menu.
     * `markPlayed` bumps play_count, clears the resume position and
     * drops the item from Continue Watching; `markUnplayed` is the
     * undo. Both are idempotent server-side, so the caller can flip the
     * local state optimistically and just fire-and-await this.
     */
    override suspend fun setItemWatched(itemId: String, watched: Boolean) {
        if (watched) api.markPlayed(itemId) else api.markUnplayed(itemId)
    }

    // Herramientas de metadatos (permiso, refresh, identify) en su propia
    // clase: son otro dominio y HomeRepositoryImpl ya roza el límite de
    // tamaño de detekt.
    private val metadataTools = MetadataTools(api, tokenStore)

    override suspend fun removeFromContinueWatching(itemId: String) = api.removeFromContinueWatching(itemId)

    override suspend fun fetchBecauseYouWatched(limit: Int): BecauseYouWatched? {
        val server = serverUrl()
        return api.getBecauseYouWatched(limit).data?.toDomain { it.toContent(server) }
    }

    override suspend fun fetchFavoriteChannels(): List<Content.LiveChannel> {
        val server = serverUrl()
        return api.listFavoriteChannels().data.orEmpty().map { it.toFavorite(absolutize(it.logoUrl, server)) }
    }

    override suspend fun fetchCanEditMetadata(): Boolean = metadataTools.fetchCanEditMetadata()
    override suspend fun fetchCanChangeArtwork(): Boolean = metadataTools.fetchCanChangeArtwork()
    override suspend fun refreshItemMetadata(itemId: String) = metadataTools.refreshItemMetadata(itemId)
    override suspend fun fetchIdentifyCandidates(itemId: String, query: String?, year: Int?): List<IdentifyCandidate> =
        metadataTools.fetchIdentifyCandidates(itemId, query, year)
    override suspend fun identifyItem(itemId: String, externalId: String) =
        metadataTools.identifyItem(itemId, externalId)

    /**
     * GET /people/{id} — profile + filmography. Image + poster paths come
     * back server-relative, so we absolutize them here. Filmography
     * entries are mapped to [Content] so the PersonDetail grid reuses
     * MediaCard + the standard open-item navigation.
     */
    override suspend fun fetchPerson(personId: String): PersonDetail {
        val server = serverUrl()
        val data = api.getPerson(personId).data
            ?: error("people/$personId returned no data envelope")
        return PersonDetail(
            id          = data.id,
            name        = data.name,
            type        = data.type,
            imageUrl    = absolutize(data.imageUrl, server),
            filmography = data.filmography.map { it.toContent(server) },
        )
    }

    /**
     * GET /studios/{slug} — studio/network profile + its catalogue.
     * Items reuse the ItemSummaryDto mapper so navigation works as usual.
     */
    override suspend fun fetchStudio(slug: String): StudioDetail {
        val server = serverUrl()
        val data = api.getStudio(slug).data
            ?: error("studios/$slug returned no data envelope")
        return StudioDetail(
            id      = data.id,
            name    = data.name,
            slug    = data.slug,
            logoUrl = absolutize(data.logoUrl, server),
            items   = data.items.map { it.toTitle(server) },
        )
    }

    /**
     * GET /items/{id}/recommendations — TMDb "more like this", filtered to
     * candidates the user actually owns (`in_library` + a `local_id`) so
     * every card on the rail opens a real Detail. The DTO carries no type;
     * on a movie's Detail these are movies, so we emit [Content.Movie].
     */
    override suspend fun fetchRecommendations(itemId: String): List<Content> {
        val server = serverUrl()
        return api.getRecommendations(itemId).data?.items.orEmpty()
            .mapNotNull { rec -> rec.toContent(server) }
    }

    /**
     * Full-text search across the catalogue. Returns the same [Content]
     * shape Home rails use so the result grid can reuse MediaCard +
     * navigate to Detail/Series with the existing rules. Empty query
     * short-circuits without hitting the network.
     */
    override suspend fun searchItems(query: String, limit: Int, offset: Int): List<Content> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val server = serverUrl()
        return api.searchItems(query = q, limit = limit, offset = offset).data.map { it.toContent(server) }
    }

    private suspend fun serverUrl(): String =
        tokenStore.snapshot().serverUrl?.trimEnd('/').orEmpty()
}
