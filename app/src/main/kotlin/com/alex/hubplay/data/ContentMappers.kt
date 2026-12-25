package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.CollectionListEntryDto
import com.alex.hubplay.data.api.dto.ContinueWatchingEntryDto
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.ItemRecommendationDto
import com.alex.hubplay.data.api.dto.ItemSummaryDto
import com.alex.hubplay.data.api.dto.LiveNowChannelDto
import com.alex.hubplay.data.api.dto.NextUpItemDto
import com.alex.hubplay.data.api.dto.PersonFilmographyEntryDto
import com.alex.hubplay.data.api.dto.PersonRefDto
import com.alex.hubplay.data.api.dto.UserDataDto
import java.time.OffsetDateTime

// De lo que manda el servidor a [Content], con las imágenes ya absolutas
// ([server] = URL emparejada, sin `/` final).

/** Por dónde va el usuario en un item. */
private class Watch(data: UserDataDto?, durationTicks: Long?) {
    val watched     = data?.played == true
    val favorite    = data?.isFavorite == true
    val durationSec = durationTicks?.let(::ticksToSeconds) ?: 0L

    /** Visto = se vuelve a empezar: el servidor conserva la posición de los créditos. */
    val resumeSec = if (watched) 0L else data?.progress?.positionTicks?.let(::ticksToSeconds) ?: 0L
    val pct       = if (durationSec > 0) (resumeSec.toFloat() / durationSec).coerceIn(0f, 1f) else 0f
}

// ─── Ficha (`/items/{id}`) ───────────────────────────────────────────────────

internal fun ItemDetailDto.toContent(server: String): Content {
    val watch = Watch(userData, durationTicks)
    return when (MediaKind.from(type)) {
        MediaKind.Movie   -> toMovie(server, watch)
        MediaKind.Series  -> toSeries(server, watch)
        MediaKind.Episode -> toEpisode(server, watch)
        MediaKind.Season  -> Content.Season(
            id          = id,
            title       = title.orEmpty(),
            subtitle    = tagline,
            posterUrl   = absolutize(posterUrl, server),
            backdropUrl = absolutize(backdropUrl, server, IMG_W_BACKDROP),
            logoUrl     = absolutize(logoUrl, server),
            overview    = overview,
            genres      = genres,
            rating      = communityRating,
            year        = year,
        )
        else              -> Content.Unknown(
            id          = id,
            title       = title.orEmpty(),
            subtitle    = tagline,
            posterUrl   = absolutize(posterUrl, server),
            backdropUrl = absolutize(backdropUrl, server, IMG_W_BACKDROP),
            logoUrl     = absolutize(logoUrl, server),
            overview    = overview,
            genres      = genres,
            rating      = communityRating,
            year        = year,
        )
    }
}

private fun ItemDetailDto.toMovie(server: String, watch: Watch) = Content.Movie(
    id                = id,
    title             = title.orEmpty(),
    subtitle          = tagline,
    posterUrl         = absolutize(posterUrl, server),
    backdropUrl       = absolutize(backdropUrl, server, IMG_W_BACKDROP),
    logoUrl           = absolutize(logoUrl ?: studioLogoUrl, server),
    overview          = overview,
    genres            = genres,
    rating            = communityRating,
    year              = year,
    progressPct       = watch.pct,
    resumePosSec      = watch.resumeSec,
    durationSec       = watch.durationSec,
    trailerKey        = trailer?.key,
    trailerSite       = trailer?.site,
    isFavorite        = watch.favorite,
    watched           = watch.watched,
    collectionId      = collection?.id,
    collectionName    = collection?.name,
    studioName        = studio,
    studioSlug        = studioSlug,
    people            = people.map { it.toPerson(server) },
    mediaBadges       = mediaBadges(mediaStreams),
    audioLanguages    = streamLanguages(mediaStreams, "audio"),
    subtitleLanguages = streamLanguages(mediaStreams, "subtitle"),
)

private fun ItemDetailDto.toSeries(server: String, watch: Watch) = Content.Series(
    id          = id,
    title       = title.orEmpty(),
    subtitle    = tagline,
    posterUrl   = absolutize(posterUrl, server),
    backdropUrl = absolutize(backdropUrl, server, IMG_W_BACKDROP),
    logoUrl     = absolutize(logoUrl ?: studioLogoUrl, server),
    overview    = overview,
    genres      = genres,
    rating      = communityRating,
    year        = year,
    trailerKey  = trailer?.key,
    trailerSite = trailer?.site,
    isFavorite  = watch.favorite,
    watched     = watch.watched,
    studioName  = studio,
    studioSlug  = studioSlug,
    people      = people.map { it.toPerson(server) },
)

