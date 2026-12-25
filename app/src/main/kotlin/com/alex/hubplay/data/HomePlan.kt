package com.alex.hubplay.data

/**
 * Rails opcionales de Inicio: no salen (ni se piden) salvo que el perfil los
 * active en Ajustes → Inicio (se guardan en la tele, ver [HomeRailsStore]).
 * Por defecto Inicio queda en Continuar viendo, lo último de cada biblioteca
 * y los canales en directo.
 */
val OPTIONAL_HOME_RAILS: List<HomeRailType> = listOf(
    HomeRailType.NextUp,
    HomeRailType.Trending,
    HomeRailType.BecauseYouWatched,
    HomeRailType.Recommended,
    HomeRailType.Collections,
    HomeRailType.FavoriteChannels,
)

private val SHARED_RAILS = listOf(HomeRailType.SharedContinue, HomeRailType.SharedRecent)

/** Los que manda el layout del servidor; el resto los pone la app. */
private val SERVER_RAILS = setOf(HomeRailType.ContinueWatching, HomeRailType.LatestInLibrary, HomeRailType.LiveNow)

/**
 * Qué rails lleva Inicio, en orden fijo:
 * 1. Continuar viendo.
 * 2. Lo último en películas, luego en series y luego el resto de bibliotecas.
 * 3. En directo ahora.
 * 4. Los opcionales activados, en el orden de [OPTIONAL_HOME_RAILS].
 * 5. Los de amigos.
 *
 * Dentro de un mismo grupo se respeta el orden del servidor ([layout]).
 * [libraries] es el tipo de cada biblioteca por id.
 */
internal fun planHome(
    layout:    List<HomeRailConfig>,
    libraries: Map<String, String>,
    optional:  Set<HomeRailType>,
): List<HomeRailConfig> {
    val fromServer = layout
        .distinctBy { it.id }
        .filter { it.type in SERVER_RAILS }
        .map { it.copy(libraryKind = libraries[it.libraryId] ?: it.libraryKind) }
        .sortedBy { it.rank() }
    return fromServer + OPTIONAL_HOME_RAILS.filter { it in optional }.map(::appRail) + SHARED_RAILS.map(::appRail)
}

private fun appRail(type: HomeRailType) =
    HomeRailConfig(id = "client-${type.name}", type = type, libraryId = null, title = homeRailTitle(type, null))

private fun HomeRailConfig.rank(): Int = when (type) {
    HomeRailType.ContinueWatching -> RANK_CONTINUE
    HomeRailType.LatestInLibrary  -> when (libraryKind) {
        "movies" -> RANK_LATEST_MOVIES
        "shows"  -> RANK_LATEST_SHOWS
        else     -> RANK_LATEST_OTHER
    }
    else                          -> RANK_LIVE
}

private const val RANK_CONTINUE      = 0
private const val RANK_LATEST_MOVIES = 1
private const val RANK_LATEST_SHOWS  = 2
private const val RANK_LATEST_OTHER  = 3
private const val RANK_LIVE          = 4
