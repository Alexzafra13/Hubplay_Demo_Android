package com.alex.hubplay.ui.explore

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineEpisode
import com.alex.hubplay.data.OnlineMeta
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineProgressTarget
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.ui.player.OnlinePlayback
import com.alex.hubplay.ui.series.SeriesData
import com.alex.hubplay.ui.series.SeriesResumeResolver
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Ficha online: `/addons/meta` (título traducido, reparto, relacionadas,
 * episodios) y por dónde vas (`/me/online/progress`). Las fuentes no se
 * piden aquí: las pide el reproductor al pulsar Reproducir.
 */
class OnlineDetailViewModel(
    private val repository: OnlineRepository,
    private val type:       String,
    private val id:         String,
) : ViewModel() {

    private val _ui = MutableStateFlow(OnlineDetailUiState(isLoading = true))
    val ui: StateFlow<OnlineDetailUiState> = _ui.asStateFlow()

    init { load() }

    fun load() {
        _ui.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            // Con el id de la ruta: si es de TMDb, el progreso va con el de
            // IMDb que da la ficha, y se vuelve a pedir con ese.
            val early = async { runCatching { repository.progress(type, id) }.getOrNull() }
            val meta = runCatching { repository.meta(type, id) }
                .onFailure { Log.w(TAG, "meta $type/$id failed: ${it.message}") }
                .getOrNull()
            val progress = if (meta != null && meta.title.id != id) {
                early.cancel()
                runCatching { repository.progress(meta.title.type, meta.title.id) }.getOrNull()
            } else {
                early.await()
            }
            val seasons = meta?.episodes.orEmpty().map { it.season }.distinct().sortedWith(SEASON_ORDER)
            _ui.update {
                it.copy(
                    isLoading      = false,
                    meta           = meta,
                    progress       = progress,
                    selectedSeason = it.selectedSeason ?: firstSeason(seasons),
                )
            }
        }
    }

    /** Al volver del reproductor la posición ha cambiado. */
    fun refreshProgress() {
        val title = _ui.value.meta?.title ?: return
        viewModelScope.launch {
            runCatching { repository.progress(title.type, title.id) }
                .onSuccess { p -> _ui.update { it.copy(progress = p) } }
        }
    }

    fun selectSeason(seasonId: String) {
        val number = seasonId.removePrefix(SEASON_PREFIX).toIntOrNull() ?: return
        _ui.update { it.copy(selectedSeason = number) }
    }

    /** Película: desde [resumeSec]. */
    fun movieRequest(resumeSec: Long): OnlinePlayRequest? {
        val meta = _ui.value.meta ?: return null
        val t = meta.title
        return OnlinePlayRequest(
            type        = t.type,
            streamId    = t.id,
            target      = OnlineProgressTarget(
                type         = t.type,
                titleId      = t.id,
                title        = t.title,
                posterPath   = serverPath(t.posterUrl),
                backdropPath = serverPath(t.backdropUrl),
            ),
            resumeSec   = resumeSec,
            subtitle    = t.year?.toString(),
            backdropUrl = t.backdropUrl ?: t.posterUrl,
        )
    }

    /** Un episodio; el siguiente (por temporada y número) es el que toca al acabarlo. */
    fun episodeRequest(episodeId: String, resumeSec: Long): OnlinePlayRequest? {
        val state = _ui.value
        val meta = state.meta ?: return null
        val ordered = meta.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val index = ordered.indexOfFirst { it.id == episodeId }.takeIf { it >= 0 } ?: return null
        val episode = ordered[index]
        val label = OnlinePlayback.episodeCode(episode.season, episode.episode)
        val t = meta.title
        // Misma serie: la release que sonaba si es el episodio guardado.
        val binge = state.progress?.takeIf { it.episodeId == episodeId }?.bingeGroup
        return OnlinePlayRequest(
            type        = t.type,
            streamId    = episode.id,
            target      = OnlineProgressTarget(
                type         = t.type,
                titleId      = t.id,
                episodeId    = episode.id,
                episodeLabel = label,
                title        = t.title,
                posterPath   = serverPath(t.posterUrl),
                backdropPath = serverPath(t.backdropUrl),
            ),
            resumeSec   = resumeSec,
            subtitle    = listOf(label, episode.title).filter { it.isNotBlank() }.joinToString(" · "),
            backdropUrl = episode.thumbUrl ?: t.backdropUrl ?: t.posterUrl,
            preferBinge = binge,
            nextEpisode = ordered.getOrNull(index + 1)?.takeIf { it.season != 0 || episode.season == 0 },
        )
    }

    companion object {
        private const val TAG = "OnlineDetailViewModel"
        internal const val SEASON_PREFIX = "season-"

        /** Especiales (0) al final, como hace la web. */
        private val SEASON_ORDER = compareBy<Int> { if (it == 0) Int.MAX_VALUE else it }

        private fun firstSeason(seasons: List<Int>): Int? = seasons.firstOrNull { it >= 1 } ?: seasons.firstOrNull()

        /** El servidor solo acepta en el progreso sus rutas de imagen (`/api/v1/addons/image/…`). */
        private fun serverPath(url: String?): String? = url?.let {
            val at = it.indexOf("/api/v1/addons/image/")
            if (at >= 0) it.substring(at) else null
        }

        fun factory(repository: OnlineRepository, type: String, id: String) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = OnlineDetailViewModel(repository, type, id) as T
        }
    }
}

