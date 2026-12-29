package com.alex.hubplay.data

import android.content.Context
import com.alex.hubplay.data.api.AuthApi
import com.alex.hubplay.data.api.HubTvApi
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.NullToEmptyListAdapterFactory
import com.alex.hubplay.data.api.OnlineApi
import com.alex.hubplay.data.api.PeersApi
import com.alex.hubplay.data.api.dto.RefreshRequest
import com.alex.hubplay.player.ClientCapabilities
import com.alex.hubplay.ui.player.PlayerDeps
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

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

    /** Clientes HTTP y Retrofit. Ver [HttpClients]. */
    val http = HttpClients(context.applicationContext, tokenStore, moshi, certPinStore, certChallengeBus)

    /** Lo caro de construir, en un hilo aparte al arrancar (lo lanza `HubplayApp`). */
    fun prewarm() {
        http.prewarm()
        ClientCapabilities.probe()
    }

    private val serverUrl: suspend () -> String = { tokenStore.snapshot().serverUrl?.trimEnd('/').orEmpty() }

    val deviceCodeRepository: DeviceCodeRepository = DeviceCodeRepository(
        authApi    = http.api.create(AuthApi::class.java),
        tokenStore = tokenStore,
    )

    /** mDNS-based LAN discovery for the login screen. */
    val lanDiscovery: LanDiscovery = LanDiscovery(context.applicationContext)

    /**
     * The hand-written API surface the Home + Player screens consume
     * today. Lives alongside the auto-generated `AuthApi` until we move
     * everything to the generated client.
     */
    val hubplayApi: HubplayApi = http.api.create(HubplayApi::class.java)

    /** [hubplayApi], contestada con lo último guardado en disco. */
    private val savedHubplayApi: HubplayApi = http.savedApi.create(HubplayApi::class.java)

    val homeRepository: HomeRepository =
        HomeRepositoryImpl(
            api        = hubplayApi,
            tokenStore = tokenStore,
            saved      = HomeRepositoryImpl(savedHubplayApi, tokenStore),
            artwork    = ArtworkRepository(http.api.create(ArtworkApi::class.java), serverUrl),
            trash      = TrashRepository(http.api.create(TrashApi::class.java), tokenStore),
        )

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
                http.refreshAuthApi.logout("$server/api/v1/auth/logout", "Bearer $access", RefreshRequest(refresh))
            }
                .onFailure { android.util.Log.w("AppContainer", "logout en el servidor: ${it.message}") }
        }
    }

    /** Libera sesiones de ffmpeg (VOD y directo) al dejar de reproducir. */
    val streamSessions: StreamSessions = StreamSessions(hubplayApi, appScope)

    /** "Compartido contigo": catálogos de servidores amigos (`/me/peers/…`). */
    val peersRepository: PeersRepository =
        PeersRepository(http.api.create(PeersApi::class.java), tokenStore)

    private val savedPeersRepository = PeersRepository(http.savedApi.create(PeersApi::class.java), tokenStore)

    /** Lo que alimenta Inicio: de la red y de lo guardado. */
    val homeLoaders: HomeLoaders = HomeLoaders(
        fresh   = HomeLoader(homeRepository, peersRepository),
        saved   = homeRepository.saved?.let { HomeLoader(it, savedPeersRepository) },
        context = Dispatchers.Default,
    )

    /** Lo online (add-ons Stremio del servidor). */
    val onlineRepository: OnlineRepository by lazy {
        OnlineRepository(
            api       = http.api.create(OnlineApi::class.java),
            playApi   = http.patientApi.create(OnlineApi::class.java),
            moshi     = moshi,
            serverUrl = serverUrl,
        )
    }

    /** Dependencias del reproductor (VOD, directo, items de amigos y online). */
    val playerDeps: PlayerDeps by lazy {
        PlayerDeps(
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

    val hubTvRepository: HubTvRepository = HubTvRepository(http.api.create(HubTvApi::class.java), serverUrl)

    val liveTvRepository: LiveTvRepository = LiveTvRepository(
        api       = hubplayApi,
        hubTv     = hubTvRepository,
        saved     = LiveTvRepository(
            api       = savedHubplayApi,
            hubTv     = HubTvRepository(http.savedApi.create(HubTvApi::class.java), serverUrl),
            serverUrl = serverUrl,
        ),
        serverUrl = serverUrl,
    )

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
    val meEventsStream: MeEventsStream by lazy { MeEventsStream(http.events, tokenStore, moshi) }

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
        // re-fetching on every token refresh. Con calma: no hace falta hasta
        // que salta (minutos) y al arrancar competiría con Inicio.
        appScope.launch {
            authStateFlow
                .distinctUntilChangedBy { it.serverUrl to it.isAuthenticated }
                .collectLatest { state ->
                    if (!state.isLoaded) return@collectLatest
                    if (state.isAuthenticated) {
                        delay(SCREENSAVER_WARMUP_MS)
                        screensaverImageSource.refresh()
                    } else {
                        http.forgetSaved()
                    }
                }
        }
    }

    private companion object {
        const val SCREENSAVER_WARMUP_MS = 30_000L
    }
}