private fun ItemDetailDto.toEpisode(server: String, watch: Watch) = Content.Episode(
    id           = id,
    title        = title.orEmpty(),
    subtitle     = tagline,
    posterUrl    = absolutize(posterUrl, server),
    backdropUrl  = absolutize(backdropUrl, server, IMG_W_BACKDROP),
    logoUrl      = absolutize(logoUrl, server),
    overview     = overview,
    genres       = genres,
    rating       = communityRating,
    year         = year,
    progressPct  = watch.pct,
    resumePosSec = watch.resumeSec,
    durationSec  = watch.durationSec,
    isFavorite   = watch.favorite,
    watched      = watch.watched,
    people       = people.map { it.toPerson(server) },
)

// ─── Listados, rails y búsqueda ──────────────────────────────────────────────

internal fun ItemSummaryDto.toContent(server: String): Content {
    val watch = Watch(userData, durationTicks)
    return when (MediaKind.from(type)) {
        MediaKind.Movie   -> Content.Movie(
            id           = id,
            title        = title.orEmpty(),
            subtitle     = year?.toString(),
            posterUrl    = absolutize(posterUrl, server),
            backdropUrl  = backdrop(server),
            logoUrl      = absolutize(logoUrl, server),
            overview     = overview,
            genres       = genres,
            rating       = communityRating,
            year         = year,
            progressPct  = watch.pct,
            resumePosSec = watch.resumeSec,
            durationSec  = watch.durationSec,
            isFavorite   = watch.favorite,
            watched      = watch.watched,
        )
        MediaKind.Series  -> Content.Series(
            id          = id,
            title       = title.orEmpty(),
            subtitle    = year?.toString(),
            posterUrl   = absolutize(posterUrl, server),
            backdropUrl = backdrop(server),
            logoUrl     = absolutize(logoUrl, server),
            overview    = overview,
            genres      = genres,
            rating      = communityRating,
            year        = year,
            isFavorite  = watch.favorite,
        )
        MediaKind.Season  -> toSeason(server)
        MediaKind.Episode -> toEpisode(server, watch)
        else              -> Content.Unknown(
            id          = id,
            title       = title.orEmpty(),
            subtitle    = year?.toString(),
            posterUrl   = absolutize(posterUrl, server),
            backdropUrl = backdrop(server),
            logoUrl     = absolutize(logoUrl, server),
            overview    = overview,
            genres      = genres,
            rating      = communityRating,
            year        = year,
        )
    }
}

private fun ItemSummaryDto.backdrop(server: String): String? =
    absolutize(backdropUrl ?: posterUrl, server, IMG_W_BACKDROP)

private fun ItemSummaryDto.toSeason(server: String) = Content.Season(
    id           = id,
    title        = title.orEmpty(),
    subtitle     = seasonNumber?.let { "Temporada $it" } ?: year?.toString(),
    posterUrl    = absolutize(posterUrl, server),
    backdropUrl  = backdrop(server),
    logoUrl      = absolutize(logoUrl, server),
    overview     = overview,
    genres       = genres,
    rating       = communityRating,
    year         = year,
    parentId     = parentId,
    seasonNumber = seasonNumber,
)

private fun ItemSummaryDto.toEpisode(server: String, watch: Watch) = Content.Episode(
    id            = id,
    title         = title.orEmpty(),
    // En los hijos de una temporada dice más "S2 · E4" que el año de la serie.
    subtitle      = episodeNumber?.let { e -> listOfNotNull(seasonNumber?.let { "S$it" }, "E$e").joinToString(" · ") }
        ?: year?.toString(),
    posterUrl     = absolutize(posterUrl, server),
    backdropUrl   = backdrop(server),
    logoUrl       = absolutize(logoUrl, server),
    overview      = overview,
    genres        = genres,
    rating        = communityRating,
    year          = year,
    progressPct   = watch.pct,
    resumePosSec  = watch.resumeSec,
    durationSec   = watch.durationSec,
    parentId      = parentId,
    seasonNumber  = seasonNumber,
    episodeNumber = episodeNumber,
    isFavorite    = watch.favorite,
    watched       = watch.watched,
)

