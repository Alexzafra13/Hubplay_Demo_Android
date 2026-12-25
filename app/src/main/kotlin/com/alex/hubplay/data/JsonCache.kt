package com.alex.hubplay.data

import android.content.Context
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * Caché en disco de lo que contesta el servidor, para enseñar al momento lo
 * de la última vez mientras llega lo de ahora ([savedThenFresh]).
 *
 * El servidor no manda cabeceras de caché en sus listados, así que se las
 * pone [StoreJson]: se guarda todo lo de [CACHED_PATHS] pero ya caducado. Una
 * petición normal va SIEMPRE a la red (y renueva lo guardado); solo lee del
 * disco quien lo pide con [savedOnly].
 */
object JsonCache {
    private const val MAX_BYTES = 24L * 1024 * 1024
    private const val MAX_AGE_DAYS = 30

    /** De qué perfil es una respuesta: la misma ruta da cosas distintas a cada uno. */
    const val PROFILE_HEADER = "X-HubPlay-Profile"

    private const val API = "/api/v1/"

    /**
     * Solo lo que se enseña de lo guardado: Inicio, las rejillas y la lista
     * de canales. La ficha no: trae por dónde vas, y reanudar con la posición
     * de la última vez es peor que esperar a la de ahora.
     */
    private val CACHED_PATHS = setOf(
        "me/home/layout", "me/home/trending", "me/home/recommended", "me/home/because-you-watched", "me/home/live-now",
        "me/continue-watching", "me/next-up", "me/peers/recent", "me/peers/continue-watching",
        "items", "items/latest", "libraries", "collections", "favorites/channels",
        "hubtv/channels", "me/iptv/channels", "favorites/channels/ids", "me/channels/continue-watching",
    )

    private val storeExpired = CacheControl.Builder().maxAge(0, TimeUnit.SECONDS).build().toString()

    private val fromDisk = CacheControl.Builder()
        .onlyIfCached()
        .maxStale(MAX_AGE_DAYS, TimeUnit.DAYS)
        .build()

    fun open(context: Context): Cache = Cache(context.cacheDir.resolve("json_cache"), MAX_BYTES)

    /** La misma petición, contestada solo con lo guardado (504 si no hay nada). */
    fun savedOnly(request: Request): Request = request.newBuilder().cacheControl(fromDisk).build()

    internal fun isCached(request: Request): Boolean {
        if (request.method != "GET") return false
        val path = request.url.encodedPath.substringAfter(API, missingDelimiterValue = "")
        return path in CACHED_PATHS
    }

    /** Interceptor de aplicación: firma la petición con el perfil activo. */
    class TagProfile(private val tokens: SessionTokens) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!isCached(request)) return chain.proceed(request)
            val profile = tokens.snapshotNow().activeProfileId.orEmpty()
            return chain.proceed(request.newBuilder().header(PROFILE_HEADER, profile).build())
        }
    }

    /** Interceptor de red: decide qué se guarda. */
    class StoreJson : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val response = chain.proceed(request)
            if (!isCached(request)) return response.newBuilder().header("Cache-Control", "no-store").build()
            return response.newBuilder()
                .removeHeader("Pragma")
                .header("Cache-Control", storeExpired)
                .header("Vary", PROFILE_HEADER)
                .build()
        }
    }
}
