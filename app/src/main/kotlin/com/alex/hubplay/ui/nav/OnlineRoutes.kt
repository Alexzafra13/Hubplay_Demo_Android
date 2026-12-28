package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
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
import com.alex.hubplay.ui.search.SearchScreen
import com.alex.hubplay.ui.search.SearchSources
import com.alex.hubplay.ui.search.SearchViewModel

/** Explorar, "Ver todo", la ficha online y su reproductor. */
internal fun NavGraphBuilder.onlineRoutes(nav: AppNav) {
    val repo = nav.container.onlineRepository

    composable(Route.Explore.path) {
        val vm = viewModel<ExploreViewModel>(factory = ExploreViewModel.factory(repo))
        ExploreScreen(
            viewModel = vm,
            actions   = ExploreActions(
                onOpenTitle   = nav::openTitle,
                onResume      = { progress -> nav.playOnline(progress.playRequest()) },
                onOpenList    = { list -> nav.navController.navigate(Route.OnlineList.route(list.key)) },
                onSearch      = { nav.navController.navigate(Route.OnlineSearch.path) },
                onTabSelected = nav::navigateToTab,
                onSettings    = nav::openSettings,
            ),
        )
    }

    composable(Route.OnlineSearch.path) {
        val sources = SearchSources(online = repo::search, popular = { repo.home().rails })
        SearchScreen(
            viewModel     = viewModel<SearchViewModel>(factory = SearchViewModel.factory(sources)),
            tab           = Tab.Explore,
            onTabSelected = nav::navigateToTab,
            onOpen        = nav::openHit,
            onSettings    = nav::openSettings,
        )
    }

    composable(
        route     = Route.OnlineList.path,
        arguments = listOf(navArgument(Route.OnlineList.ARG_KEY) { type = NavType.StringType }),
    ) { entry ->
        val key = decodeArg(entry.arguments?.getString(Route.OnlineList.ARG_KEY)).orEmpty()
        val vm = viewModel<OnlineListViewModel>(factory = OnlineListViewModel.factory(repo, key))
        nav.Shell(Tab.Explore) {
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
        nav.Shell(Tab.Explore, padContent = false) {
            OnlineDetailScreen(
                viewModel   = vm,
                onPlay      = nav::playOnline,
                onOpenTitle = nav::openTitle,
                onBack      = nav::back,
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
            authState      = nav.authState(),
            okHttpClient   = nav.container.http.main,
            idleController = nav.container.idleController,
            onBack         = nav::back,
        )
    }
}
