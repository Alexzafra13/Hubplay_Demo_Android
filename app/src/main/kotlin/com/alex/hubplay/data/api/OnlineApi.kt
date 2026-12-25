package com.alex.hubplay.data.api

import com.alex.hubplay.data.api.dto.OnlineContinueResponse
import com.alex.hubplay.data.api.dto.OnlineHomeResponse
import com.alex.hubplay.data.api.dto.OnlineListPageResponse
import com.alex.hubplay.data.api.dto.OnlineMetaResponse
import com.alex.hubplay.data.api.dto.OnlinePlayResponse
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineProgressResponse
import com.alex.hubplay.data.api.dto.OnlineSearchResponse
import com.alex.hubplay.data.api.dto.OnlineStreamsResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Lo que viene de los add-ons Stremio del servidor (Admin → Fuentes):
 * catálogos, fichas y fuentes. Los ids de la ruta pueden llevar `:`
 * ("tt0903747:1:2", "tmdb:123"); el servidor los decodifica.
 * `lang` es el idioma de la app (ISO 639-1): con él el servidor traduce
 * títulos y sinopsis con TMDb y elige la pista de audio.
 */
interface OnlineApi {

    /**
     * Filas trending/new/top con títulos, y las listas (sin títulos) de cada
     * fuente. `region`: país de las listas de TMDb (null = el del servidor).
     */
    @GET("home")
    suspend fun home(@Query("lang") lang: String?, @Query("region") region: String? = null): OnlineHomeResponse

    /** Una página de una lista de un add-on (o de TMDb). */
    @GET("addons/list")
    suspend fun list(
        @Query("addon") addon: String,
        @Query("type")  type:  String,
        @Query("id")    id:    String,
        @Query("skip")  skip:  Int = 0,
        @Query("limit") limit: Int? = null,
        @Query("lang")  lang:  String? = null,
        @Query("region") region: String? = null,
    ): OnlineListPageResponse

    /** Descubrir: lo que existe en los catálogos con ese texto. */
    @GET("addons/search")
    suspend fun search(@Query("q") query: String, @Query("lang") lang: String?): OnlineSearchResponse

    @GET("addons/meta/{type}/{id}")
    suspend fun meta(
        @Path("type") type: String,
        @Path("id")   id:   String,
        @Query("lang") lang: String?,
    ): OnlineMetaResponse

    /** Las fuentes del título o episodio; tarda segundos (pregunta a cada add-on). */
    @GET("addons/streams/{type}/{id}")
    suspend fun streams(
        @Path("type") type: String,
        @Path("id")   id:   String,
        @Query("any_lang") anyLang: Int? = null,
    ): OnlineStreamsResponse

    /**
     * Cómo reproducir una fuente. Un error (502 SOURCE_FAILED, 422
     * WRONG_LANGUAGE / NEEDS_TRANSCODE…) es la señal de pasar a la siguiente.
     * Un torrent puede tardar hasta ~50 s: va por un cliente con más espera.
     */
    @GET("addons/play/{key}")
    suspend fun play(
        @Path("key") key: String,
        @Query("lang") lang: String?,
        @Query("start") start: Long? = null,
        @Query("any_lang") anyLang: Int? = null,
        @Query("why") why: String? = null,
        @Query("audio") audio: Int? = null,
    ): OnlinePlayResponse

    /** Para la conversión (ffmpeg) de una sesión HLS al dejar de verla. */
    @DELETE("addons/hls/{key}")
    suspend fun stopHls(@Path("key") key: String)

    @GET("me/online/continue")
    suspend fun continueWatching(): OnlineContinueResponse

    @GET("me/online/progress/{type}/{id}")
    suspend fun progress(@Path("type") type: String, @Path("id") id: String): OnlineProgressResponse

    @PUT("me/online/progress")
    suspend fun saveProgress(@Body body: OnlineProgressDto)

    @DELETE("me/online/progress/{type}/{id}")
    suspend fun deleteProgress(@Path("type") type: String, @Path("id") id: String)
}
