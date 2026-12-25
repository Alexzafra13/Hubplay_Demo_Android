package com.alex.hubplay.ui.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.OnlineList

/** Una fila de Inicio tal y como se pinta. */
@Immutable
data class HomeSection(
    val id:             String,
    val items:          List<Content>,
    /** Sin recomendados, esa fila enseña lo popular y se llama de otra manera. */
    val popularInstead: Boolean = false,
    /** La lista online que se ve: "Ver todo" y, en las de un add-on, el título. */
    val list:           OnlineList? = null,
    /** Botones junto al título (Cine, Plataformas); vacío si no hay qué elegir. */
    val choices:        List<OnlineList> = emptyList(),
    val isLoading:      Boolean = false,
) {
    /** Tarjetas 16:9: filas más bajas que las de carátulas. */
    val isLandscape: Boolean get() = id == HomeRowId.CONTINUE || id == HomeRowId.LIVE
}

/**
 * Las filas que pinta Inicio, en el orden de la persona. Una fila sin nada
 * no sale (dejaría un hueco), salvo que tenga botones: ahí se puede elegir
 * otra lista.
 */
internal fun homeSections(data: HomeData): List<HomeSection> = data.rows.mapNotNull { row ->
    when (row.id) {
        HomeRowId.CONTINUE    -> HomeSection(row.id, data.continueSources.all)
        HomeRowId.LIVE        -> HomeSection(row.id, data.liveNow)
        HomeRowId.RECENT      -> HomeSection(row.id, data.recent)
        HomeRowId.RECOMMENDED -> HomeSection(row.id, data.recommended, popularInstead = data.popularInstead)
        HomeRowId.FRIENDS     -> HomeSection(row.id, data.friends)
        else                  -> data.onlineSection(row.id)
    }?.takeIf { it.items.isNotEmpty() || it.isLoading || it.choices.isNotEmpty() }
}

private fun HomeData.onlineSection(rowId: String): HomeSection? {
    val list = online.shown(rowId)
    if (list == null) {
        // Sin clave de TMDb, Tendencias es la primera fila que dé un add-on.
        return if (rowId == HomeRowId.TRENDING) HomeSection(rowId, online.popular) else null
    }
    val titles = online.titles[list.key]
    return HomeSection(
        id        = rowId,
        items     = titles.orEmpty(),
        list      = list,
        choices   = online.choices(rowId).takeIf { it.size > 1 }.orEmpty(),
        isLoading = titles == null,
    )
}

/** Título de una fila; las de los add-ons se llaman como su lista. */
@Composable
internal fun homeRowTitle(rowId: String, list: OnlineList?, popularInstead: Boolean = false): String {
    if (list != null && rowId.startsWith(HomeRowId.LIST_PREFIX)) return list.name
    val res = if (popularInstead && rowId == HomeRowId.RECOMMENDED) R.string.home_row_popular else homeRowTitleRes(rowId)
    return res?.let { stringResource(it) }.orEmpty()
}

@StringRes
private fun homeRowTitleRes(rowId: String): Int? = when (rowId) {
    HomeRowId.CONTINUE    -> R.string.home_row_continue
    HomeRowId.LIVE        -> R.string.home_row_live
    HomeRowId.RECENT      -> R.string.home_row_recent
    HomeRowId.RECOMMENDED -> R.string.home_row_recommended
    HomeRowId.TRENDING    -> R.string.home_row_trending
    HomeRowId.CINEMA      -> R.string.home_row_cinema
    HomeRowId.PLATFORMS   -> R.string.home_row_platforms
    HomeRowId.FRIENDS     -> R.string.home_row_friends
    else                  -> null
}