/**
 * Continue-watching only ever contains movies and episodes — the
 * server filters out anything else before publishing this rail.
 * Returns `null` for the rare malformed entry (unknown type) so
 * the caller can `mapNotNull` and skip it without a runtime cast.
 */
internal fun ContinueWatchingEntryDto.toResumable(server: String): Content.Resumable? {
    val resumeSec = positionTicks?.let { ticksToSeconds(it) } ?: 0L
    val totalSec  = durationTicks?.let { ticksToSeconds(it) } ?: 0L
    val progress  = userData?.progress?.percentage?.let { it / PERCENT }
        ?: if (totalSec > 0) (resumeSec.toFloat() / totalSec).coerceIn(0f, 1f) else 0f

    return when (MediaKind.from(type)) {
        MediaKind.Movie -> Content.Movie(
            id           = id,
            title        = title.orEmpty(),
            posterUrl    = absolutize(posterUrl, server),
            backdropUrl  = absolutize(thumbUrl ?: backdropUrl ?: posterUrl, server, IMG_W_BACKDROP),
            logoUrl      = absolutize(logoUrl, server),
            year         = year,
            progressPct  = progress,
            resumePosSec = resumeSec,
            durationSec  = totalSec,
            lastPlayedAt = epochMillis(lastPlayedAt),
        )
        MediaKind.Episode -> Content.Episode(
            id            = id,
            // En Inicio manda la serie; el episodio va en el subtítulo.
            title         = seriesTitle?.ifBlank { null } ?: title.orEmpty(),
            subtitle      = episodeSubtitle(seasonIndex, episodeIndex, title),
            posterUrl     = absolutize(posterUrl, server),
            backdropUrl   = absolutize(thumbUrl ?: backdropUrl ?: posterUrl, server, IMG_W_BACKDROP),
            logoUrl       = absolutize(episodeLogoPath(), server),
            year          = seriesYear,
            progressPct   = progress,
            resumePosSec  = resumeSec,
            durationSec   = totalSec,
            seriesId      = seriesId,
            parentId      = parentId,
            seasonNumber  = seasonIndex,
            episodeNumber = episodeIndex,
            lastPlayedAt  = epochMillis(lastPlayedAt),
        )
        else -> null
    }
}

/** "S2 · E4 · La llave": lo que haya de las dos partes (la tarjeta quita el código y lo pinta aparte). */
private fun episodeSubtitle(season: Int?, episode: Int?, name: String?): String? = listOfNotNull(
    if (season != null && episode != null) "S$season · E$episode" else null,
    name?.ifBlank { null },
).joinToString(" · ").ifEmpty { null }

/** Logo del episodio o, lo normal, el de su serie (hero de Inicio). */
private fun ContinueWatchingEntryDto.episodeLogoPath(): String? = logoUrl ?: seriesLogoUrl

/**
 * /me/next-up entries are sparse — no overview, no images — but they
 * carry the episode id + series_id we need to play and to match in
 * the resume resolver. SeriesScreen tops up the missing fields via
 * children when it needs to render rich episode cards.
 */
internal fun NextUpItemDto.toEpisode(server: String): Content.Episode {
    // Card 16:9 y fondo del hero: fotograma del episodio; si no hay,
    // el fondo de la serie (mismo criterio que Seguir viendo).
    val still = backdropUrl ?: posterUrl
    return Content.Episode(
        id            = id,
        title         = seriesTitle.orEmpty(),
        subtitle      = episodeSubtitle(seasonNumber, episodeNumber, episodeTitle),
        posterUrl     = absolutize(posterUrl ?: seriesPosterUrl, server),
        backdropUrl   = absolutize(still ?: seriesBackdropUrl, server, IMG_W_BACKDROP),
        logoUrl       = absolutize(seriesLogoUrl, server),
        seriesId      = seriesId,
        seasonNumber  = seasonNumber,
        episodeNumber = episodeNumber,
        durationSec   = durationTicks?.let(::ticksToSeconds) ?: 0L,
        lastPlayedAt  = epochMillis(lastPlayedAt),
    )
}

internal fun LiveNowChannelDto.toContent(server: String): Content.LiveChannel {
    val absoluteLogo = absolutize(channelLogo, server)
    return Content.LiveChannel(
        id           = channelId,
        title        = cleanChannelName(channelName.orEmpty()),
        subtitle     = programTitle,
        posterUrl    = absoluteLogo,
        backdropUrl  = absoluteLogo,
        logoUrl      = absoluteLogo,
        overview     = programTitle,
        logoInitials = logoInitials,
        logoBg       = logoBg,
        logoFg       = logoFg,
    )
}

