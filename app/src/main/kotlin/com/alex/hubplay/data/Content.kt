package com.alex.hubplay.data

import androidx.compose.runtime.Immutable

/**
 * Sealed domain type for any catalog item displayed in the UI: movies,
 * series, seasons, episodes, live channels. Replaces the old MediaItem
 * god-class (27 nullable fields) so each variant only carries the
 * fields that actually make sense for it.
 *
 * Common fields live on this interface so polymorphic consumers (rails,
 * grid cards, hero) keep working without `when` blocks. Variant-specific
 * fields (trailer pair, episode hierarchy, channel avatar) live on each
 * data class and require either pattern matching with `when (item)` or
 * a smart cast (`as? Content.Resumable`, `as? Content.Episode`, …).
 *
 * Forward-compat: unknown server-side `type` values become
 * [Content.Unknown] — the repo doesn't drop them silently so a future
 * `type=podcast` would surface (without crashing) until we add a real
 * variant for it.
 */
@Immutable
sealed interface Content {
    val id:          String
    val kind:        MediaKind
    val title:       String
    val subtitle:    String?
    val posterUrl:   String?
    val backdropUrl: String?
    val logoUrl:     String?
    val overview:    String?
    val genres:      List<String>
    val rating:      Float?
    val year:        Int?

    /**
     * Variants whose UI shows a playback progress bar or resume button:
     * movies and episodes. Series / seasons / channels never do. This
     * intermediate interface lets generic consumers (MediaCard, HeroInfo)
     * read progress info via one smart cast instead of branching on
     * every concrete subtype.
     */
    sealed interface Resumable : Content {
        val progressPct:  Float
        val resumePosSec: Long
        val durationSec:  Long

        /** Última vez que se vio (epoch ms; 0 = no se sabe): ordena Seguir viendo. */
        val lastPlayedAt: Long
    }

    @Immutable
    data class Movie(
        override val id:           String,
        override val title:        String,
        override val subtitle:     String?      = null,
        override val posterUrl:    String?      = null,
        override val backdropUrl:  String?      = null,
        override val logoUrl:      String?      = null,
        override val overview:     String?      = null,
        override val genres:       List<String> = emptyList(),
        override val rating:       Float?       = null,
        override val year:         Int?         = null,
        override val progressPct:  Float        = 0f,
        override val resumePosSec: Long         = 0L,
        override val durationSec:  Long         = 0L,
        override val lastPlayedAt: Long         = 0L,
        val trailerKey:            String?      = null,
        val trailerSite:           String?      = null,
        val isFavorite:            Boolean      = false,
        val watched:               Boolean      = false,
        val collectionId:          String?      = null,
        val collectionName:        String?      = null,
        val studioName:            String?      = null,
        val studioSlug:            String?      = null,
        val people:                List<Person> = emptyList(),
        /** Insignias técnicas del fichero ("4K", "5.1", "Dolby", "CC"), ver [mediaBadges]. */
        val mediaBadges:           List<String> = emptyList(),
        /** Idiomas de las pistas de audio y de subtítulos (tags tal cual: "spa", "en"…), sin repetir. */
        val audioLanguages:        List<String> = emptyList(),
        val subtitleLanguages:     List<String> = emptyList(),
    ) : Resumable {
        override val kind: MediaKind get() = MediaKind.Movie
    }

    @Immutable
    data class Series(
        override val id:          String,
        override val title:       String,
        override val subtitle:    String?      = null,
        override val posterUrl:   String?      = null,
        override val backdropUrl: String?      = null,
        override val logoUrl:     String?      = null,
        override val overview:    String?      = null,
        override val genres:      List<String> = emptyList(),
        override val rating:      Float?       = null,
        override val year:        Int?         = null,
        val trailerKey:           String?      = null,
        val trailerSite:          String?      = null,
        val isFavorite:           Boolean      = false,
        val watched:              Boolean      = false,
        val studioName:           String?      = null,
        val studioSlug:           String?      = null,
        val people:               List<Person> = emptyList(),
    ) : Content {
        override val kind: MediaKind get() = MediaKind.Series
    }

