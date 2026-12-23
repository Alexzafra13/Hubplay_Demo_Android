package com.alex.hubplay.ui.series

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.ui.friendlyError
import com.alex.hubplay.ui.metadata.ItemMetadataController
import com.alex.hubplay.ui.metadata.MetadataToolsState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * Ficha de serie: datos (`/items/{id}`), temporadas y sus episodios
 * (`/items/{id}/children`) y qué pone Reproducir ([SeriesResumeResolver]).
 */
class SeriesViewModel(
    private val repository: HomeRepository,
    private val seriesId:   String,
) : ViewModel() {

    private val _ui = MutableStateFlow(SeriesUiState(isLoading = true))
    val ui: StateFlow<SeriesUiState> = _ui.asStateFlow()

    /** Permiso + Actualizar metadatos + Identificar (mismo flujo que Detalle). */
    val tools = ItemMetadataController(viewModelScope, repository, seriesId) { reloadSeries() }
    val toolsState: StateFlow<MetadataToolsState> get() = tools.state

    init {
        load()
        tools.loadPermissions()
    }

    /** Recarga silenciosa de la serie tras cambiar sus metadatos. */
    private fun reloadSeries() {
        viewModelScope.launch {
            runCatching { repository.fetchItemDetail(seriesId) }
                .onSuccess { item ->
                    val series = item as? Content.Series ?: return@onSuccess
                    val data = _ui.value.data ?: return@onSuccess
                    _ui.value = _ui.value.copy(data = data.copy(series = series))
                }
        }
    }

    /** "Más como esto" — best-effort; sin recomendaciones el rail no aparece. */
    private fun loadRelated() {
        viewModelScope.launch {
            runCatching { repository.fetchRecommendations(seriesId) }
                .onSuccess { related -> _ui.update { it.copy(related = related) } }
        }
    }

    fun load() {
        _ui.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            fetch()
            loadRelated()
        }
    }

    /**
     * Al volver del reproductor: por dónde vas y qué has visto ha cambiado.
     * Sin spinner; si falla se queda lo que había. La primera vez (aún sin
     * datos) no hace nada: ya está cargando.
     */
    fun refresh() {
        if (_ui.value.data == null) return
        viewModelScope.launch { fetch() }
    }

    /** Serie, temporadas y por dónde vas; se abre en la temporada que toca. */
    private suspend fun fetch(): Unit = supervisorScope {
        val seriesDef  = async { runCatching { repository.fetchItemDetail(seriesId) } }
        val seasonsDef = async { runCatching { repository.fetchChildren(seriesId) } }
        val cwDef      = async { optional("continueWatching") { repository.fetchContinueWatching() } }
        val nextUpDef  = async { optional("nextUp") { repository.fetchNextUp() } }

        val failure = seriesDef.await().exceptionOrNull() ?: seasonsDef.await().exceptionOrNull()
        if (failure != null) {
            Log.w(TAG, "load $seriesId", failure)
            _ui.update {
                it.copy(
                    isLoading = false,
                    error     = if (it.data == null) friendlyError(failure, "No se pudo cargar la serie") else null,
                )
            }
            return@supervisorScope
        }

        val seasons = seasonsDef.await().getOrDefault(emptyList())
            .filterIsInstance<Content.Season>()
            .sortedBy { it.seasonNumber ?: Int.MAX_VALUE }
        val current = SeriesResumeResolver.current(seriesId, cwDef.await(), nextUpDef.await())
        val season = seasons.firstOrNull { it.seasonNumber != null && it.seasonNumber == current?.seasonNumber }
            ?: firstRegularSeason(seasons)
        val episodes = season?.let { episodesOf(it.id) }.orEmpty()
        _ui.update { ui ->
            ui.copy(
                isLoading = false,
                error     = null,
                data      = SeriesData(
                    series             = seriesDef.await().getOrNull() as? Content.Series,
                    seasons            = seasons,
                    episodesBySeasonId = ui.data?.episodesBySeasonId.orEmpty() + episodes,
                    selectedSeasonId   = season?.id,
                    resume             = current ?: SeriesResumeResolver.start(episodes.values.flatten()),
                ),
            )
        }
        fetchOtherSeasons(seasons.filter { it.id != season?.id })
    }

    /**
     * Los episodios del resto, con la ficha ya pintada: el selector de
     * temporadas dice cuántos tiene cada una. Una que falle se queda sin
     * número y se vuelve a pedir al abrirla.
     */
    private suspend fun fetchOtherSeasons(seasons: List<Content.Season>) = supervisorScope {
        seasons.map { season -> async { episodesOf(season.id) } }.awaitAll().forEach(::addEpisodes)
    }

    /** Los episodios de una temporada, en orden y bajo su id; vacío si no se pudieron pedir. */
    private suspend fun episodesOf(seasonId: String): Map<String, List<Content.Episode>> =
        runCatching { repository.fetchChildren(seasonId) }
            .onFailure { Log.w(TAG, "episodes of $seasonId", it) }
            .map { children ->
                val episodes = children.filterIsInstance<Content.Episode>()
                mapOf(seasonId to episodes.sortedBy { it.episodeNumber ?: Int.MAX_VALUE })
            }
            .getOrDefault(emptyMap())

    private fun addEpisodes(episodes: Map<String, List<Content.Episode>>) = _ui.update { ui ->
        ui.copy(data = ui.data?.let { it.copy(episodesBySeasonId = it.episodesBySeasonId + episodes) })
    }

    /** Lo que mejora la ficha pero no hace falta para pintarla. */
    private suspend fun <T> optional(label: String, block: suspend () -> List<T>): List<T> =
        runCatching { block() }
            .onFailure { Log.w(TAG, label, it) }
            .getOrDefault(emptyList())

    /**
     * Toggle the favourite flag on the series itself. Episodes and
     * seasons share the same series-level heart — semantically a user
     * "favourites Breaking Bad", not "favourites S03E07". Optimistic
     * with a revert on failure, same pattern as DetailViewModel.
     */
    fun toggleFavorite() {
        val current = _ui.value.data?.series ?: return
        val optimistic = current.copy(isFavorite = !current.isFavorite)
        _ui.value = _ui.value.copy(
            data = _ui.value.data?.copy(series = optimistic),
        )
        viewModelScope.launch {
            runCatching { repository.toggleItemFavorite(current.id) }
                .onSuccess { actual ->
                    val data = _ui.value.data ?: return@launch
                    _ui.value = _ui.value.copy(
                        data = data.copy(series = optimistic.copy(isFavorite = actual)),
                    )
                }
                .onFailure {
                    val data = _ui.value.data ?: return@launch
                    _ui.value = _ui.value.copy(data = data.copy(series = current))
                }
        }
    }

    /**
     * User picked a different season. If we don't have those episodes
     * cached yet, fetch them; otherwise just flip the selection.
     */
    fun selectSeason(seasonId: String) {
        val current = _ui.value.data ?: return
        if (current.selectedSeasonId == seasonId) return

        // Optimistically flip selection so the UI feels responsive even
        // while episodes are loading.
        _ui.value = _ui.value.copy(
            data = current.copy(selectedSeasonId = seasonId),
        )

        if (current.episodesBySeasonId.containsKey(seasonId)) return

        // Si falla se da por vacía: la pantalla lo dice en vez de esperar siempre.
        viewModelScope.launch { addEpisodes(mapOf(seasonId to emptyList<Content.Episode>()) + episodesOf(seasonId)) }
    }

    /** La temporada que se abre por defecto: la 1 (o la primera "normal"), no Especiales. */
    private fun firstRegularSeason(seasons: List<Content.Season>): Content.Season? =
        seasons.firstOrNull { (it.seasonNumber ?: 0) >= 1 } ?: seasons.firstOrNull()

    companion object {
        private const val TAG = "SeriesViewModel"

        fun factory(repository: HomeRepository, seriesId: String) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SeriesViewModel(repository, seriesId) as T
                }
            }
    }
}

@Immutable
data class SeriesUiState(
    val isLoading: Boolean       = false,
    val data:      SeriesData?   = null,
    val error:     String?       = null,
    /** Recomendaciones ("Más como esto"), rail bajo el reparto. */
    val related:   List<Content> = emptyList(),
)

@Immutable
data class SeriesData(
    val series:             Content.Series?,
    val seasons:            List<Content.Season>,
    val episodesBySeasonId: Map<String, List<Content.Episode>>,
    val selectedSeasonId:   String?,
    val resume:             SeriesResumeTarget,
)
