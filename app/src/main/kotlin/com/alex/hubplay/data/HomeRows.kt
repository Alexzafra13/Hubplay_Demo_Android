package com.alex.hubplay.data

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.alex.hubplay.data.api.dto.PreferenceValueDto
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Las filas de Inicio, las mismas y con el mismo nombre que en la web (`homeRows.ts`). */
object HomeRowId {
    const val CONTINUE    = "continue"
    const val LIVE        = "live"
    const val RECENT      = "recent"
    const val RECOMMENDED = "recommended"
    const val TRENDING    = "trending"
    const val CINEMA      = "cinema"
    const val PLATFORMS   = "platforms"
    const val FRIENDS     = "friends"

    /** `list:<addon>/<tipo>/<id>`: una lista de un add-on (Trakt…). */
    const val LIST_PREFIX = "list:"

    val ALL = listOf(CONTINUE, LIVE, RECENT, RECOMMENDED, TRENDING, CINEMA, PLATFORMS, FRIENDS)
}

/** Una fila en el orden de la persona; así la guarda también la web en `home.rows`. */
@Immutable
@JsonClass(generateAdapter = true)
data class HomeRow(val id: String, val visible: Boolean = true)

/** Las listas de los add-ons, sin las de TMDb, que tienen sus filas. */
fun addonLists(lists: List<OnlineList>): List<OnlineList> = lists.filterNot { it.isTmdb }

/**
 * Lo guardado, más lo que falte: las filas nuevas al final y las listas de
 * los add-ons apagadas hasta que se enciendan. Las listas que ya no existen
 * se quitan; mientras no se sabe cuáles hay ([lists] null) se dejan.
 */
fun homeRows(saved: List<HomeRow>, lists: List<OnlineList>?): List<HomeRow> {
    val listIds = addonLists(lists.orEmpty()).map { HomeRowId.LIST_PREFIX + it.key }
    val known = (HomeRowId.ALL + listIds).toSet()
    val rows = saved.filter { it.id in known || (lists == null && it.id.startsWith(HomeRowId.LIST_PREFIX)) }
    val have = rows.mapTo(HashSet()) { it.id }
    return rows +
        HomeRowId.ALL.filterNot { it in have }.map { HomeRow(it, visible = true) } +
        listIds.filterNot { it in have }.map { HomeRow(it, visible = false) }
}

/** De qué filas de la lista larga de antes sale cada una de ahora. */
private fun HomeSectionDto.became(): String? = when (type) {
    "continue_watching", "next_up", "peer_continue_watching" -> HomeRowId.CONTINUE
    "live_now", "favorite_channels"                          -> HomeRowId.LIVE
    "latest_in_library"                                      -> HomeRowId.RECENT
    "recommended", "because_you_watched", "trending"         -> HomeRowId.RECOMMENDED
    "peer_recent"                                            -> HomeRowId.FRIENDS
    "online_rail"                                            -> HomeRowId.TRENDING
    else -> when {
        key == "tmdb/all/trending"                                      -> HomeRowId.TRENDING
        key == "tmdb/movie/now_playing" || key == "tmdb/movie/upcoming" -> HomeRowId.CINEMA
        key?.startsWith("tmdb/all/provider:") == true                   -> HomeRowId.PLATFORMS
        else                                                            -> null
    }
}

/**
 * Para quien aún no ha guardado las de ahora: sigue apagado lo que tenía
 * apagado del todo. Lo `unavailable` lo apagó el servidor, no la persona.
 */
fun rowsFromLayout(sections: List<HomeSectionDto>): List<HomeRow> {
    val before = sections.groupBy { it.became() }
    return HomeRowId.ALL.map { id ->
        HomeRow(id, visible = before[id]?.any { it.visible || it.unavailable } ?: true)
    }
}

/** Lo que la persona ha elegido para su Inicio, en la web o aquí. */
@Immutable
data class HomePreferences(
    val rows:     List<HomeRow> = emptyList(),
    /** Id de la lista elegida en Plataformas ("" = la primera). */
    val platform: String = "",
    /** País de las filas de TMDb ("" = el del servidor). */
    val region:   String = "",
)

/**
 * Las preferencias de Inicio (`/me/preferences`): un mapa clave → JSON en
 * texto, compartido con la web. Cambiar algo en un sitio cambia el otro.
 */
class HomeRowsRepository(private val api: HubplayApi, moshi: Moshi) {

    private val rowsJson = moshi.adapter<List<HomeRow>>(Types.newParameterizedType(List::class.java, HomeRow::class.java))
    private val textJson = moshi.adapter(String::class.java)

    private val _version = MutableStateFlow(0)

    /** Sube cada vez que se guardan las filas: Inicio lo observa para recargar. */
    val version: StateFlow<Int> = _version.asStateFlow()

    suspend fun load(): HomePreferences {
        val prefs = api.getMyPreferences().data.orEmpty()
        val saved = prefs[ROWS]?.let { runCatching { rowsJson.fromJson(it) }.getOrNull() }
        return HomePreferences(
            rows     = saved ?: rowsFromLayout(runCatching { api.getHomeLayout().data?.sections }.getOrNull().orEmpty()),
            platform = prefs.text(PLATFORM),
            region   = prefs.text(REGION),
        )
    }

    suspend fun save(rows: List<HomeRow>) {
        api.setMyPreference(ROWS, PreferenceValueDto(rowsJson.toJson(rows)))
        _version.update { it + 1 }
    }

    suspend fun savePlatform(listId: String) =
        api.setMyPreference(PLATFORM, PreferenceValueDto(textJson.toJson(listId)))

    private fun Map<String, String>.text(key: String): String =
        this[key]?.let { runCatching { textJson.fromJson(it) }.getOrNull() }.orEmpty()

    private companion object {
        const val ROWS     = "home.rows"
        const val PLATFORM = "home.platform"
        const val REGION   = "home.region"
    }
}
