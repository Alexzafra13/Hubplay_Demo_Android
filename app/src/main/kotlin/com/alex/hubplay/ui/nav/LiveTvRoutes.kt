package com.alex.hubplay.ui.nav

import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.livetv.ChannelOrderScreen
import com.alex.hubplay.ui.livetv.ChannelOrderVideo
import com.alex.hubplay.ui.livetv.ChannelOrderViewModel
import com.alex.hubplay.ui.livetv.LiveTvScreen
import com.alex.hubplay.ui.livetv.LiveTvShortcuts
import com.alex.hubplay.ui.livetv.LiveTvViewModel

/** TV en directo y el orden de los canales. */
internal fun NavGraphBuilder.liveTvRoutes(nav: AppNav) {
    liveTvRoute(nav)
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
                onReorderChannels = nav::openChannelOrder,
                onOpenSettings    = nav::openSettings,
            ),
        )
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
