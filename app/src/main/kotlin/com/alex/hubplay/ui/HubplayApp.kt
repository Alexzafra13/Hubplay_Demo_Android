package com.alex.hubplay.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.zIndex
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alex.hubplay.data.AppContainer
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.LocalIdleController
import com.alex.hubplay.data.LocalStreamSessions
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.data.TrailerHost
import com.alex.hubplay.ui.components.BrandIntro
import com.alex.hubplay.ui.components.BrandIntroGate
import com.alex.hubplay.ui.components.CertTrustDialog
import com.alex.hubplay.ui.components.TrailerHostOverlay
import com.alex.hubplay.ui.home.components.LocalVisibleTabs
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.nav.HubplayNavGraph
import com.alex.hubplay.ui.nav.Route
import com.alex.hubplay.ui.screensaver.ScreensaverOverlay

private const val SCREENSAVER_Z_INDEX = 100f
private const val SCREENSAVER_IN_MS = 800
private const val SCREENSAVER_OUT_MS = 400

/** El intro de marca va por encima del salvapantallas. */
private const val INTRO_Z_INDEX = 200f

/**
 * Raíz de la app: tráiler (al fondo), navegación, salvapantallas, intro de
 * marca y el diálogo de certificado, que vive aquí y no en Login porque los
 * certificados caducan con la app ya emparejada.
 */
@Composable
fun HubplayApp(container: AppContainer) {
    val authState by container.authStateFlow.collectAsState()

    // El fondo lo pone la ventana (themes.xml): otro aquí era una pasada más por fotograma.
    Box(modifier = Modifier.fillMaxSize()) {
        // Leer la sesión del disco tarda unos ms: sin esperarla se montaba
        // Login (con su búsqueda en la red) para cambiarlo enseguida por
        // Inicio. Mientras, lo que se ve es el intro.
        if (authState.isLoaded) AppScreens(container, authState)

        ScreensaverLayer(container, authState)
        IntroLayer()

        val certChallenge by container.certChallengeBus.pending.collectAsState()
        certChallenge?.let { challenge ->
            CertTrustDialog(
                challenge = challenge,
                onTrust   = { container.certChallengeBus.accept(it) },
                onCancel  = { container.certChallengeBus.dismiss() },
            )
        }
    }
}

/** Las pantallas y, debajo de ellas, el único WebView de tráilers. */
@Composable
private fun AppScreens(container: AppContainer, authState: AuthState) {
    val navController = rememberNavController()
    val trailerScope  = rememberCoroutineScope()
    val trailerHost   = remember { TrailerHost(trailerScope) }
    // Se decide una vez: después mandan las navegaciones explícitas. Si
    // siguiera a la sesión, elegir perfil o emparejar rehacía el grafo entero
    // (y cargaba Inicio dos veces).
    val startRoute    = remember { startRouteFor(authState) }

    SessionLostGuard(navController, authState.isAuthenticated)
    RouteChangeCleanup(navController, trailerHost)

    CompositionLocalProvider(
        LocalTrailerHost provides trailerHost,
        LocalVisibleTabs provides rememberVisibleTabs(container),
        LocalStreamSessions provides container.streamSessions,
        LocalIdleController provides container.idleController,
    ) {
        // Las pantallas con tráiler son transparentes para que se vea.
        TrailerHostOverlay(modifier = Modifier.fillMaxSize())
        HubplayNavGraph(
            navController = navController,
            startRoute    = startRoute,
            container     = container,
        )
    }
}

/**
 * Sin sesión → Login. Con sesión y sin perfil → "¿Quién está viendo?" (que
 * pasa sola a Inicio si solo hay uno). Con perfil → Inicio.
 */
private fun startRouteFor(auth: AuthState): Route = when {
    !auth.isAuthenticated                -> Route.Login
    auth.activeProfileId.isNullOrBlank() -> Route.WhoIsWatching
    else                                 -> Route.Home
}

/** El servidor revocó la sesión con la app abierta: de vuelta a Login. */
@Composable
private fun SessionLostGuard(navController: NavHostController, isAuthenticated: Boolean) {
    LaunchedEffect(isAuthenticated) {
        val route = navController.currentDestination?.route ?: return@LaunchedEffect
        if (isAuthenticated || route == Route.Login.path) return@LaunchedEffect
        navController.navigate(Route.Login.path) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }
}

/**
 * Al cambiar de pantalla: fuera el tráiler si la nueva no lleva (sin esto el
 * sonido seguía medio segundo) y fuera el teclado, que se quedaba abierto
 * sobre Inicio al confirmar la URL con su tecla "Ir".
 */
@Composable
private fun RouteChangeCleanup(navController: NavHostController, trailerHost: TrailerHost) {
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(route) {
        if (route == null) return@LaunchedEffect
        if (!hasTrailer(route)) trailerHost.hideNow()
        if (route != Route.Login.path) keyboard?.hide()
    }
}

private fun hasTrailer(route: String): Boolean =
    route == Route.Home.path || route.startsWith("detail/") || route.startsWith("series/")

/** Colecciones y Compartido solo salen en el menú si hay algo que enseñar. */
@Composable
private fun rememberVisibleTabs(container: AppContainer): Set<Tab> {
    val hasCollections by container.collectionsAvailability.hasAny.collectAsState()
    val hasPeers       by container.sharedAvailability.hasPeers.collectAsState()
    return remember(hasCollections, hasPeers) {
        Tab.entries.filterTo(mutableSetOf()) { tab ->
            when (tab) {
                Tab.Collections -> hasCollections
                Tab.Shared      -> hasPeers
                else            -> true
            }
        }
    }
}

/** Por encima de las pantallas, sin desmontarlas: al salir todo sigue donde estaba. */
@Composable
private fun ScreensaverLayer(container: AppContainer, authState: AuthState) {
    val idle   by container.idleController.state.collectAsState()
    val slides by container.screensaverImageSource.slides.collectAsState()
    AnimatedVisibility(
        visible  = idle.isIdle && !idle.suspended && authState.isAuthenticated,
        enter    = fadeIn(animationSpec = tween(SCREENSAVER_IN_MS)),
        exit     = fadeOut(animationSpec = tween(SCREENSAVER_OUT_MS)),
        modifier = Modifier.fillMaxSize().zIndex(SCREENSAVER_Z_INDEX),
    ) {
        ScreensaverOverlay(slides = slides)
    }
}

/** Intro de marca, una vez por proceso, mientras la primera pantalla carga debajo. */
@Composable
private fun IntroLayer() {
    var visible by remember { mutableStateOf(!BrandIntroGate.played) }
    if (!visible) return
    Box(modifier = Modifier.fillMaxSize().zIndex(INTRO_Z_INDEX)) {
        BrandIntro(onFinished = { visible = false })
    }
}
