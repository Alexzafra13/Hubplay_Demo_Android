package com.alex.hubplay.ui.nav

import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.livetv.ChannelOrderScreen
import com.alex.hubplay.ui.livetv.ChannelOrderVideo
import com.alex.hubplay.ui.livetv.ChannelOrderViewModel
import com.alex.hubplay.ui.livetv.LiveGuideRoute
import com.alex.hubplay.ui.livetv.LiveTvScreen
import com.alex.hubplay.ui.livetv.LiveTvShortcuts
import com.alex.hubplay.ui.livetv.LiveTvViewModel

/** TV en directo, su guía y el orden de los canales. */
internal fun NavGraphBuilder.liveTvRoutes(nav: AppNav) {
    liveTvRoute(nav)
    liveGuideRoute(nav)
    channelOrderRoute(nav)
}

/** Lista de canales. */
private fun NavGraphBuilder.liveTvRoute(nav: AppNav) {
    composable(Route.LiveTv.path) {
        val vm = viewModel<LiveTvViewModel>(
            factory = LiveTvViewModel.factory(
                nav.container.liveTvRepository,
                nav.container.channelOrderStore,
                nav.container.meEventsStream,
            ),
        )
        LiveTvScreen(
            viewModel       = vm,
            authState       = nav.authState(),
            okHttpClient    = nav.container.http.main,
            onPlayChannel   = nav::playChannel,
            onTabSelected   = nav::navigateToTab,
            shortcuts       = LiveTvShortcuts(
                onOpenGuide       = { nav.navController.navigate(Route.LiveGuide.path) },
                onReorderChannels = nav::openChannelOrder,
                onOpenSettings    = nav::openSettings,
            ),
        )
    }
}

/** Comparte el ViewModel de TV en directo (mismo filtro y la EPG ya descargada). */
private fun NavGraphBuilder.liveGuideRoute(nav: AppNav) {
    // Comparte el ViewModel de TV en directo (mismo filtro y la EPG ya
    // descargada); si se restaura sin esa entrada, crea uno propio.
    composable(Route.LiveGuide.path) { entry ->
        val owner = remember(entry) {
            runCatching { nav.navController.getBackStackEntry(Route.LiveTv.path) }.getOrNull() ?: entry
        }
        val vm = viewModel<LiveTvViewModel>(
            viewModelStoreOwner = owner,
            factory = LiveTvViewModel.factory(
                nav.container.liveTvRepository,
                nav.container.channelOrderStore,
                nav.container.meEventsStream,
            ),
        )
        nav.Shell(Tab.LiveTv) {
            LiveGuideRoute(viewModel = vm, onPlayChannel = nav::playChannel)
        }
    }
}

/** Ordenar y ocultar canales. */
private fun NavGraphBuilder.channelOrderRoute(nav: AppNav) {
    composable(Route.ChannelOrder.path) {
        val vm = viewModel<ChannelOrderViewModel>(
            factory = ChannelOrderViewModel.factory(
                nav.container.liveTvRepository,
                nav.container.channelOrderStore,
                nav.container.tokenStore,
            ),
        )
        val auth = nav.authState()
        nav.Shell(Tab.LiveTv) {
            ChannelOrderScreen(
                viewModel = vm,
                video     = remember(auth) { ChannelOrderVideo(auth, nav.container.http.main) },
                onBack    = nav::back,
            )
        }
    }
}