@Immutable
data class OnlineDetailUiState(
    val isLoading:      Boolean = false,
    val meta:           OnlineMeta? = null,
    val progress:       OnlineProgress? = null,
    val selectedSeason: Int? = null,
) {
    /** Película a medias: desde dónde seguir (0 = desde el principio). */
    val movieResumeSec: Long get() = progress?.takeIf { it.episodeId == null }?.positionSec ?: 0L

    /** Lo que pinta el panel de episodios de una serie propia. */
    fun seriesData(seasonLabel: (Int) -> String): SeriesData? {
        val meta = meta ?: return null
        val seriesId = meta.title.key
        val bySeason = meta.episodes.groupBy { it.season }
        val seasons = bySeason.keys.sortedBy { if (it == 0) Int.MAX_VALUE else it }
        val episodes = bySeason.mapKeys { (n, _) -> seasonId(n) }
            .mapValues { (_, eps) -> eps.sortedBy { it.episode }.map { it.asEpisode(seriesId, progress) } }
        val saved = progress?.episodeId?.let { epId -> episodes.values.flatten().firstOrNull { it.id == epId } }
        val selected = selectedSeason?.let(::seasonId)
        return SeriesData(
            series             = Content.Series(
                id          = seriesId,
                title       = meta.title.title,
                posterUrl   = meta.title.posterUrl,
                backdropUrl = meta.title.backdropUrl,
                overview    = meta.title.overview,
                year        = meta.title.year,
            ),
            seasons            = seasons.map { n ->
                Content.Season(id = seasonId(n), title = seasonLabel(n), parentId = seriesId, seasonNumber = n)
            },
            episodesBySeasonId = episodes,
            selectedSeasonId   = selected,
            resume             = SeriesResumeResolver.resolve(
                seriesId            = seriesId,
                continueWatching    = listOfNotNull(saved?.takeIf { it.resumePosSec > 0 }),
                nextUp              = listOfNotNull(saved?.takeIf { it.resumePosSec == 0L }),
                firstSeasonEpisodes = selected?.let { episodes[it] }.orEmpty(),
            ),
        )
    }

    private fun seasonId(n: Int) = "${OnlineDetailViewModel.SEASON_PREFIX}$n"
}

private fun OnlineEpisode.asEpisode(seriesId: String, progress: OnlineProgress?): Content.Episode {
    val mine = progress?.takeIf { it.episodeId == id }
    return Content.Episode(
        id            = id,
        title         = title.ifBlank { "E$episode" },
        overview      = overview,
        posterUrl     = thumbUrl,
        seriesId      = seriesId,
        seasonNumber  = season,
        episodeNumber = episode,
        resumePosSec  = mine?.positionSec ?: 0L,
        durationSec   = mine?.durationSec ?: 0L,
        progressPct   = mine?.progressPct ?: 0f,
    )
}
