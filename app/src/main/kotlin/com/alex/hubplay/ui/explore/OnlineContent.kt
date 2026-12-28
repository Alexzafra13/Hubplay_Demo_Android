package com.alex.hubplay.ui.explore

import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineProgressTarget
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.home.components.Tab

/**
 * Un título online con la forma de las tarjetas de la app ([Content]):
 * rails, rejillas y la ficha lo pintan como al catálogo propio. El id es
 * [OnlineTitle.key]; quien recibe el clic lo traduce de vuelta.
 * [badge]: "En tu biblioteca" / "Otro idioma", bajo el título.
 */
internal fun OnlineTitle.toContent(badge: String? = null): Content =
    if (isSeries) {
        Content.Series(
            id          = key,
            title       = title,
            subtitle    = badge,
            posterUrl   = posterUrl,
            backdropUrl = backdropUrl,
            overview    = overview,
            rating      = rating,
            year        = year,
        )
    } else {
        Content.Movie(
            id          = key,
            title       = title,
            subtitle    = badge,
            posterUrl   = posterUrl,
            backdropUrl = backdropUrl,
            overview    = overview,
            rating      = rating,
            year        = year,
        )
    }

/** "Seguir viendo" online como tarjeta con su barra de progreso. */
internal fun OnlineProgress.toContent(): Content.Movie = Content.Movie(
    id           = continueKey,
    title        = title,
    subtitle     = episodeLabel,
    posterUrl    = posterUrl,
    backdropUrl  = backdropUrl,
    progressPct  = progressPct,
    resumePosSec = positionSec,
    durationSec  = durationSec,
)

internal val OnlineProgress.continueKey: String get() = "continue:$type:$titleId"

/** Reanudar desde "Seguir viendo": la misma release primero (mismo idioma y calidad). */
internal fun OnlineProgress.playRequest(): OnlinePlayRequest = OnlinePlayRequest(
    type        = type,
    streamId    = playId,
    target      = OnlineProgressTarget(
        type         = type,
        titleId      = titleId,
        episodeId    = episodeId,
        episodeLabel = episodeLabel,
        title        = title,
        posterPath   = posterPath,
        backdropPath = backdropPath,
    ),
    resumeSec   = positionSec,
    subtitle    = episodeLabel,
    backdropUrl = backdropUrl ?: posterUrl,
    preferBinge = bingeGroup,
)

/** Lo que Explorar pide a la navegación. */
class ExploreActions(
    /** Un título: la ficha online, o la local si ya lo tienes. */
    val onOpenTitle:   (OnlineTitle) -> Unit,
    /** "Seguir viendo": reanuda directamente, como en Inicio. */
    val onResume:      (OnlineProgress) -> Unit,
    /** "Ver todo" de una lista. */
    val onOpenList:    (OnlineList) -> Unit,
    /** Buscar solo en lo online. */
    val onSearch:      () -> Unit,
    val onTabSelected: (Tab) -> Unit,
    val onSettings:    () -> Unit,
)