    @Immutable
    data class Season(
        override val id:          String,
        override val title:       String,
        override val subtitle:    String?      = null,
        override val posterUrl:   String?      = null,
        override val backdropUrl: String?      = null,
        override val logoUrl:     String?      = null,
        override val overview:    String?      = null,
        override val genres:      List<String> = emptyList(),
        override val rating:      Float?       = null,
        override val year:        Int?         = null,
        val parentId:             String?      = null,
        val seasonNumber:         Int?         = null,
    ) : Content {
        override val kind: MediaKind get() = MediaKind.Season
    }

    @Immutable
    data class Episode(
        override val id:           String,
        override val title:        String,
        override val subtitle:     String?      = null,
        override val posterUrl:    String?      = null,
        override val backdropUrl:  String?      = null,
        override val logoUrl:      String?      = null,
        override val overview:     String?      = null,
        override val genres:       List<String> = emptyList(),
        override val rating:       Float?       = null,
        override val year:         Int?         = null,
        override val progressPct:  Float        = 0f,
        override val resumePosSec: Long         = 0L,
        override val durationSec:  Long         = 0L,
        override val lastPlayedAt: Long         = 0L,
        val seriesId:              String?      = null,
        val parentId:              String?      = null,
        val seasonNumber:          Int?         = null,
        val episodeNumber:         Int?         = null,
        val isFavorite:            Boolean      = false,
        val watched:               Boolean      = false,
        val people:                List<Person> = emptyList(),
    ) : Resumable {
        override val kind: MediaKind get() = MediaKind.Episode
    }

    @Immutable
    data class LiveChannel(
        override val id:          String,
        override val title:       String,
        override val subtitle:    String?      = null,
        override val posterUrl:   String?      = null,
        override val backdropUrl: String?      = null,
        override val logoUrl:     String?      = null,
        override val overview:    String?      = null,
        override val genres:      List<String> = emptyList(),
        override val rating:      Float?       = null,
        override val year:        Int?         = null,
        val logoInitials:         String?      = null,
        val logoBg:               String?      = null,
        val logoFg:               String?      = null,
    ) : Content {
        override val kind: MediaKind get() = MediaKind.LiveChannel
    }

    /**
     * Película o serie que comparte un servidor amigo (federación). Vive en
     * SU catálogo: el [id] es el del amigo y todo se pide por
     * `/me/peers/{peerId}/…`. Solo trae lo que el amigo comparte (título,
     * año, sinopsis, póster); el póster hace también de fondo. El progreso
     * es el nuestro, guardado en nuestro servidor.
     */
    @Immutable
    data class Shared(
        override val id:           String,
        override val title:        String,
        override val subtitle:     String?      = null,
        override val posterUrl:    String?      = null,
        override val backdropUrl:  String?      = null,
        override val logoUrl:      String?      = null,
        override val overview:     String?      = null,
        override val genres:       List<String> = emptyList(),
        override val rating:       Float?       = null,
        override val year:         Int?         = null,
        override val progressPct:  Float        = 0f,
        override val resumePosSec: Long         = 0L,
        override val durationSec:  Long         = 0L,
        override val lastPlayedAt: Long         = 0L,
        val peerId:                String,
        val peerName:              String,
        val libraryId:             String?      = null,
        /** Movie, Series, Season o Episode en el servidor del amigo. */
        val remoteKind:            MediaKind    = MediaKind.Movie,
        /** Temporadas y episodios (hijos de una serie de un amigo). */
        val seasonNumber:          Int?         = null,
        val episodeNumber:         Int?         = null,
        /** Serie a la que pertenece (temporadas y episodios). */
        val seriesId:              String?      = null,
        val seriesTitle:           String?      = null,
    ) : Resumable {
        override val kind: MediaKind get() = MediaKind.Shared

        /** Una serie o una temporada se abren (episodios); lo demás se reproduce. */
        val isPlayable: Boolean get() = remoteKind != MediaKind.Series && remoteKind != MediaKind.Season

        /** Clave única entre amigos (dos servidores podrían repetir id). */
        val key: String get() = "$peerId:$id"
    }

