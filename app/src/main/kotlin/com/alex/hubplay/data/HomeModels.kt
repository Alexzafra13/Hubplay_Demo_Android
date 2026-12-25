package com.alex.hubplay.data

import androidx.compose.runtime.Immutable

/** Un resultado de TMDb al re-identificar un item (Detalle → Identificar). */
@Immutable
data class IdentifyCandidate(
    val externalId: String,
    val title:      String,
    val year:       Int?,
    val overview:   String,
    val posterUrl:  String?,
    val score:      Double,
)

/**
 * Row in the Collections tab grid. Trimmed to what the tile renders:
 * name + poster + member count badge. Detail is fetched on demand.
 */
@Immutable
data class CollectionSummary(
    val id:          String,
    val name:        String,
    val itemCount:   Int,
    val posterUrl:   String?,
    val backdropUrl: String?,
)

/**
 * Full collection detail with member movies in release order. Members
 * reuse [Content] so the same grid + card code as Movies/Series works
 * without translation.
 */
@Immutable
data class CollectionDetail(
    val id:          String,
    val tmdbId:      Int?,
    val name:        String,
    val overview:    String?,
    val posterUrl:   String?,
    val backdropUrl: String?,
    val items:       List<Content>,
)

/** Lo que hay en Inicio: las filas que se ven, en su orden, y lo de cada una. */
@Immutable
data class HomeData(
    val rows:            List<HomeRow>             = emptyList(),
    val hero:            List<Content>             = emptyList(),
    val continueSources: ContinueSources           = ContinueSources(),
    val liveNow:         List<Content.LiveChannel> = emptyList(),
    val recent:          List<Content>             = emptyList(),
    val recommended:     List<Content>             = emptyList(),
    /** Sin historial no hay recomendados: en su sitio va lo más visto en este servidor. */
    val popularInstead:  Boolean                   = false,
    val friends:         List<Content.Shared>      = emptyList(),
    val online:          HomeOnline                = HomeOnline(),
)

/**
 * De dónde sale "Seguir viendo". Van por separado porque se refrescan a
 * ritmos distintos (lo nuestro por SSE; lo online y lo de amigos, al volver).
 */
@Immutable
data class ContinueSources(
    val local:  List<Content.Resumable> = emptyList(),
    val nextUp: List<Content.Episode>   = emptyList(),
    val online: List<Content.Online>    = emptyList(),
    val shared: List<Content.Shared>    = emptyList(),
) {
    /** Todo en una fila, lo último visto delante. Una serie a medias no repite con su siguiente episodio. */
    val all: List<Content.Resumable> = run {
        val halfway = local.mapNotNullTo(HashSet()) { (it as? Content.Episode)?.seriesId }
        (local + nextUp.filterNot { it.seriesId in halfway } + online + shared).sortedByDescending { it.lastPlayedAt }
    }

    /** Solo se quita lo que está a medias aquí u online; el siguiente episodio y lo de amigos, no. */
    fun canRemove(item: Content): Boolean = item is Content.Online || local.any { it.id == item.id }

    fun without(item: Content): ContinueSources = copy(
        local  = local.filterNot { it.id == item.id },
        online = online.filterNot { it.id == item.id },
    )
}

/** Las filas que salen de los add-ons: qué listas hay, cuál se ve y sus títulos. */
@Immutable
data class HomeOnline(
    /** null = el servidor aún no ha dicho qué hay. */
    val lists:    List<OnlineList>?          = null,
    /** Primera fila con títulos: las Tendencias de un servidor sin clave de TMDb. */
    val popular:  List<Content>              = emptyList(),
    /** Primera página de cada lista ya pedida, por [OnlineList.key]. */
    val titles:   Map<String, List<Content>> = emptyMap(),
    /** Id de la lista elegida en Plataformas y en Cine ("" = la primera). */
    val platform: String                     = "",
    val cinema:   String                     = "",
) {
    /** Las listas entre las que elige una fila (una sola: no hay nada que elegir). */
    fun choices(rowId: String): List<OnlineList> {
        val all = lists.orEmpty()
        return when (rowId) {
            HomeRowId.TRENDING  -> all.filter { it.isTmdb && it.id == LIST_TRENDING }.take(1)
            HomeRowId.CINEMA    -> all.filter { it.isTmdb && it.id in LISTS_CINEMA }
            HomeRowId.PLATFORMS -> all.filter { it.platform != null }
            else                -> addonLists(all).filter { HomeRowId.LIST_PREFIX + it.key == rowId }
        }
    }

    /** La lista que se ve en esa fila, si la hay. */
    fun shown(rowId: String): OnlineList? {
        val choices = choices(rowId)
        val wanted = when (rowId) {
            HomeRowId.PLATFORMS -> platform
            HomeRowId.CINEMA    -> cinema
            else                -> ""
        }
        return choices.firstOrNull { it.id == wanted } ?: choices.firstOrNull()
    }

    private companion object {
        const val LIST_TRENDING = "trending"
        val LISTS_CINEMA = setOf("now_playing", "upcoming")
    }
}
