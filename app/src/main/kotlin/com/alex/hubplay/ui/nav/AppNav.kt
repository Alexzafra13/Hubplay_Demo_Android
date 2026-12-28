package com.alex.hubplay.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavHostController
import com.alex.hubplay.data.AppContainer
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.search.SearchHit

/**
 * Lo que comparten todas las rutas: a dónde se va desde cada sitio y el menú
 * lateral. Es una sola instancia por NavController: si el grafo capturase algo que
 * cambia (la sesión, por ejemplo) NavHost lo reconstruiría entero.
 */
@Suppress("TooManyFunctions")
internal class AppNav(
    val navController: NavHostController,
    val container:     AppContainer,
) {
    /** La sesión se lee en la pantalla que la usa, no en el grafo. */
    @Composable
    fun authState(): AuthState = container.authStateFlow.collectAsState().value

    fun back() {
        navController.popBackStack()
    }

    fun openItem(itemId: String, kind: MediaKind) = navController.navigate(itemRoute(itemId, kind))

    fun playItem(itemId: String, resumePosSec: Long) = navController.navigate(Route.Player.route(itemId, resumePosSec))

    /** Canal de TV: el reproductor se salta `/items` + `/info` (404). */
    fun playChannel(channelId: String) = navController.navigate(Route.Player.route(channelId, live = true))

    fun openShared(item: Content.Shared) =
        navController.navigate(Route.SharedDetail.route(item.peerId, item.id, item.libraryId))

    fun playShared(item: Content.Shared, resumeSec: Long) {
        if (item.isPlayable) {
            navController.navigate(Route.Player.route(item.id, resumeSec, peerId = item.peerId))
        } else {
            openShared(item)
        }
    }

    fun openCollection(id: String) = navController.navigate(Route.CollectionDetail.route(id))

    fun openPerson(id: String) = navController.navigate(Route.Person.route(id))

    fun openStudio(slug: String) = navController.navigate(Route.Studio.route(slug))

    fun openSettings() = navController.navigate(Route.Settings.path)

    fun openChannelOrder() = navController.navigate(Route.ChannelOrder.path)

    /** Un título online que ya tienes abre la ficha local; si no, la online. */
    fun openTitle(title: OnlineTitle) {
        val local = title.localId
        if (local != null) {
            openItem(local, if (title.isSeries) MediaKind.Series else MediaKind.Movie)
        } else {
            navController.navigate(Route.OnlineDetail.route(title.type, title.id))
        }
    }

    /** Un resultado de Buscar. */
    fun openHit(hit: SearchHit) {
        val content = hit.content
        when {
            hit.online != null             -> openTitle(hit.online)
            content is Content.Shared      -> openShared(content)
            content is Content.LiveChannel -> playChannel(content.id)
            else                           -> openItem(content.id, content.kind)
        }
    }

    fun playOnline(request: OnlinePlayRequest) =
        navController.navigate(Route.OnlinePlayer.route(container.onlineRepository.stage(request)))

    fun navigateToTab(tab: Tab) = navController.switchTo(tab)

    /** Cierra la sesión conservando la dirección del servidor. */
    fun logOut() {
        container.revokeServerSession()
        container.tokenStore.clearBlocking()
        navController.navigate(Route.Login.path) {
            popUpTo(Route.Home.path) { inclusive = true }
        }
    }

    /**
     * Menú lateral en todas las pantallas tras el login menos Ajustes, que
     * trae el suyo. Volver sigue siendo la tecla Atrás.
     */
    @Composable
    fun Shell(tab: Tab?, padContent: Boolean = true, content: @Composable () -> Unit) {
        TvShell(
            selectedTab     = tab,
            onNavigateToTab = ::navigateToTab,
            onOpenSettings  = ::openSettings,
            padContent      = padContent,
        ) { content() }
    }
}

/**
 * Cambio de sección del menú: volver a una conserva por dónde ibas y no
 * se apilan copias en la pila de Atrás.
 */
internal fun NavHostController.switchTo(tab: Tab) {
    if (tab == Tab.Home) {
        // Inicio está siempre debajo: basta con volver. Con navigate() se
        // restauraba lo que había encima y la app no se movía de Ajustes.
        popBackStack(Route.Home.path, inclusive = false, saveState = true)
        return
    }
    navigate(tab.routePath) {
        popUpTo(Route.Home.path) {
            saveState = true
            inclusive = false
        }
        launchSingleTop = true
        restoreState    = true
    }
}

/** Los ids de amigo viajan URL-encoded en la ruta (pueden traer `:` o `/`). */
internal fun decodeArg(raw: String?): String? = raw?.let { java.net.URLDecoder.decode(it, "UTF-8") }

/** Ficha de un item según su tipo: serie, saga (colección) o película/episodio. */
internal fun itemRoute(itemId: String, kind: MediaKind, trailerResumeSec: Long = 0L): String = when (kind) {
    MediaKind.Series     -> Route.Series.route(itemId)
    MediaKind.Collection -> Route.CollectionDetail.route(itemId)
    else                 -> Route.Detail.route(itemId, trailerResumeSec)
}

/** Ruta de cada destino del menú lateral. */
private val Tab.routePath: String
    get() = when (this) {
        Tab.Home        -> Route.Home.path
        Tab.Movies      -> Route.Movies.path
        Tab.Collections -> Route.Collections.path
        Tab.Shared      -> Route.Shared.path
        Tab.Explore     -> Route.Explore.path
        Tab.Series      -> Route.SeriesList.path
        Tab.LiveTv      -> Route.LiveTv.path
        Tab.Search      -> Route.Search.path
    }
