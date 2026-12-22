package com.alex.hubplay.data

import android.content.Context
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.data.api.AuthApi
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.NullToEmptyListAdapterFactory
import com.alex.hubplay.data.api.dto.RefreshRequest
import com.alex.hubplay.player.ClientCapabilities
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/**
 * Manual DI container — see HubplayApp.kt for the rationale (no Hilt
 * yet). Each field is a singleton lazily constructed on first access
 * and held for the process lifetime.
 *
 * Construction order matters here because some clients depend on
 * others (the main api needs the AuthInterceptor which needs a
 * separate "refresh" Retrofit instance with no auth interceptor).
 */
class AppContainer(context: Context) {
    init {
        ClientCapabilities.init(context)
    }

    val tokenStore: TokenStore = TokenStore(context.applicationContext)

    val authStateFlow = tokenStore.authStateFlow

    private val moshi: Moshi = Moshi.Builder()
        // `"genres": null` (y cualquier lista nula del wire) → lista vacía
        // en vez de tirar la respuesta entera. Ver NullToEmptyListAdapterFactory.
        .add(NullToEmptyListAdapterFactory())
        .build()

    /**
     * App-lifetime coroutine scope for background tasks that outlive any
     * single ViewModel — screensaver refresh, future telemetry uploads,
     * cert-pin file writes triggered by the dialog. SupervisorJob so one
     * failing child doesn't take the rest with it.
     */
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * TOFU certificate pinning store + the bus the trust manager uses to
     * surface "unknown cert, want to trust?" to the UI. Both clients
     * (refresh + main) and any ExoPlayer OkHttpDataSource we wire up
     * must share the same TrustManager / HostnameVerifier — otherwise
     * the HLS segment fetches bypass our pin store and hard-fail on the
     * same cert the user just accepted in the dialog.
     */
    val certPinStore:     CertPinStore     = CertPinStore(context.applicationContext)
    val certChallengeBus: CertChallengeBus = CertChallengeBus(certPinStore, appScope)
    private val pinnedTrustManager: PinnedCertTrustManager =
        PinnedCertTrustManager(certPinStore, certChallengeBus)
    private val pinnedHostnameVerifier = PinnedHostnameVerifier(certPinStore)

    // ─── Clientes OkHttp: perezosos y precalentados en segundo plano ──────
    // `sslSocketFactory(factory, trustManager)` con un TrustManager propio
    // obliga a OkHttp a construir su limpiador de cadenas leyendo TODAS las
    // CA del sistema (`getAcceptedIssuers`): ~0,5 s en la Mi TV. Antes se
    // pagaba en el hilo principal dentro de Application.onCreate; ahora los
    // Retrofit usan un `callFactory` que resuelve el cliente en la primera
    // llamada y [prewarm] los construye en un hilo aparte nada más arrancar.

    private val pinnedSslSocketFactory by lazy {
        SSLContext.getInstance("TLS")
            .apply { init(null, arrayOf<TrustManager>(pinnedTrustManager), null) }
            .socketFactory
    }