    /**
     * Título de los add-ons que no tienes en tu biblioteca, en Inicio: se
     * abre en la ficha online. Con [progress] es uno a medias y OK lo reanuda.
     */
    @Immutable
    data class Online(
        override val id:           String,
        override val title:        String,
        override val subtitle:     String?      = null,
        override val posterUrl:    String?      = null,
        override val backdropUrl:  String?      = null,
        override val logoUrl:      String?      = null,
        override val overview:     String?      = null,
        override val genres:       List<String> = emptyList(),
        override val rating:       Float?       = null,
        override val year:         Int?         = null,
        /** movie | series, e id para `/addons/meta`. */
        val onlineType:            String,
        val onlineId:              String,
        val progress:              OnlineProgress? = null,
    ) : Resumable {
        override val kind:         MediaKind get() = MediaKind.Online
        override val progressPct:  Float     get() = progress?.progressPct ?: 0f
        override val resumePosSec: Long      get() = progress?.positionSec ?: 0L
        override val durationSec:  Long      get() = progress?.durationSec ?: 0L
        override val lastPlayedAt: Long      get() = progress?.updatedAt ?: 0L
    }

    /**
     * Saga de TMDb (Star Wars, MCU…) en la rejilla de Colecciones.
     * Abrirla lleva a su página (`/collections/{id}`); no se reproduce.
     */
    @Immutable
    data class Collection(
        override val id:          String,
        override val title:       String,
        override val subtitle:    String?      = null,
        override val posterUrl:   String?      = null,
        override val backdropUrl: String?      = null,
        override val logoUrl:     String?      = null,
        override val overview:    String?      = null,
        override val genres:      List<String> = emptyList(),
        override val rating:      Float?       = null,
        override val year:        Int?         = null,
    ) : Content {
        override val kind: MediaKind get() = MediaKind.Collection
    }

    /**
     * Fallback for `type` values the client doesn't recognise yet
     * (forward-compat with new server enums). Rails render them with
     * the common fields; deeper screens that depend on variant-specific
     * data should filter these out.
     */
    @Immutable
    data class Unknown(
        override val id:          String,
        override val title:       String,
        override val subtitle:    String?      = null,
        override val posterUrl:   String?      = null,
        override val backdropUrl: String?      = null,
        override val logoUrl:     String?      = null,
        override val overview:    String?      = null,
        override val genres:      List<String> = emptyList(),
        override val rating:      Float?       = null,
        override val year:        Int?         = null,
    ) : Content {
        override val kind: MediaKind get() = MediaKind.Unknown
    }
}

/**
 * Wire-level type discriminator that survives serialisation (nav args,
 * cache keys, server JSON). Useful when we have just a kind string and
 * no Content instance yet — e.g. on a deep link or a saved nav back stack.
 */
enum class MediaKind {
    /** [Shared] (item de un amigo), [Online] (add-ons) y [Collection] (saga) nunca salen de [from]. */
    Movie, Series, Season, Episode, LiveChannel, Shared, Online, Collection, Unknown;

    companion object {
        fun from(s: String?): MediaKind = when (s) {
            "movie"   -> Movie
            "series"  -> Series
            "season"  -> Season
            "episode" -> Episode
            else      -> Unknown
        }
    }

    /** El valor de `type` que usa el servidor (null en los que no tiene). */
    val wireName: String?
        get() = when (this) {
            Movie   -> "movie"
            Series  -> "series"
            Season  -> "season"
            Episode -> "episode"
            else    -> null
        }
}

/**
 * A cast or crew credit on an item. `role` is the lowercase server value
 * ("actor" / "director" / "writer"); `character` is set only for actors.
 * Carried on [Content.Movie] / [Content.Series] / [Content.Episode] so
 * the Detail screen can render a "Reparto y equipo" rail.
 */
@Immutable
data class Person(
    val id:        String,
    val name:      String,
    val role:      String? = null,
    val character: String? = null,
    val imageUrl:  String? = null,
)

/**
 * A person profile + their filmography. Filmography entries reuse
 * [Content] so the PersonDetail screen renders them with the same
 * MediaCard + navigation rules as every other grid.
 */
@Immutable
data class PersonDetail(
    val id:          String,
    val name:        String,
    val type:        String?       = null,
    val imageUrl:    String?       = null,
    val filmography: List<Content> = emptyList(),
)

/**
 * A studio / network profile + the items it produced. Items reuse
 * [Content] so the StudioDetail screen renders them with the same
 * MediaCard + navigation rules as every other grid.
 */
@Immutable
data class StudioDetail(
    val id:      String,
    val name:    String,
    val slug:    String?       = null,
    val logoUrl: String?       = null,
    val items:   List<Content> = emptyList(),
)
