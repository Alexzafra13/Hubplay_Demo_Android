package com.alex.hubplay.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind

/** Prefijo "S2 · E4" que el repositorio pone delante del nombre del episodio. */
private val RepoEpisodePrefix = Regex("""^S\d+ · E\d+(?: · )?""")

/**
 * Nombre del episodio sin el código: en Inicio el `title` de un episodio es
 * la serie y el nombre viaja en `subtitle` ("S3 · E1 · Fuego cruzado").
 */
internal fun episodeName(item: Content.Episode): String? =
    item.subtitle?.replace(RepoEpisodePrefix, "")?.trim()?.ifBlank { null }

/** "T3 · E1" en el idioma de la app, o null si faltan los números. */
@Composable
internal fun episodeCode(item: Content.Episode): String? = episodeCode(item.seasonNumber, item.episodeNumber)

@Composable
private fun episodeCode(season: Int?, episode: Int?): String? {
    if (season == null || episode == null) return null
    return stringResource(R.string.episode_code, season, episode)
}

/**
 * Episodio de un amigo en Inicio: como los propios, la tarjeta lleva la
 * serie de título y el código aparte. Null si no es un episodio con serie.
 */
internal val Content.Shared.sharedEpisodeSeries: String?
    get() = seriesTitle?.takeIf { remoteKind == MediaKind.Episode }

/** "T1 · E2" de un episodio de amigo con serie conocida. */
@Composable
internal fun sharedEpisodeCode(item: Content.Shared): String? =
    item.sharedEpisodeSeries?.let { episodeCode(item.seasonNumber, item.episodeNumber) }

/** "T1 · E2 · Piloto" de un episodio de amigo (el `title` es el del episodio). */
@Composable
internal fun sharedEpisodeLine(item: Content.Shared): String? {
    if (item.sharedEpisodeSeries == null) return null
    return listOfNotNull(sharedEpisodeCode(item), item.title.ifBlank { null }).joinToString(" · ").ifBlank { null }
}

/** Título de tarjeta y hero: la serie en episodios (propios ya lo traen así). */
internal val Content.displayTitle: String
    get() = (this as? Content.Shared)?.sharedEpisodeSeries ?: title

/** "T3 · E1 · Fuego cruzado" (lo que haya de las dos partes). */
@Composable
internal fun episodeLine(item: Content.Episode): String? =
    listOfNotNull(episodeCode(item), episodeName(item)).joinToString(" · ").ifBlank { null }

/** El código del episodio que va junto al título de la tarjeta, venga de donde venga. */
@Composable
internal fun cardCode(item: Content): String? = when (item) {
    is Content.Episode -> episodeCode(item)
    is Content.Shared  -> sharedEpisodeCode(item)
    is Content.Online  -> item.progress?.episodeLabel
    else               -> null
}