    /**
     * Bare OkHttp + Retrofit for the refresh endpoint. NO AuthInterceptor
     * to avoid recursing back into itself when a refresh returns 401.
     */
    private val refreshClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(BaseUrlInterceptor(tokenStore))
            .sslSocketFactory(pinnedSslSocketFactory, pinnedTrustManager)
            .hostnameVerifier(pinnedHostnameVerifier)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .also { if (BuildConfig.DEBUG) it.addInterceptor(loggingInterceptor()) }
            .build()
    }

    private val refreshRetrofit: Retrofit = Retrofit.Builder()
        .baseUrl(PLACEHOLDER_BASE_URL)
        .callFactory { request -> refreshClient.newCall(request) }
        .addConverterFactory(ScalarsConverterFactory.create())
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    private val refreshAuthApi: AuthApi = refreshRetrofit.create(AuthApi::class.java)

    /**
     * The "real" client every screen consumes. Adds Bearer + auto-refresh
     * + base-URL rewrite. Long timeouts on read because /me/events SSE
     * holds the connection open indefinitely. Exposed so Coil's
     * SingletonImageLoader can route image fetches through the same
     * authenticated client (otherwise /images/file/{id} returns 401).
     */
    val mainOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(BaseUrlInterceptor(tokenStore))
            .addInterceptor(AuthInterceptor(tokenStore, refreshAuthApi))
            .addInterceptor(CapabilitiesInterceptor(ClientCapabilities.HEADER, ClientCapabilities::probe))
            .sslSocketFactory(pinnedSslSocketFactory, pinnedTrustManager)
            .hostnameVerifier(pinnedHostnameVerifier)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .also { if (BuildConfig.DEBUG) it.addInterceptor(loggingInterceptor()) }
            .build()
    }

    /**
     * Plain client for third-party image hosts — today only TMDb poster
     * art on the Detail screen's "Más como esto" rail. Deliberately has
     * NONE of [mainOkHttp]'s backend machinery: no [BaseUrlInterceptor]
     * (which would rewrite `image.tmdb.org` to the user's server → 404),
     * no [AuthInterceptor] (we must not leak the bearer token to a CDN),
     * and no TOFU pin store (TMDb has a normal public cert, validated by
     * the system store — prompting "trust this server?" for a CDN would
     * be nonsensical). Uses the platform default TLS / hostname verifier.
     */
    val externalOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .also { if (BuildConfig.DEBUG) it.addInterceptor(loggingInterceptor()) }
            .build()
    }

    /**
     * Call factory Coil's image loader uses. Routes by host: the paired
     * server's own images go through [mainOkHttp] (bearer auth + the
     * pinned cert they need); everything else (TMDb art) goes through the
     * plain [externalOkHttp]. Without this split, every image load went
     * through the backend client and third-party URLs broke.
     */
    val imageCallFactory: Call.Factory = object : Call.Factory {
        override fun newCall(request: Request): Call {
            val serverHost = tokenStore.snapshotNow().serverUrl?.toHttpUrlOrNull()?.host
            val client = if (serverHost != null && request.url.host == serverHost) {
                mainOkHttp
            } else {
                externalOkHttp
            }
            return client.newCall(request)
        }
    }

    /**
     * Derived client for SSE (/me/events) and HLS streaming — infinite
     * read timeout so long-lived connections don't get killed. Shares the
     * connection pool, auth interceptor, and TLS config with [mainOkHttp].
     */
    val sseOkHttp: OkHttpClient by lazy {
        mainOkHttp.newBuilder()
            .readTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(PLACEHOLDER_BASE_URL)
        .callFactory { request -> mainOkHttp.newCall(request) }
        .addConverterFactory(ScalarsConverterFactory.create())
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    /**
     * Construye los clientes OkHttp (TLS + CA del sistema) fuera del hilo
     * principal. Lo lanza [com.alex.hubplay.HubplayApp] en un hilo aparte
     * al arrancar; si una llamada llega antes, `lazy` la hace esperar.
     */
    fun prewarm() {
        mainOkHttp
        sseOkHttp
        externalOkHttp
        ClientCapabilities.probe()
    }

    val deviceCodeRepository: DeviceCodeRepository = DeviceCodeRepository(
        authApi    = retrofit.create(AuthApi::class.java),
        tokenStore = tokenStore,
    )

    /** mDNS-based LAN discovery for the login screen. */
    val lanDiscovery: LanDiscovery = LanDiscovery(context.applicationContext)

    /**
     * The hand-written API surface the Home + Player screens consume
     * today. Lives alongside the auto-generated `AuthApi` until we move
     * everything to the generated client.
     */
    val hubplayApi: HubplayApi = retrofit.create(HubplayApi::class.java)

    val homeRepository: HomeRepository = HomeRepositoryImpl(hubplayApi, tokenStore)

    /**
     * Cierra la sesión también en el servidor: revoca el refresh token (y la
     * sesión sale de "Tus dispositivos"). Antes la app solo borraba sus
     * tokens y el refresh seguía valiendo 30 días. Se llama justo ANTES de
     * borrarlos: captura token y servidor y la petición sale en segundo
     * plano (un fallo de red no impide cerrar sesión en la TV).
     */
    fun revokeServerSession() {
        val state   = tokenStore.snapshotNow()
        val refresh = state.refreshToken?.takeIf { it.isNotBlank() } ?: return
        val access  = state.accessToken?.takeIf { it.isNotBlank() } ?: return
        val server  = state.serverUrl?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return
        appScope.launch {
            // Cliente SIN AuthInterceptor: con el access caducado, el
            // interceptor refrescaría y volvería a guardar tokens después
            // de haberlos borrado (sesión resucitada).
            runCatching {
                refreshAuthApi.logout("$server/api/v1/auth/logout", "Bearer $access", RefreshRequest(refresh))
            }
                .onFailure { android.util.Log.w("AppContainer", "logout en el servidor: ${it.message}") }
        }
    }

    /** Libera sesiones de ffmpeg (VOD y directo) al dejar de reproducir. */
    val streamSessions: StreamSessions = StreamSessions(hubplayApi, appScope)

    /** "Compartido contigo": catálogos de servidores amigos (`/me/peers/…`). */
    val peersRepository: PeersRepository =
        PeersRepository(retrofit.create(com.alex.hubplay.data.api.PeersApi::class.java), tokenStore)

    /**
     * Lo online (add-ons Stremio del servidor). `/addons/play` de un
     * torrent tarda hasta ~50 s en contestar (metadatos, primeras piezas y
     * análisis): va por un cliente con 70 s de lectura.
     */
    val onlineRepository: OnlineRepository by lazy {
        val playClient = mainOkHttp.newBuilder().readTimeout(ONLINE_PLAY_TIMEOUT_SEC, TimeUnit.SECONDS).build()
        val playRetrofit = retrofit.newBuilder().callFactory { request -> playClient.newCall(request) }.build()
        OnlineRepository(
            api       = retrofit.create(com.alex.hubplay.data.api.OnlineApi::class.java),
            playApi   = playRetrofit.create(com.alex.hubplay.data.api.OnlineApi::class.java),
            moshi     = moshi,
            serverUrl = { tokenStore.snapshot().serverUrl?.trimEnd('/').orEmpty() },
        )
    }

    /** Dependencias del reproductor (VOD, directo, items de amigos y online). */
    val playerDeps: com.alex.hubplay.ui.player.PlayerDeps by lazy {
        com.alex.hubplay.ui.player.PlayerDeps(
            api             = hubplayApi,
            liveTvRepo      = liveTvRepository,
            sessions        = streamSessions,
            peers           = peersRepository,
            online          = onlineRepository,
            hubTv           = hubTvRepository,
            backgroundScope = appScope,
        )
    }

    /**
     * Per-library channel order + hidden-set persistence. Used by the
     * reorder screen to write, and by [LiveTvViewModel] to read on
     * inventory load.
     */
    val channelOrderStore: ChannelOrderStore = ChannelOrderStore(context.applicationContext)

    /** Rails opcionales de Inicio activados por perfil (Ajustes → Inicio). */
    val homeRailsStore: HomeRailsStore = HomeRailsStore(context.applicationContext, authStateFlow)

    val hubTvRepository: HubTvRepository = HubTvRepository(
        api       = retrofit.create(com.alex.hubplay.data.api.HubTvApi::class.java),
        serverUrl = { tokenStore.snapshot().serverUrl?.trimEnd('/').orEmpty() },
    )

    val liveTvRepository: LiveTvRepository = LiveTvRepository(hubplayApi, tokenStore, hubTvRepository)

    /**
     * "Who's watching?" multi-profile picker. The repository talks to
     * `/me/profiles` (list) and `/auth/switch-profile` (mint new bearer
     * for the target profile) and persists the active selection back
     * into [TokenStore]. The NavGraph gates Home behind a non-null
     * `activeProfileId`.
     */
    val profileRepository: ProfileRepository = ProfileRepository(hubplayApi, tokenStore)

    /**
     * Server-Sent Events stream over `/me/events` — drives cross-device
     * sync of Continue Watching, played/unplayed and favourites.
     */
    val meEventsStream: MeEventsStream by lazy { MeEventsStream(sseOkHttp, tokenStore, moshi) }

    /**
     * Drives the visibility of the "Colecciones" tab in TopNav — we
     * hide it on libraries that have no TMDb sagas matched yet so the
     * user doesn't land on an empty grid. Refreshes on login / forget
     * server transitions.
     */
    val collectionsAvailability: CollectionsAvailability =
        CollectionsAvailability(homeRepository, authStateFlow, appScope)

    /** Si hay servidores amigos emparejados (enseña "Compartido" y sus rails). */
    val sharedAvailability: SharedAvailability =
        SharedAvailability(peersRepository, authStateFlow, appScope)

    /** Idle detection driving the in-app screensaver. */
    val idleController: IdleController = IdleController(appScope)

    /** Backdrop pool the screensaver crossfades between. */
    val screensaverImageSource: ScreensaverImageSource = ScreensaverImageSource(homeRepository)

    /**
     * On-device crash logger. Installed and attached from
     * HubplayApp.onCreate (before any composables can mount) so the
     * Settings screen can read recent traces via this reference.
     * Nullable here so unit tests don't have to bring up the
     * application-level handler.
     */
    @Volatile
    private var _crashLogger: CrashLogger? = null
    val crashLogger: CrashLogger? get() = _crashLogger
    fun attachCrashLogger(logger: CrashLogger) { _crashLogger = logger }

    init {
        // Keep the screensaver pool in sync with the paired session — on
        // login (or server switch) we re-fetch so the slideshow matches
        // the user's actual library. distinctUntilChangedBy avoids
        // re-fetching on every token refresh.
        authStateFlow
            .distinctUntilChangedBy { it.serverUrl to it.isAuthenticated }
            .onEach { state ->
                if (state.isAuthenticated) {
                    appScope.launch { runCatching { screensaverImageSource.refresh() } }
                }
            }
            .launchIn(appScope)
    }

    private fun loggingInterceptor() = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    companion object {
        /**
         * Retrofit demands a baseUrl at construction. Our real server URL
         * isn't known until the user pairs, so we hand it a placeholder
         * and let BaseUrlInterceptor rewrite at request time.
         */
        private const val PLACEHOLDER_BASE_URL = "http://server.placeholder/api/v1/"
        private const val ONLINE_PLAY_TIMEOUT_SEC = 70L
    }
}
