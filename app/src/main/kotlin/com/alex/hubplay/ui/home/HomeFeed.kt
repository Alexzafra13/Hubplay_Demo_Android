package com.alex.hubplay.ui.home

import android.util.Log
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.ContinueSources
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeOnline
import com.alex.hubplay.data.HomePreferences
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.HomeRow
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.HomeRowsRepository
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.toHomeContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * De dónde saca Inicio lo de cada fila. Solo se pide lo de las filas que se
 * ven, y cada una es opcional: si una falla (o el servidor es antiguo y no
 * la tiene) se queda vacía y las demás salen igual.
 */
class HomeFeed(
    private val catalog: HomeRepository,
    private val prefs:   HomeRowsRepository,
    /** Federación y add-ons; null en tests y capturas que no los usan. */
    private val peers:   PeersRepository? = null,
    private val online:  OnlineRepository? = null,
) {
    /** Sube cuando Ajustes → Inicio guarda otras filas. */
    val version get() = prefs.version

    /** Lo elegido por la persona; null si el servidor no contesta. */
    suspend fun preferences(): HomePreferences? =
        attempt("preferences", null) { prefs.load() }.also { online?.region = it?.region?.ifBlank { null } }

    suspend fun savePlatform(listId: String) = attempt("save platform", Unit) { prefs.savePlatform(listId) }

    /** La cabecera y las filas que salen de este servidor (y de los amigos), a la vez. */
    suspend fun load(rows: List<HomeRow>): HomeData = coroutineScope {
        val shown = rows.mapTo(HashSet()) { it.id }
        val hero = async { attempt("hero", emptyList()) { catalog.fetchHero() } }
        val sources = async {
            if (HomeRowId.CONTINUE in shown) continueSources() else ContinueSources()
        }
        val live = async { row(HomeRowId.LIVE, shown) { catalog.fetchLiveNow() } }
        val recent = async { row(HomeRowId.RECENT, shown) { catalog.fetchLatest(type = TYPE_TITLE) } }
        val recommended = async { row(HomeRowId.RECOMMENDED, shown) { catalog.fetchRecommended(ROW_LIMIT) } }
        val friends = async { row(HomeRowId.FRIENDS, shown) { peers?.recent().orEmpty() } }

        val forYou = recommended.await()
        val recommendedOrPopular = forYou.ifEmpty { row(HomeRowId.RECOMMENDED, shown) { catalog.fetchTrending(ROW_LIMIT) } }
        HomeData(
            rows            = rows,
            hero            = hero.await(),
            continueSources = sources.await(),
            liveNow         = live.await(),
            recent          = recent.await(),
            recommended     = recommendedOrPopular,
            popularInstead  = forYou.isEmpty(),
            friends         = friends.await(),
        )
    }

    private suspend fun <T> row(id: String, shown: Set<String>, block: suspend () -> List<T>): List<T> =
        if (id in shown) attempt(id, emptyList(), block) else emptyList()

    private suspend fun continueSources(): ContinueSources = coroutineScope {
        val local = async { attempt("continue", emptyList()) { catalog.fetchContinueWatching() } }
        val nextUp = async { attempt("next up", emptyList()) { catalog.fetchNextUp() } }
        withElsewhere(ContinueSources()).copy(local = local.await(), nextUp = nextUp.await())
    }

    /** Lo nuestro de "Seguir viendo" (avisa el SSE). Si falla, se deja lo que había. */
    suspend fun withLocal(before: ContinueSources): ContinueSources = coroutineScope {
        val local = async { attempt("continue", before.local) { catalog.fetchContinueWatching() } }
        val nextUp = async { attempt("next up", before.nextUp) { catalog.fetchNextUp() } }
        before.copy(local = local.await(), nextUp = nextUp.await())
    }

    /** Lo online y lo de amigos a medias: no llega por SSE, se pide al volver a Inicio. */
    suspend fun withElsewhere(before: ContinueSources): ContinueSources = coroutineScope {
        val titles = async {
            attempt("continue online", before.online) { online?.continueWatching().orEmpty().map { it.toHomeContent() } }
        }
        val shared = async { attempt("continue shared", before.shared) { peers?.continueWatching().orEmpty() } }
        before.copy(online = titles.await(), shared = shared.await())
    }

    suspend fun remove(item: Content) {
        if (item is Content.Online) {
            online?.deleteProgress(item.onlineType, item.onlineId)
        } else {
            catalog.removeFromContinueWatching(item.id)
        }
    }

    /** Qué listas hay en los add-ons; si falla, las que se sabían (o ninguna: sus filas no salen). */
    suspend fun onlineLists(before: HomeOnline): HomeOnline {
        val home = attempt("online", null) { online?.home() }
            ?: return before.copy(lists = before.lists.orEmpty())
        return before.copy(
            lists   = home.lists,
            popular = home.rails.firstOrNull()?.items.orEmpty().map { it.toHomeContent() },
        )
    }

    /** Primera página de [list]; vacía si falla. */
    suspend fun titles(list: OnlineList): List<Content> = attempt(list.key, emptyList()) {
        online?.listPage(list, limit = ROW_LIMIT)?.items.orEmpty().map { it.toHomeContent() }
    }

    suspend fun itemDetail(id: String): Content = catalog.fetchItemDetail(id)

    private suspend fun <T> attempt(what: String, fallback: T, block: suspend () -> T): T =
        runCatching { block() }.getOrElse {
            // Cancelar no es fallar: quien canceló no quiere el resultado.
            if (it is CancellationException) throw it
            Log.w("HomeFeed", "$what: ${it.message}")
            fallback
        }

    private companion object {
        const val ROW_LIMIT = 20

        /** Películas y series, sin sus episodios. */
        const val TYPE_TITLE = "title"
    }
}
