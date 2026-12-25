package com.alex.hubplay.data

import android.content.Context
import android.util.Log
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.data.api.AuthApi
import com.alex.hubplay.player.ClientCapabilities
import com.squareup.moshi.Moshi
import okhttp3.Call
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/**
 * Los clientes HTTP de la app y los Retrofit que van encima.
 *
 * Son perezosos y [prewarm] los construye en un hilo aparte nada más
 * arrancar: `sslSocketFactory` con un TrustManager propio obliga a OkHttp a
 * leer TODAS las CA del sistema (~0,5 s en la Mi TV), y antes se pagaba en
 * el hilo principal. Los Retrofit resuelven el cliente en la primera llamada.
 *
 * Todos los que hablan con el servidor comparten TrustManager (el de los
 * certificados aceptados a mano): si no, los segmentos HLS fallarían con el
 * mismo certificado que el usuario acaba de aceptar.
 */
class HttpClients(
    private val context:    Context,
    private val tokenStore: TokenStore,
    private val moshi:      Moshi,
    certPinStore:           CertPinStore,
    certChallengeBus:       CertChallengeBus,
) {
    private val trustManager     = PinnedCertTrustManager(certPinStore, certChallengeBus)
    private val hostnameVerifier = PinnedHostnameVerifier(certPinStore)

    private val sslSocketFactory by lazy {
        SSLContext.getInstance("TLS")
            .apply { init(null, arrayOf<TrustManager>(trustManager), null) }
            .socketFactory
    }

    /** Renovar la sesión, SIN [AuthInterceptor]: un 401 aquí volvería a entrar en él. */
    private val refreshClient: OkHttpClient by lazy {
        serverClient(readTimeoutSec = 15)
            .addInterceptor(BaseUrlInterceptor(tokenStore))
            .withLogging()
            .build()
    }

    val refreshAuthApi: AuthApi = retrofit { refreshClient }.create(AuthApi::class.java)

    /**
     * El cliente de todo lo que habla con el servidor: API, imágenes y vídeo.
     *
     * OkHttp solo deja 5 peticiones a la vez por servidor, y aquí todo va al
     * mismo: Inicio pedía sus rails en cuatro tandas y las carátulas hacían
     * cola detrás. Es un servidor de casa con un solo espectador.
     */
    val main: OkHttpClient by lazy {
        serverClient(readTimeoutSec = 30)
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_PER_HOST })
            .cache(JsonCache.open(context))
            .addInterceptor(BaseUrlInterceptor(tokenStore))
            .addInterceptor(AuthInterceptor(tokenStore, refreshAuthApi))
            .addInterceptor(CapabilitiesInterceptor(ClientCapabilities.HEADER, ClientCapabilities::probe))
            .addInterceptor(JsonCache.TagProfile(tokenStore))
            .addNetworkInterceptor(JsonCache.StoreJson())
            .withLogging()
            .build()
    }

    /**
     * Eventos del servidor (`/me/events`): conexiones que no acaban nunca. Con
     * cola propia, para no quitarle huecos a [main] para siempre.
     */
    val events: OkHttpClient by lazy {
        main.newBuilder()
            .dispatcher(Dispatcher())
            .readTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Imágenes de terceros (TMDb). A propósito sin nada de lo de [main]: ni
     * reescribir el host (daba 404), ni token, ni preguntar por certificados.
     */
    val external: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .withLogging()
            .build()
    }

    /** Para Coil: las imágenes del servidor por [main]; el resto, por [external]. */
    val images: Call.Factory = Call.Factory { request ->
        val serverHost = tokenStore.snapshotNow().serverUrl?.toHttpUrlOrNull()?.host
        val client = if (serverHost != null && request.url.host == serverHost) main else external
        client.newCall(request)
    }

    /** La API de verdad. */
    val api: Retrofit = retrofit { main }

    /** La misma API contestada solo con lo guardado en disco ([JsonCache]). */
    val savedApi: Retrofit = api.newBuilder()
        .callFactory { request -> main.newCall(JsonCache.savedOnly(request)) }
        .build()

    /**
     * La API con más paciencia: `/addons/play` de un torrent tarda hasta ~50 s
     * en contestar (metadatos, primeras piezas y análisis).
     */
    val patientApi: Retrofit by lazy {
        val client = main.newBuilder().readTimeout(PATIENT_TIMEOUT_SEC, TimeUnit.SECONDS).build()
        retrofit { client }
    }

    /** Construye los clientes fuera del hilo principal; si alguien llega antes, `lazy` le hace esperar. */
    fun prewarm() {
        main
        events
        external
    }

    /** Al cerrar sesión: lo guardado era de esa cuenta. */
    fun forgetSaved() {
        runCatching { main.cache?.evictAll() }.onFailure { Log.w("HttpClients", "vaciar la caché: ${it.message}") }
    }

    private fun serverClient(readTimeoutSec: Long) = OkHttpClient.Builder()
        .sslSocketFactory(sslSocketFactory, trustManager)
        .hostnameVerifier(hostnameVerifier)
        .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)

    private fun OkHttpClient.Builder.withLogging() = apply {
        if (BuildConfig.DEBUG) {
            addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        }
    }

    private fun retrofit(client: () -> OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(PLACEHOLDER_BASE_URL)
        .callFactory { request -> client().newCall(request) }
        .addConverterFactory(ScalarsConverterFactory.create())
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    private companion object {
        /** Retrofit pide una URL al construirse; la de verdad la pone [BaseUrlInterceptor] en cada petición. */
        const val PLACEHOLDER_BASE_URL = "http://server.placeholder/api/v1/"
        const val MAX_PER_HOST = 12
        const val CONNECT_TIMEOUT_SEC = 15L
        const val PATIENT_TIMEOUT_SEC = 70L
    }
}
