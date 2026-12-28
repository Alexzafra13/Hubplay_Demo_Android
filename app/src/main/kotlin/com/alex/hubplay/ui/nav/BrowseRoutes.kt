package com.alex.hubplay.ui.nav

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.catalog.CatalogScreen
import com.alex.hubplay.ui.catalog.CatalogViewModel
import com.alex.hubplay.ui.catalog.PortraitCatalogCard
import com.alex.hubplay.ui.collections.CollectionsViewModel
import com.alex.hubplay.ui.home.HomeActions
import com.alex.hubplay.ui.home.HomeScreen
import com.alex.hubplay.ui.home.HomeViewModel
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.search.SearchScreen
import com.alex.hubplay.ui.search.SearchSources
import com.alex.hubplay.ui.search.SearchViewModel

/** Lo que se abre desde el menú lateral, salvo TV y lo online. */
internal fun NavGraphBuilder.browseRoutes(nav: AppNav) {
    homeRoute(nav)
    catalogRoute(nav, Route.Movies, Tab.Movies, "Películas", CatalogViewModel.Source.Movies)
    catalogRoute(nav, Route.SeriesList, Tab.Series, "Series", CatalogViewModel.Source.Series)
    collectionsRoute(nav)
    searchRoute(nav)
}

/** Inicio. */
private fun NavGraphBuilder.homeRoute(nav: AppNav) {
    composable(Route.Home.path) {
        val viewModel = viewModel<HomeViewModel>(
            factory = HomeViewModel.factory(
                repository    = nav.container.homeRepository,
                events        = nav.container.meEventsStream.events(),
                loaders       = nav.container.homeLoaders,
                optionalRails = nav.container.homeRailsStore.enabled,
            ),
        )
        val actions = remember(viewModel) {
            HomeActions(
                onOpenItem      = { itemId, kind ->
                    // El tráiler que sonaba en Inicio sigue en la ficha.
                    nav.navController.navigate(itemRoute(itemId, kind, viewModel.trailerCurrentTimeSec.value))
                },
                onPlayItem      = nav::playItem,
                onPlayChannel   = nav::playChannel,
                onOpenShared    = nav::openShared,
                onPlayShared    = nav::playShared,
                onNavigateToTab = nav::navigateToTab,
                onOpenSettings  = nav::openSettings,
            )
        }
        HomeScreen(
            viewModel       = viewModel,
            actions         = actions,
            authState       = nav.authState(),
            okHttpClient    = nav.container.http.main,
            idleController  = nav.container.idleController,
        )
    }
}

/** Sagas. */
private fun NavGraphBuilder.collectionsRoute(nav: AppNav) {
    composable(Route.Collections.path) {
        val vm = viewModel<CollectionsViewModel>(
            factory = CollectionsViewModel.factory(nav.container.homeRepository),
        )
        // Misma pantalla que Películas/Series (rejilla, foco, paso rápido
        // por letras): antes tenía su propia rejilla y su tarjeta no
        // llegaba a enterarse del foco.
        val ui by vm.ui.collectAsState()
        // Recuperado al unificar con Películas: "5 películas" en la carátula.
        val res = LocalContext.current.resources
        val countLabel: (Int) -> String? = { n ->
            if (n > 0) res.getQuantityString(R.plurals.collection_movie_count, n, n) else null
        }
        val items = remember(ui.entries) {
            ui.entries.map { entry ->
                Content.Collection(
                    id          = entry.id,
                    title       = entry.name,
                    posterUrl   = entry.posterUrl,
                    backdropUrl = entry.backdropUrl,
                    subtitle    = countLabel(entry.itemCount),
                )
            }
        }
        CatalogScreen(
            selectedTab   = Tab.Collections,
            title         = stringResource(R.string.collections_title),
            items         = items,
            isLoading     = ui.isLoading,
            error         = ui.error,
            onRetry       = vm::load,
            onTabSelected = nav::navigateToTab,
            onSettings    = nav::openSettings,
            emptyText     = stringResource(R.string.collections_empty),
            cardContent   = { item -> PortraitCatalogCard(item) { id, _ -> nav.openCollection(id) } },
        )
    }
}

/** Buscar. */
private fun NavGraphBuilder.searchRoute(nav: AppNav) {
    composable(Route.Search.path) {
        val vm = viewModel<SearchViewModel>(
            factory = SearchViewModel.factory(nav.searchSources()),
        )
        SearchScreen(
            viewModel     = vm,
            onTabSelected = nav::navigateToTab,
            onOpen        = nav::openHit,
            onSettings    = nav::openSettings,
        )
    }
}

private fun AppNav.searchSources() = SearchSources(
    library  = { container.homeRepository.searchItems(it) },
    online   = container.onlineRepository::search,
    friends  = container.peersRepository::search,
    channels = { with(container.liveTvRepository) { fetchHubTvChannels() + fetchAllChannels() } },
    popular  = { container.onlineRepository.home().rails },
)

/** Películas o Series: la misma rejilla con otra fuente. */
private fun NavGraphBuilder.catalogRoute(nav: AppNav, route: Route, tab: Tab, title: String, source: CatalogViewModel.Source) {
    composable(route.path) {
        val vm = viewModel<CatalogViewModel>(factory = CatalogViewModel.factory(nav.container.homeRepository, source))
        val ui by vm.ui.collectAsState()
        CatalogScreen(
            selectedTab   = tab,
            title         = title,
            items         = ui.items,
            isLoading     = ui.isLoading,
            isLoadingMore = ui.isLoadingMore,
            canLoadMore   = ui.canLoadMore,
            error         = ui.error,
            onRetry       = vm::load,
            onLoadMore    = vm::loadMore,
            onTabSelected = nav::navigateToTab,
            onSettings    = nav::openSettings,
            cardContent   = { item -> PortraitCatalogCard(item, nav::openItem) },
        )
    }
}
