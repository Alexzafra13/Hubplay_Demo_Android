package com.alex.hubplay.data

import android.util.Log
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.merge
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Inicio a medida que llega. [done] = ya no va a llegar nada más;
 * [serverAnswered] = false si el servidor no contestó ni al layout.
 */
data class HomeLoad(
    val data:           HomeData,
    val done:           Boolean = false,
    val serverAnswered: Boolean = true,
)

/**
 * Pide los rails de Inicio. Primero sale lo de arriba (Continuar viendo y lo
 * último) y el resto se va sumando por debajo según contesta, así un
 * endpoint lento no retrasa la pantalla. Un rail que falla se queda con lo
 * que ya tenía: un corte no vacía Inicio.
 */
class HomeLoader(
    private val repository: HomeRepository,
    /** Federación; null en tests y capturas (sin rails de amigos). */
    private val peers:      PeersRepository? = null,
) {
    fun load(optional: Set<HomeRailType>, shown: HomeData = HomeData()): Flow<HomeLoad> = channelFlow {
        val layoutDef    = async { attempt { repository.fetchHomeLayout() }.logged("layout") }
        val librariesDef = async { attempt { repository.fetchLibraries() }.logged("libraries") }
        // No depende del layout: sale ya, a la vez que él.
        val continueDef  = async { attempt { repository.fetchContinueWatching() } }

        val layout = layoutDef.await()
        val plan = planHome(
            layout    = layout.getOrNull() ?: shown.rails.map { it.config }.ifEmpty { defaultHomeLayout() },
            libraries = librariesDef.await().getOrDefault(emptyMap()),
            optional  = optional,
        )
        val before = shown.rails.associateBy { it.config.id }
        var load = HomeLoad(
            data           = HomeData(plan.map { HomeRailContent(it, before[it.id]?.items.orEmpty()) }),
            serverAnswered = layout.isSuccess,
        )

        val (top, rest) = plan.partition { it.type in TOP_RAILS }
        load = load.copy(data = load.data.with(fetchAll(top, continueDef)))
        send(load)
        rest.map { flow { emit(fetch(it)) } }.merge().collect { rail ->
            load = load.copy(data = load.data.with(listOfNotNull(rail)))
            send(load)
        }
        send(load.copy(done = true))
    }.distinctUntilChanged()

    /** Solo los rails de [shown] de esos tipos, vueltos a pedir. */
    suspend fun reload(types: Set<HomeRailType>, shown: HomeData): List<HomeRailContent> =
        fetchAll(shown.rails.map { it.config }.filter { it.type in types })

    private suspend fun fetchAll(
        rails:       List<HomeRailConfig>,
        continueDef: Deferred<Result<List<Content>>>? = null,
    ): List<HomeRailContent> = coroutineScope {
        rails.map { config ->
            async {
                val ready = continueDef?.takeIf { config.type == HomeRailType.ContinueWatching }
                if (ready != null) ready.await().toRail(config) else fetch(config)
            }
        }.awaitAll().filterNotNull()
    }

    /** El rail con lo que tiene ahora, o null si no se pudo pedir. */
    private suspend fun fetch(config: HomeRailConfig): HomeRailContent? {
        if (config.type == HomeRailType.BecauseYouWatched) return fetchBecause(config)
        return attempt { itemsOf(config) }.toRail(config)
    }

    private suspend fun fetchBecause(config: HomeRailConfig): HomeRailContent? =
        attempt { repository.fetchBecauseYouWatched() }
            .logged(config.id)
            .map { because ->
                HomeRailContent(
                    config = config.copy(title = homeRailTitle(config.type, because?.seedTitle)),
                    items  = because?.items.orEmpty(),
                )
            }
            .getOrNull()

    private suspend fun itemsOf(config: HomeRailConfig): List<Content> = when (config.type) {
        HomeRailType.ContinueWatching  -> repository.fetchContinueWatching()
        HomeRailType.NextUp            -> repository.fetchNextUp()
        HomeRailType.Trending          -> repository.fetchTrending()
        HomeRailType.LiveNow           -> repository.fetchLiveNow()
        HomeRailType.LatestInLibrary   -> repository.fetchLatest(config.libraryId, config.latestType())
        HomeRailType.Recommended       -> repository.fetchRecommended(RAIL_LIMIT)
        HomeRailType.Collections       -> repository.fetchCollections().map { it.toContent() }
        HomeRailType.FavoriteChannels  -> repository.fetchFavoriteChannels()
        HomeRailType.SharedContinue    -> peers?.continueWatching().orEmpty()
        HomeRailType.SharedRecent      -> peers?.recent().orEmpty()
        HomeRailType.BecauseYouWatched -> repository.fetchBecauseYouWatched()?.items.orEmpty()
    }

    private fun Result<List<Content>>.toRail(config: HomeRailConfig): HomeRailContent? =
        logged(config.id).getOrNull()?.let { HomeRailContent(config, it) }

    private fun <T> Result<T>.logged(what: String): Result<T> =
        onFailure { Log.w(TAG, "$what: ${it.message}") }

    private companion object {
        const val TAG = "HomeLoader"

        /** Sin ellos no hay pantalla que enseñar; el resto va por debajo. */
        val TOP_RAILS = setOf(HomeRailType.ContinueWatching, HomeRailType.LatestInLibrary)
    }
}

/** Inicio con lo guardado de la última vez y, detrás, con lo de ahora. */
class HomeLoaders(
    private val fresh:   HomeLoader,
    private val saved:   HomeLoader? = null,
    /** Dónde se prepara todo: fuera del hilo que dibuja, salvo en los tests. */
    private val context: CoroutineContext = EmptyCoroutineContext,
) {
    fun load(optional: Set<HomeRailType>, shown: HomeData): Flow<HomeLoad> = flow {
        var known = shown
        if (saved != null && shown.visible.isEmpty()) {
            val stored = saved.load(optional).last().data
            if (stored.visible.isNotEmpty()) {
                known = stored
                emit(HomeLoad(stored))
            }
        }
        emitAll(fresh.load(optional, known))
    }.flowOn(context)

    suspend fun reload(types: Set<HomeRailType>, shown: HomeData): List<HomeRailContent> = fresh.reload(types, shown)
}

private fun HomeRailConfig.latestType(): String? = when (libraryKind) {
    "movies" -> "movie"
    "shows"  -> "series"
    else     -> null
}

private fun CollectionSummary.toContent() = Content.Collection(
    id          = id,
    title       = name,
    subtitle    = itemCount.takeIf { it > 0 }?.let { if (it == 1) "1 película" else "$it películas" },
    posterUrl   = posterUrl,
    backdropUrl = backdropUrl ?: posterUrl,
)
