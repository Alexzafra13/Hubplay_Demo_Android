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

@Immutable
data class HomeData(
    val hero:             List<Content>             = emptyList(),
    val continueWatching: List<Content.Resumable>   = emptyList(),
    val nextUp:           List<Content.Episode>     = emptyList(),
    val trending:         List<Content>             = emptyList(),
    val liveNow:          List<Content.LiveChannel> = emptyList(),
    val rails:            List<HomeRailConfig>      = emptyList(),
    /**
     * Per-rail latest items, keyed by HomeRailConfig.id. Each
     * `latest_in_library` rail in the layout gets its own entry,
     * fetched with the library_id + type=movie|series filter so the
     * card shape matches what the user expects (no episode pollution).
     */
    val latestByRailId:   Map<String, List<Content>> = emptyMap(),
    /** Federación: items de amigos a medio ver y lo último que han añadido. */
    val sharedContinue:   List<Content.Shared>      = emptyList(),
    val sharedRecent:     List<Content.Shared>      = emptyList(),
    /** Rails de descubrimiento que la web pinta fuera del layout configurable. */
    val becauseYouWatched: List<Content>            = emptyList(),
    val recommended:       List<Content>            = emptyList(),
    val collections:       List<Content.Collection> = emptyList(),
    val favoriteChannels:  List<Content.LiveChannel> = emptyList(),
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
