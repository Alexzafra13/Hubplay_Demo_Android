package com.alex.hubplay.ui.nav

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.alex.hubplay.data.AppContainer
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.explore.ExploreActions
import com.alex.hubplay.ui.explore.ExploreScreen
import com.alex.hubplay.ui.explore.ExploreViewModel
import com.alex.hubplay.ui.explore.OnlineDetailScreen
import com.alex.hubplay.ui.explore.OnlineDetailViewModel
import com.alex.hubplay.ui.explore.OnlineListScreen
import com.alex.hubplay.ui.explore.OnlineListViewModel
import com.alex.hubplay.ui.explore.playRequest
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.player.PlayerRequest
import com.alex.hubplay.ui.player.PlayerScreen
import com.alex.hubplay.ui.player.PlayerViewModel

/** Lo que las rutas online toman del grafo principal. */
internal class OnlineNav(
    val navController: NavHostController,
    val container:     AppContainer,
    val authState:     AuthState,
    val navigateToTab: (Tab) -> Unit,
    val openSettings:  () -> Unit,
    val shell:         @Composable (Tab?, Boolean, Boolean, @Composable () -> Unit) -> Unit,
) {
    /** Un título que ya tienes abre la ficha local; si no, la online. */
    fun openTitle(title: OnlineTitle) {
        val local = title.localId
        if (local != null) {
            navController.navigate(itemRoute(local, if (title.isSeries) MediaKind.Series else MediaKind.Movie))
        } else {
            navController.navigate(Route.OnlineDetail.route(title.type, title.id))
        }
    }

    /** "Ver todo" de una lista. */
    fun openList(list: OnlineList) = navController.navigate(Route.OnlineList.route(list.key))

    fun play(request: OnlinePlayRequest) {
        navController.navigate(Route.OnlinePlayer.route(container.onlineRepository.stage(request)))
    }
}

/** Explorar, "Ver todo", la ficha online y su reproductor. */
internal fun NavGraphBuilder.onlineRoutes(nav: OnlineNav) {
    val repo = nav.container.onlineRepository

    composable(Route.Explore.path) {
        val vm = viewModel<ExploreViewModel>(factory = ExploreViewModel.factory(repo))
        ExploreScreen(
            viewModel = vm,
            actions   = ExploreActions(
                onOpenTitle   = nav::openTitle,
                onResume      = { progress -> nav.play(progress.playRequest()) },
                onOpenList    = nav::openList,
                onTabSelected = nav.navigateToTab,
                onSettings    = nav.openSettings,
            ),
        )
    }

    composable(
        route     = Route.OnlineList.path,
        arguments = listOf(navArgument(Route.OnlineList.ARG_KEY) { type = NavType.StringType }),
    ) { entry ->
        val key = decodeArg(entry.arguments?.getString(Route.OnlineList.ARG_KEY)).orEmpty()
        val vm = viewModel<OnlineListViewModel>(factory = OnlineListViewModel.factory(repo, key))
        nav.shell(Tab.Explore, true, false) {
            OnlineListScreen(viewModel = vm, onOpenTitle = nav::openTitle)
        }
    }

    composable(
        route     = Route.OnlineDetail.path,
        arguments = listOf(
            navArgument(Route.OnlineDetail.ARG_TYPE) { type = NavType.StringType },
            navArgument(Route.OnlineDetail.ARG_ID) { type = NavType.StringType },
        ),
    ) { entry ->
        val type = decodeArg(entry.arguments?.getString(Route.OnlineDetail.ARG_TYPE)).orEmpty()
        val id = decodeArg(entry.arguments?.getString(Route.OnlineDetail.ARG_ID)).orEmpty()
        val vm = viewModel<OnlineDetailViewModel>(factory = OnlineDetailViewModel.factory(repo, type, id))
        nav.shell(Tab.Explore, false, false) {
            OnlineDetailScreen(
                viewModel   = vm,
                onPlay      = nav::play,
                onOpenTitle = nav::openTitle,
                onBack      = { nav.navController.popBackStack() },
            )
        }
    }

    composable(
        route     = Route.OnlinePlayer.path,
        arguments = listOf(navArgument(Route.OnlinePlayer.ARG_TOKEN) { type = NavType.StringType }),
    ) { entry ->
        val token = decodeArg(entry.arguments?.getString(Route.OnlinePlayer.ARG_TOKEN)).orEmpty()
        val request = PlayerRequest(itemId = token, onlineToken = token)
        val vm = viewModel<PlayerViewModel>(factory = PlayerViewModel.factory(nav.container.playerDeps, request))
        PlayerScreen(
            viewModel      = vm,
            authState      = nav.authState,
            okHttpClient   = nav.container.mainOkHttp,
            idleController = nav.container.idleController,
            onBack         = { nav.navController.popBackStack() },
        )
    }
}
