package com.alex.hubplay.screenshots

import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.api.dto.OnlineHomeDto
import com.alex.hubplay.data.api.dto.OnlineListDto
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import com.alex.hubplay.ui.home.HomeActions
import com.squareup.moshi.Moshi

/** Inicio sin navegación: elegir algo no lleva a ningún sitio. */
internal fun sampleHomeActions() = HomeActions(
    onOpenItem      = { _, _ -> },
    onPlayItem      = { _, _ -> },
    onPlayChannel   = {},
    shared          = HomeActions.SharedActions(onOpen = {}, onPlay = { _, _ -> }),
    online          = HomeActions.OnlineActions(onOpen = { _, _ -> }, onResume = {}, onOpenList = {}),
    onNavigateToTab = {},
)

/** Lo de los add-ons en Inicio: tendencias, cine, plataformas y una lista de Trakt. */
internal object SampleOnline {
    private val names = listOf(
        "Horizonte", "La isla", "Ecos", "Tormenta", "Noche cerrada", "Raíces", "Cumbres", "Plata", "Marea", "Oscuro",
    )

    /** Diez títulos, cada lista empezando por uno distinto. */
    private fun titles(shift: Int) = names.indices.map { names[(it + shift) % names.size] }.map { name ->
        OnlineTitleDto(
            id = "tt-$name", type = "movie", title = name, year = 2024,
            overview = "Un título de los catálogos online del servidor, con la sinopsis traducida.",
            posterUrl = FakeArtwork.poster("tt-$name", name), backdropUrl = FakeArtwork.backdrop("tt-$name"),
            source = "online",
        )
    }

    private fun tmdb(id: String, name: String, platform: String? = null) =
        OnlineListDto(addon = "tmdb", addonName = "TMDb", type = "all", id = id, name = name, platform = platform, paged = true)

    private val platforms = listOf(
        "Netflix", "Prime Video", "Disney+", "Max", "Movistar Plus+", "Apple TV+", "SkyShowtime", "Filmin", "RTVE Play", "Atresplayer",
    )

    val api = FakeOnlineApi(
        home = OnlineHomeDto(
            lists = listOf(
                tmdb("trending", "Tendencias"),
                tmdb("now_playing", "En cartelera"),
                tmdb("upcoming", "Próximos estrenos"),
            ) + platforms.map { tmdb("provider:$it", "Popular en $it", platform = it) } +
                OnlineListDto(addon = "trakt", addonName = "Trakt", type = "movie", id = "watchlist", name = "Mi lista de Trakt"),
        ),
        lists = mapOf(
            "trending" to titles(0), "now_playing" to titles(3), "upcoming" to emptyList(),
            "provider:Netflix" to titles(5), "provider:Prime Video" to titles(7),
        ),
        continueWatching = listOf(
            OnlineProgressDto(
                type = "series", titleId = "tt-Oscuro", episodeId = "tt-Oscuro:1:2", episodeLabel = "T1 · E2", title = "Oscuro",
                posterUrl = FakeArtwork.poster("tt-Oscuro", "Oscuro"), backdropUrl = FakeArtwork.backdrop("tt-Oscuro"),
                position = 1200.0, duration = 3000.0, updatedAt = "2026-12-24T10:00:00Z",
            ),
        ),
    )

    fun repository() = OnlineRepository(api, api, Moshi.Builder().build(), { "https://hub.example" }, { "es" })
}
