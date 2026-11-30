package com.alex.hubplay.ui.home

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeRailConfig
import com.alex.hubplay.data.HomeRailType

/**
 * Rails opcionales de Inicio: no salen salvo que el perfil los active en
 * Ajustes → Inicio (se guardan en la tele, ver `HomeRailsStore`). Por
 * defecto Inicio queda en Continuar viendo, lo último de cada biblioteca y
 * los canales en directo.
 */
val OPTIONAL_HOME_RAILS: List<HomeRailType> = listOf(
    HomeRailType.NextUp,
    HomeRailType.Trending,
    HomeRailType.BecauseYouWatched,
    HomeRailType.Recommended,
    HomeRailType.Collections,
    HomeRailType.FavoriteChannels,
)

/**
 * Rails que pinta Inicio, en orden fijo:
 * 1. Continuar viendo (solo si hay algo pendiente).
 * 2. Lo último en películas, luego en series y luego el resto de bibliotecas.
 * 3. En directo ahora.
 * 4. Los opcionales activados, en el orden de [OPTIONAL_HOME_RAILS].
 * 5. Los de amigos.
 *
 * Un rail sin items no se pinta (antes dejaba su hueco en blanco). Dentro
 * de un mismo grupo se respeta el orden del servidor.
 */
internal fun homeRailsToShow(data: HomeData, enabledOptional: Set<HomeRailType>): List<HomeRailConfig> =
    data.rails
        .asSequence()
        .distinctBy { it.id }
        .filter { it.type !in OPTIONAL_HOME_RAILS || it.type in enabledOptional }
        .filter { data.railItems(it).isNotEmpty() }
        .sortedBy { it.rank() }
        .toList()

/** Rails de tarjetas 16:9 (más bajos que los de carátulas). */
internal val HomeRailConfig.isLandscape: Boolean
    get() = type == HomeRailType.ContinueWatching || type == HomeRailType.NextUp ||
        type == HomeRailType.LiveNow || type == HomeRailType.FavoriteChannels

/** Items de un rail de Inicio (lo mismo que pinta `RenderRail`). */
internal fun HomeData.railItems(config: HomeRailConfig): List<Content> = when (config.type) {
    HomeRailType.ContinueWatching  -> continueWatching
    HomeRailType.NextUp            -> nextUp
    HomeRailType.Trending          -> trending
    HomeRailType.LiveNow           -> liveNow
    HomeRailType.LatestInLibrary   -> latestByRailId[config.id].orEmpty()
    HomeRailType.SharedContinue    -> sharedContinue
    HomeRailType.SharedRecent      -> sharedRecent
    HomeRailType.BecauseYouWatched -> becauseYouWatched
    HomeRailType.Recommended       -> recommended
    HomeRailType.Collections       -> collections
    HomeRailType.FavoriteChannels  -> favoriteChannels
}

private fun HomeRailConfig.rank(): Int = when (type) {
    HomeRailType.ContinueWatching -> RANK_CONTINUE
    HomeRailType.LatestInLibrary  -> when (libraryKind) {
        "movies" -> RANK_LATEST_MOVIES
        "shows"  -> RANK_LATEST_SHOWS
        else     -> RANK_LATEST_OTHER
    }
    HomeRailType.LiveNow          -> RANK_LIVE
    HomeRailType.SharedContinue   -> RANK_SHARED
    HomeRailType.SharedRecent     -> RANK_SHARED + 1
    else                          -> RANK_OPTIONAL + OPTIONAL_HOME_RAILS.indexOf(type)
}

private const val RANK_CONTINUE      = 0
private const val RANK_LATEST_MOVIES = 1
private const val RANK_LATEST_SHOWS  = 2
private const val RANK_LATEST_OTHER  = 3
private const val RANK_LIVE          = 4
private const val RANK_OPTIONAL      = 10
private const val RANK_SHARED        = 100
