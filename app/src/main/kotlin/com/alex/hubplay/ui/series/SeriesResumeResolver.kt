package com.alex.hubplay.ui.series

import com.alex.hubplay.data.Content

/**
 * Qué episodio pone Reproducir en una serie. Mismo criterio que la web
 * (`web/src/hooks/useSeriesResumeTarget.ts`):
 *
 *   1. RESUME  — uno a medias (Continuar viendo; el servidor ya quita los vistos).
 *   2. NEXT_UP — el siguiente al último visto.
 *   3. START   — sin empezar (o vista entera): el primero de la primera temporada.
 *   4. NONE    — la serie aún no tiene episodios.
 */
enum class SeriesResumeMode { RESUME, NEXT_UP, START, NONE }

data class SeriesResumeTarget(
    val mode:         SeriesResumeMode,
    val episodeId:    String?,
    val resumeSec:    Long,
    /** Texto del botón ("Seguir T2·E4", "Ver T1·E1"). Null si [mode] es NONE. */
    val playLabel:    String?,
    /** Temporada del episodio: la que abre la ficha. */
    val seasonNumber: Int? = null,
)

object SeriesResumeResolver {

    fun resolve(
        seriesId:            String,
        continueWatching:    List<Content.Resumable>,
        nextUp:              List<Content.Episode>,
        /** Los de la temporada que se abre sin nada empezado. */
        firstSeasonEpisodes: List<Content>,
    ): SeriesResumeTarget = current(seriesId, continueWatching, nextUp) ?: start(firstSeasonEpisodes)

    /** Por dónde vas; null = sin empezar. */
    fun current(
        seriesId:         String,
        continueWatching: List<Content.Resumable>,
        nextUp:           List<Content.Episode>,
    ): SeriesResumeTarget? {
        val inProgress = continueWatching.filterIsInstance<Content.Episode>().firstOrNull { it.seriesId == seriesId }
        if (inProgress != null) {
            return target(SeriesResumeMode.RESUME, inProgress, "Seguir", resumeSec = inProgress.resumePosSec)
        }
        return nextUp.firstOrNull { it.seriesId == seriesId }?.let { target(SeriesResumeMode.NEXT_UP, it, "Ver") }
    }

    /** Desde el principio. */
    fun start(firstSeasonEpisodes: List<Content>): SeriesResumeTarget = firstSeasonEpisodes
        .filterIsInstance<Content.Episode>()
        .minByOrNull { it.episodeNumber ?: Int.MAX_VALUE }
        ?.let { target(SeriesResumeMode.START, it, "Ver") }
        ?: SeriesResumeTarget(SeriesResumeMode.NONE, null, 0L, null)

    private fun target(mode: SeriesResumeMode, episode: Content.Episode, verb: String, resumeSec: Long = 0L) =
        SeriesResumeTarget(
            mode         = mode,
            episodeId    = episode.id,
            resumeSec    = resumeSec,
            playLabel    = "$verb ${epLabel(episode)}".trim(),
            seasonNumber = episode.seasonNumber,
        )

    private fun epLabel(item: Content.Episode): String {
        val s = item.seasonNumber
        val e = item.episodeNumber
        return when {
            s != null && e != null -> "T$s·E$e"
            e != null              -> "E$e"
            else                   -> ""
        }
    }
}
