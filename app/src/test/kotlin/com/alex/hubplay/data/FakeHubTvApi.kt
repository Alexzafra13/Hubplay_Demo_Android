package com.alex.hubplay.data

import com.alex.hubplay.data.api.HubTvApi
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.dto.HubTvChannelDto
import com.alex.hubplay.data.api.dto.HubTvChannelsResponse
import com.alex.hubplay.data.api.dto.HubTvGuideResponse
import com.alex.hubplay.data.api.dto.HubTvNowDto
import com.alex.hubplay.data.api.dto.HubTvNowResponse
import com.alex.hubplay.data.api.dto.HubTvPremiereDto
import com.alex.hubplay.data.api.dto.HubTvPremieresResponse
import com.alex.hubplay.data.api.dto.HubTvSlotDto
import com.alex.hubplay.data.api.dto.HubTvTrailerDto
import java.lang.reflect.Proxy

/** `HubTvApi` en memoria: [nows] se responde en orden (el último se repite). */
internal class FakeHubTvApi(
    private val channels: List<HubTvChannelDto>? = emptyList(),
    private val guide:    Map<String, List<HubTvSlotDto>> = emptyMap(),
    private val nows:     List<HubTvNowDto?> = emptyList(),
    private val premieres: List<HubTvPremiereDto>? = emptyList(),
) : HubTvApi {
    val asked = mutableListOf<String>()

    override suspend fun channels() = HubTvChannelsResponse(channels ?: error("404"))
    override suspend fun now(channelId: String): HubTvNowResponse {
        asked += channelId
        return HubTvNowResponse(nows[(asked.size - 1).coerceAtMost(nows.lastIndex)] ?: error("502"))
    }
    override suspend fun guide(channelId: String, from: String, to: String) =
        HubTvGuideResponse(guide[channelId] ?: error("500"))
    override suspend fun premieres(channelId: String, lang: String) =
        HubTvPremieresResponse(premieres ?: error("500"))
}

/** `HubplayApi` que solo responde a lo que diga [answer] (método, argumentos). */
internal fun fakeHubplayApi(answer: (String, List<Any?>) -> Any?): HubplayApi =
    Proxy.newProxyInstance(HubplayApi::class.java.classLoader, arrayOf(HubplayApi::class.java)) { _, method, args ->
        answer(method.name, args.orEmpty().dropLast(1))
    } as HubplayApi

internal fun movie(id: String, start: String, end: String) = HubTvSlotDto(
    start = start, end = end, kind = "movie", itemId = id, title = "Película $id",
    posterUrl = "/api/v1/images/p-$id", backdropUrl = "/api/v1/images/b-$id",
)

internal fun gap(start: String, end: String) = HubTvSlotDto(start = start, end = end, kind = "filler")

internal fun premiere(title: String, site: String = "YouTube") =
    HubTvPremiereDto(title = title, releaseDate = "2026-12-25", trailer = HubTvTrailerDto(site, "key-$title"))
