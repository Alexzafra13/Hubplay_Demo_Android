package com.alex.hubplay.data

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Dice lo que sabe reproducir la tele en todo lo que el servidor decide con
 * ello. Va aquí y no en cada llamada porque las listas HLS las pide
 * ExoPlayer: sin la cabecera el servidor volvía a decidir como para un
 * navegador y convertía lo que `/info` había dicho que iba tal cual.
 */
class CapabilitiesInterceptor(
    private val header: String,
    private val value:  () -> String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        if (PATHS.none { it in path } || request.header(header) != null) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header(header, value()).build())
    }

    private companion object {
        val PATHS = listOf("/api/v1/stream/", "/api/v1/addons/play/", "/api/v1/addons/streams/")
    }
}
