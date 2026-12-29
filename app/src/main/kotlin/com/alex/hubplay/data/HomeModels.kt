package com.alex.hubplay.data

import androidx.compose.runtime.Immutable

/** Título visible de un rail de Inicio (también lo usa Ajustes → Inicio). */
fun homeRailTitle(type: HomeRailType, libraryName: String?): String = when (type) {
    HomeRailType.ContinueWatching  -> "Continuar viendo"
    HomeRailType.NextUp             -> "A continuación"
    HomeRailType.Trending           -> "Tendencias"
    HomeRailType.LiveNow            -> "En directo ahora"
    HomeRailType.LatestInLibrary    -> libraryName?.let { "Lo último en $it" } ?: "Lo último"
    HomeRailType.SharedContinue     -> "Seguir viendo de tus amigos"
    HomeRailType.SharedRecent       -> "Novedades de tus amigos"
    HomeRailType.BecauseYouWatched  -> libraryName?.let { "Porque viste $it" } ?: "Porque viste"
    HomeRailType.Recommended        -> "Recomendados para ti"
    HomeRailType.Collections        -> "Colecciones"
    HomeRailType.FavoriteChannels   -> "Canales favoritos"
}

/** Cuántos items pide cada rail de descubrimiento de Inicio. */
const val RAIL_LIMIT = 12

/** "Porque viste X": el título semilla y lo que se le parece. */
@Immutable
data class BecauseYouWatched(
    val seedTitle: String,
    val items:     List<Content>,
)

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

/** Los rails de Inicio, ya en su orden. Los vacíos están pero no se pintan ([visible]). */
@Immutable
data class HomeData(val rails: List<HomeRailContent> = emptyList()) {

    /** Lo que se pinta: un rail sin nada dentro no deja hueco. */
    val visible: List<HomeRailContent> = rails.filter { it.items.isNotEmpty() }

    fun rail(type: HomeRailType): HomeRailContent? = rails.firstOrNull { it.config.type == type }

    fun items(type: HomeRailType): List<Content> = rail(type)?.items.orEmpty()

    /** Los mismos rails con el contenido nuevo de [fresh] (los que no estén aquí se ignoran). */
    fun with(fresh: List<HomeRailContent>): HomeData {
        val byId = fresh.associateBy { it.config.id }
        return HomeData(rails.map { old -> old.replacedBy(byId[old.config.id]) })
    }

    fun without(itemId: String) = HomeData(
        rails.map { rail ->
            if (rail.items.none { it.id == itemId }) rail else rail.copy(items = rail.items.filterNot { it.id == itemId })
        },
    )

    /** Lo de antes tal cual si no ha cambiado: con la misma lista, Compose no repinta el rail. */
    private fun HomeRailContent.replacedBy(fresh: HomeRailContent?): HomeRailContent = when {
        fresh == null || fresh == this -> this
        fresh.items == items           -> fresh.copy(items = items)
        else                           -> fresh
    }
}

/** Un rail de Inicio y lo que lleva dentro. */
@Immutable
data class HomeRailContent(
    val config: HomeRailConfig,
    val items:  List<Content> = emptyList(),
)

/** A single rail's place in the home layout. */
@Immutable
data class HomeRailConfig(
    val id:        String,
    val type:      HomeRailType,
    val libraryId: String?,
    val title:     String,
    /** Tipo de la biblioteca ("movies", "shows"…) en los rails "Lo último": ordena pelis antes que series. */
    val libraryKind: String? = null,
)

/**
 * The kinds of rails the home page knows how to render. Mirrors the
 * server's `HomeSection.type` enum but strips out the unknown values
 * (anything new the server adds shows up as `null` in HomeRailType.from
 * and the repo skips it — frontend-tolerant by design).
 */
enum class HomeRailType {
    ContinueWatching, NextUp, Trending, LiveNow, LatestInLibrary,

    /**
     * Rails que la app añade tras el layout del servidor, solo si tienen
     * algo: descubrimiento del catálogo propio (opcionales, se activan por
     * perfil en Ajustes → Inicio) y, al final, los de amigos.
     */
    BecauseYouWatched, Recommended, Collections, FavoriteChannels,
    SharedContinue, SharedRecent;

    companion object {
        fun from(s: String): HomeRailType? = when (s) {
            "continue_watching"  -> ContinueWatching
            "next_up"            -> NextUp
            "trending"           -> Trending
            "live_now"           -> LiveNow
            "latest_in_library"  -> LatestInLibrary
            else                 -> null
        }
    }
}

/**
 * Server-side fallback default — used when /me/home/layout returns
 * a null or empty payload (cold-start user, network blip).
 */
internal fun defaultHomeLayout(): List<HomeRailConfig> = listOf(
    HomeRailConfig("default-cw",       HomeRailType.ContinueWatching,   null, "Continuar viendo"),
    HomeRailConfig("default-latest",   HomeRailType.LatestInLibrary,    null, "Lo último"),
    HomeRailConfig("default-trending", HomeRailType.Trending,           null, "Tendencias"),
    HomeRailConfig("default-live",     HomeRailType.LiveNow,            null, "En directo ahora"),
)