/**
 * Un título de los add-ons en Inicio. Si lo tienes en tu biblioteca es el
 * tuyo (misma ficha, mismo tráiler); si no, [Content.Online].
 */
internal fun OnlineTitle.toHomeContent(): Content = when {
    localId == null -> Content.Online(
        id          = key,
        title       = title,
        posterUrl   = posterUrl,
        backdropUrl = backdropUrl,
        overview    = overview,
        rating      = rating,
        year        = year,
        onlineType  = type,
        onlineId    = id,
    )
    isSeries -> Content.Series(
        id          = localId,
        title       = title,
        posterUrl   = posterUrl,
        backdropUrl = backdropUrl,
        overview    = overview,
        rating      = rating,
        year        = year,
    )
    else -> Content.Movie(
        id          = localId,
        title       = title,
        posterUrl   = posterUrl,
        backdropUrl = backdropUrl,
        overview    = overview,
        rating      = rating,
        year        = year,
    )
}

/** Lo online a medias, en la fila Seguir viendo de Inicio. */
internal fun OnlineProgress.toHomeContent() = Content.Online(
    id          = "continue:$type:$titleId",
    title       = title,
    subtitle    = episodeLabel,
    posterUrl   = posterUrl,
    backdropUrl = backdropUrl,
    onlineType  = type,
    onlineId    = titleId,
    progress    = this,
)

/**
 * Recommendation → [Content.Movie], or null for candidates the user
 * doesn't own (no `local_id` to navigate to). `poster_url` is usually
 * an absolute TMDb URL; absolutize() leaves those untouched.
 */
internal fun ItemRecommendationDto.toContent(server: String): Content.Movie? {
    val id = localId
    if (!inLibrary || id == null) return null
    val poster = absolutize(posterUrl, server)
    return Content.Movie(
        id          = id,
        title       = title.orEmpty(),
        subtitle    = year?.toString(),
        posterUrl   = poster,
        backdropUrl = poster,
        overview    = overview,
        rating      = rating,
        year        = year,
    )
}

internal fun PersonRefDto.toPerson(server: String): Person = Person(
    id        = id,
    name      = name,
    role      = role,
    character = character,
    imageUrl  = absolutize(imageUrl, server),
)

/**
 * Filmography entries from /people/{id} → [Content]. They carry only
 * id + type + title + year + poster, so the resulting variants are
 * sparse — enough for a poster grid that taps through to the real
 * Detail / Series screen (which then loads the full item).
 */
internal fun PersonFilmographyEntryDto.toContent(server: String): Content {
    val poster = absolutize(posterUrl, server)
    val sub = year?.toString()
    return when (MediaKind.from(type)) {
        MediaKind.Series -> Content.Series(
            id = itemId, title = title.orEmpty(), subtitle = sub,
            posterUrl = poster, backdropUrl = poster, year = year,
        )
        MediaKind.Episode -> Content.Episode(
            id = itemId, title = title.orEmpty(), subtitle = sub,
            posterUrl = poster, backdropUrl = poster, year = year,
        )
        MediaKind.Season -> Content.Season(
            id = itemId, title = title.orEmpty(), subtitle = sub,
            posterUrl = poster, backdropUrl = poster, year = year,
        )
        MediaKind.Movie -> Content.Movie(
            id = itemId, title = title.orEmpty(), subtitle = sub,
            posterUrl = poster, backdropUrl = poster, year = year,
        )
        else -> Content.Unknown(
            id = itemId, title = title.orEmpty(), subtitle = sub,
            posterUrl = poster, backdropUrl = poster, year = year,
        )
    }
}

internal fun CollectionListEntryDto.toDomain(server: String) = CollectionSummary(
    id          = id,
    name        = name,
    itemCount   = itemCount,
    posterUrl   = absolutize(posterUrl, server),
    backdropUrl = absolutize(backdropUrl, server, IMG_W_BACKDROP),
)

private const val PERCENT = 100f

/** .NET ticks → seconds. 10_000_000 ticks per second (100ns each). */
private fun ticksToSeconds(ticks: Long): Long = ticks / TICKS_PER_SECOND

/** Fecha del servidor (RFC 3339) en epoch ms; 0 si falta o no se entiende. */
internal fun epochMillis(date: String?): Long =
    date?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() } ?: 0L
