package com.alex.hubplay.data

import com.alex.hubplay.data.api.OnlineApi
import com.alex.hubplay.data.api.dto.OnlineCandidateDto
import com.alex.hubplay.data.api.dto.OnlineContinueResponse
import com.alex.hubplay.data.api.dto.OnlineHomeDto
import com.alex.hubplay.data.api.dto.OnlineHomeResponse
import com.alex.hubplay.data.api.dto.OnlineListPageDto
import com.alex.hubplay.data.api.dto.OnlineListPageResponse
import com.alex.hubplay.data.api.dto.OnlineMetaDto
import com.alex.hubplay.data.api.dto.OnlineMetaResponse
import com.alex.hubplay.data.api.dto.OnlinePlayDto
import com.alex.hubplay.data.api.dto.OnlinePlayResponse
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineProgressResponse
import com.alex.hubplay.data.api.dto.OnlineSearchResponse
import com.alex.hubplay.data.api.dto.OnlineStreamsDto
import com.alex.hubplay.data.api.dto.OnlineStreamsResponse
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** [OnlineApi] en memoria: fuentes por `any_lang` y respuesta de `/addons/play` por clave. */
class FakeOnlineApi(
    var home: OnlineHomeDto? = null,
    var meta: OnlineMetaDto? = null,
    /** Fuentes con el filtro de idiomas (any_lang=null) y sin él (any_lang=1). */
    var streams: Map<Boolean, OnlineStreamsDto> = emptyMap(),
    /** Por clave: la respuesta de `/addons/play`, o el código de error (422 / 502). */
    var plays: Map<String, Any> = emptyMap(),
    /** Primera página de cada lista, por id de lista. */
    var lists: Map<String, List<OnlineTitleDto>> = emptyMap(),
    var continueWatching: List<OnlineProgressDto> = emptyList(),
) : OnlineApi {
    val playCalls = mutableListOf<PlayCall>()
    val stopped = mutableListOf<String>()
    val saved = mutableListOf<OnlineProgressDto>()
    val streamCalls = mutableListOf<Boolean>()

    data class PlayCall(val key: String, val start: Long?, val anyLang: Boolean, val why: String?, val audio: Int? = null)

    override suspend fun home(lang: String?) = OnlineHomeResponse(home)

    override suspend fun list(addon: String, type: String, id: String, skip: Int, limit: Int?, lang: String?) =
        OnlineListPageResponse(OnlineListPageDto(items = lists[id].orEmpty(), next = null))

    /** Los títulos de las filas que lo contienen. */
    override suspend fun search(query: String, lang: String?) =
        OnlineSearchResponse(
            home?.rails.orEmpty()
                .flatMap { it.items.orEmpty() }
                .filter { it.title.orEmpty().contains(query, ignoreCase = true) },
        )

    override suspend fun meta(type: String, id: String, lang: String?) = OnlineMetaResponse(meta)

    override suspend fun streams(type: String, id: String, anyLang: Int?): OnlineStreamsResponse {
        streamCalls += anyLang == 1
        return OnlineStreamsResponse(streams[anyLang == 1])
    }

    override suspend fun play(key: String, lang: String?, start: Long?, anyLang: Int?, why: String?, audio: Int?): OnlinePlayResponse {
        playCalls += PlayCall(key, start, anyLang == 1, why, audio)
        return when (val r = plays[key]) {
            is OnlinePlayDto -> OnlinePlayResponse(r)
            is String -> throw error(r)
            is IOException -> throw r
            else -> throw error("SOURCE_FAILED")
        }
    }

    override suspend fun stopHls(key: String) {
        stopped += key
    }

    override suspend fun continueWatching() = OnlineContinueResponse(continueWatching)

    override suspend fun progress(type: String, id: String) = OnlineProgressResponse(null)

    override suspend fun saveProgress(body: OnlineProgressDto) {
        saved += body
    }

    override suspend fun deleteProgress(type: String, id: String) = Unit

    private fun error(code: String): HttpException {
        val status = if (code == "SOURCE_FAILED") 502 else 422
        val body = """{"error":{"code":"$code","message":"esta fuente solo tiene: eng"}}"""
            .toResponseBody("application/json".toMediaType())
        return HttpException(Response.error<Any>(status, body))
    }

    companion object {
        fun candidate(key: String, vararg langs: String, binge: String? = null, torrent: Boolean = false) =
            OnlineCandidateDto(key = key, label = key, langs = langs.toList(), bingeGroup = binge, torrent = torrent)
    }
}
