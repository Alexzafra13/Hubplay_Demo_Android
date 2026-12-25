package com.alex.hubplay.data.api.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ─── Online: add-ons Stremio del servidor (Descubrir, fichas, fuentes) ──────
//
// Forma verificada contra `internal/api/handlers/online/{online,play,progress}.go`
// y `internal/addons/{lists,streams,ratelimit,health}.go` del backend
// (2026-12-20). Las imágenes llegan como rutas de NUESTRO servidor
// (`/api/v1/addons/image/{key}`), nunca la URL del add-on.

/** Un título de un catálogo online (Inicio, listas, búsqueda, relacionadas). */
@JsonClass(generateAdapter = true)
data class OnlineTitleDto(
    val id:       String,
    val type:     String,
    val title:    String? = null,
    val year:     Int?    = null,
    val rating:   String? = null,
    val overview: String? = null,
    @Json(name = "poster_url")   val posterUrl:   String? = null,
    @Json(name = "backdrop_url") val backdropUrl: String? = null,
    /** "local" (lo tienes en tu biblioteca, ver [localId]) u "online". */
    val source:   String? = null,
    @Json(name = "local_id")     val localId:     String? = null,
    /** Solo tiene fuentes en otro idioma que los elegidos en el servidor. */
    @Json(name = "other_lang")   val otherLang:   Boolean = false,
)

@JsonClass(generateAdapter = true)
data class OnlineRailDto(
    /** trending | new | top. */
    val id:    String,
    val items: List<OnlineTitleDto>? = null,
)

/** Una lista de un add-on (o de TMDb: "Popular en Netflix"), sin títulos. */
@JsonClass(generateAdapter = true)
data class OnlineListDto(
    val addon: String,
    @Json(name = "addon_name") val addonName: String? = null,
    val type:  String,
    val id:    String,
    val name:  String? = null,
    val genres: List<String>? = null,
    val paged: Boolean = false,
    @Json(name = "default_hidden") val defaultHidden: Boolean = false,
    /** Nombre de la plataforma ("Netflix") en las listas de TMDb que son de una. */
    val platform: String? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineHomeDto(
    val rails:  List<OnlineRailDto>? = null,
    val lists:  List<OnlineListDto>? = null,
    val region: String? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineHomeResponse(val data: OnlineHomeDto? = null)

@JsonClass(generateAdapter = true)
data class OnlineListPageDto(
    val items: List<OnlineTitleDto>? = null,
    /** `skip` de la página siguiente; null si no hay más. */
    val next:  Int? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineListPageResponse(val data: OnlineListPageDto? = null)

@JsonClass(generateAdapter = true)
data class OnlineSearchResponse(val data: List<OnlineTitleDto>? = null)

@JsonClass(generateAdapter = true)
data class OnlineTrailerDto(val site: String? = null, val key: String? = null)

@JsonClass(generateAdapter = true)
data class OnlinePersonDto(
    val name:      String,
    val character: String? = null,
    @Json(name = "photo_url") val photoUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineEpisodeDto(
    /** "tt0903747:1:2": lo que se pide a `/addons/streams/series/{id}`. */
    val id:       String,
    val season:   Int = 0,
    val episode:  Int = 0,
    val title:    String? = null,
    val overview: String? = null,
    val released: String? = null,
    @Json(name = "thumb_url") val thumbUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineMetaDto(
    val title:    OnlineTitleDto,
    val trailer:  OnlineTrailerDto? = null,
    val people:   List<OnlinePersonDto>? = null,
    val related:  List<OnlineTitleDto>? = null,
    val genres:   List<String>? = null,
    val runtime:  String? = null,
    val cast:     List<String>? = null,
    val director: List<String>? = null,
    @Json(name = "logo_url") val logoUrl: String? = null,
    val episodes: List<OnlineEpisodeDto>? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineMetaResponse(val data: OnlineMetaDto? = null)

/** Una fuente; [key] es opaca (la URL real, que puede llevar claves, no sale del servidor). */
@JsonClass(generateAdapter = true)
data class OnlineCandidateDto(
    val key:   String,
    val addon: String? = null,
    val label: String? = null,
    /** Idiomas de audio que cita el texto (ISO 639-2; "mul" = varios). */
    val langs: List<String>? = null,
    val torrent: Boolean = false,
    @Json(name = "binge_group") val bingeGroup: String? = null,
    val size:    Long = 0L,
    val seeders: Int  = 0,
)

@JsonClass(generateAdapter = true)
data class OnlineLimitedDto(val addon: String, @Json(name = "retry_in") val retryIn: Int = 0)

@JsonClass(generateAdapter = true)
data class OnlineFailedDto(val addon: String, val reason: String? = null)

@JsonClass(generateAdapter = true)
data class OnlineStreamsDto(
    val candidates: List<OnlineCandidateDto>? = null,
    val limited:    List<OnlineLimitedDto>? = null,
    val found:      Int = 0,
    /** Las que no se ofrecen, por motivo (language, dead, torrents_off…). */
    val dropped:    Map<String, Int>? = null,
    val failed:     List<OnlineFailedDto>? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineStreamsResponse(val data: OnlineStreamsDto? = null)

@JsonClass(generateAdapter = true)
data class OnlineAudioTrackDto(
    val index:    Int,
    val language: String? = null,
    val title:    String? = null,
    val codec:    String? = null,
    val channels: Int = 0,
    val default:  Boolean = false,
)

/** Cómo reproducir una fuente: `direct` (proxy con rangos) o `hls`. */
@JsonClass(generateAdapter = true)
data class OnlinePlayDto(
    val mode: String,
    val url:  String,
    val audio: List<OnlineAudioTrackDto>? = null,
    @Json(name = "audio_index") val audioIndex: Int = 0,
    /** Duración del fichero (s); 0 = no se sabe. */
    val duration: Double = 0.0,
    /** Solo con remux: segundo del fichero en el que empieza el HLS. */
    val start:    Double = 0.0,
    /** La fuente no admite rangos: solo se salta dentro de lo convertido. */
    val sequential: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class OnlinePlayResponse(val data: OnlinePlayDto? = null)

/** `/me/online/progress` (PUT) y cada fila de `/me/online/continue`. */
@JsonClass(generateAdapter = true)
data class OnlineProgressDto(
    val type: String,
    @Json(name = "title_id")      val titleId:      String,
    @Json(name = "episode_id")    val episodeId:    String? = null,
    @Json(name = "episode_label") val episodeLabel: String? = null,
    val title: String = "",
    @Json(name = "poster_url")    val posterUrl:    String? = null,
    @Json(name = "backdrop_url")  val backdropUrl:  String? = null,
    val position: Double = 0.0,
    val duration: Double = 0.0,
    @Json(name = "binge_group")   val bingeGroup:   String? = null,
    @Json(name = "updated_at")    val updatedAt:    String? = null,
)

@JsonClass(generateAdapter = true)
data class OnlineContinueResponse(val data: List<OnlineProgressDto>? = null)

@JsonClass(generateAdapter = true)
data class OnlineProgressResponse(val data: OnlineProgressDto? = null)
