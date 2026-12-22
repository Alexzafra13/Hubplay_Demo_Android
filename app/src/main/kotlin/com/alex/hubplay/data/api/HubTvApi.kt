package com.alex.hubplay.data.api

import com.alex.hubplay.data.api.dto.HubTvChannelsResponse
import com.alex.hubplay.data.api.dto.HubTvGuideResponse
import com.alex.hubplay.data.api.dto.HubTvNowResponse
import com.alex.hubplay.data.api.dto.HubTvPremieresResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** HubPlay TV: canales de televisión hechos con la biblioteca del servidor. */
interface HubTvApi {

    /** GET /api/v1/hubtv/channels — solo los encendidos. */
    @GET("hubtv/channels")
    suspend fun channels(): HubTvChannelsResponse

    /** GET /api/v1/hubtv/channels/{id}/now — qué echan y por qué segundo va. */
    @GET("hubtv/channels/{id}/now")
    suspend fun now(@Path("id") channelId: String): HubTvNowResponse

    /** GET /api/v1/hubtv/channels/{id}/guide — [from] y [to] en RFC 3339. */
    @GET("hubtv/channels/{id}/guide")
    suspend fun guide(
        @Path("id") channelId: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): HubTvGuideResponse

    /** GET /api/v1/hubtv/channels/{id}/premieres — con tráiler en [lang]. */
    @GET("hubtv/channels/{id}/premieres")
    suspend fun premieres(@Path("id") channelId: String, @Query("lang") lang: String): HubTvPremieresResponse
}
