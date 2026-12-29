package com.alex.hubplay.ui.catalog

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.attempt
import com.alex.hubplay.data.savedThenFresh
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the Películas / Series screens with offset-based pagination.
 *
 * The initial load fetches [PAGE_SIZE] items; scrolling near the bottom
 * of the grid triggers [loadMore] which appends the next page. The grid
 * grows until the backend returns an empty page (end of catalogue) or an
 * error occurs.
 */
class CatalogViewModel(
    private val repository: HomeRepository,
    private val source:     Source,
) : ViewModel() {

    enum class Source { Movies, Series }

    private val type = when (source) {
        Source.Movies -> "movie"
        Source.Series -> "series"
    }

    private val _ui = MutableStateFlow(CatalogUiState(isLoading = true))
    val ui: StateFlow<CatalogUiState> = _ui.asStateFlow()

    private var currentOffset = 0
    private var firstPageSize = 0
    private var hasMore = true

    init {
        load()
        repository.trash?.deleted?.onEach(::removeDeleted)?.launchIn(viewModelScope)
    }

    fun load() {
        currentOffset = 0
        firstPageSize = 0
        hasMore = true
        _ui.value = CatalogUiState(isLoading = true)
        viewModelScope.launch {
            savedThenFresh(repository.saved, repository) { page(offset = 0) }
                .catch { err ->
                    Log.w(TAG, "load($source) failed", err)
                    // Con lo guardado a la vista, se queda; sin nada, se dice.
                    if (_ui.value.items.isEmpty()) {
                        _ui.value = CatalogUiState(error = friendlyError(err, "No se pudo cargar el contenido"))
                    }
                }
                .collect(::showFirstPage)
        }
    }

    /**
     * La primera página, guardada o recién llegada. Si entre una y otra ya se
     * han pedido más, se quedan detrás: la rejilla no encoge bajo el foco.
     */
    private fun showFirstPage(items: List<Content>) {
        val more = _ui.value.items.drop(firstPageSize)
        firstPageSize = items.size
        currentOffset = items.size + more.size
        // Solo una página vacía marca el final: el servidor puede
        // devolver menos de lo pedido (tope de `limit`) sin ser la última.
        hasMore = items.isNotEmpty()
        _ui.update { ui ->
            CatalogUiState(
                items         = (items + more).distinctBy { it.id },
                canLoadMore   = hasMore,
                isLoadingMore = ui.isLoadingMore,
            )
        }
    }

    private fun removeDeleted(id: String) {
        if (_ui.value.items.none { it.id == id }) return
        currentOffset-- // el servidor ya tampoco la cuenta
        firstPageSize = minOf(firstPageSize, currentOffset)
        _ui.update { ui -> ui.copy(items = ui.items.filterNot { it.id == id }) }
    }

    private suspend fun HomeRepository.page(offset: Int): List<Content> = fetchCatalogue(
        type      = type,
        limit     = PAGE_SIZE,
        offset    = offset,
        sortBy    = SORT_BY,
        sortOrder = SORT_ORDER,
    )

    fun loadMore() {
        if (!hasMore || _ui.value.isLoadingMore || _ui.value.isLoading) return
        _ui.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            attempt { repository.page(currentOffset) }.onSuccess { newItems ->
                currentOffset += newItems.size
                hasMore = newItems.isNotEmpty()
                _ui.update {
                    it.copy(
                        // La rejilla usa `id` como key: un duplicado entre
                        // páginas (ítem que cambia de posición mientras
                        // paginamos) abortaría el proceso.
                        items = (it.items + newItems).distinctBy { item -> item.id },
                        isLoadingMore = false,
                        canLoadMore = hasMore,
                    )
                }
            }.onFailure { err ->
                Log.w(TAG, "loadMore($source, offset=$currentOffset) failed", err)
                _ui.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    companion object {
        private const val TAG = "CatalogViewModel"
        private const val PAGE_SIZE = 120

        // Orden alfabético: el paso rápido (mantener ↑/↓) enseña la letra
        // por la que vas, y eso solo tiene sentido si la rejilla va de la A
        // a la Z. Antes era "añadido recientemente", que ya tiene su rail en
        // Inicio.
        private const val SORT_BY    = "sort_title"
        private const val SORT_ORDER = "asc"

        fun factory(repository: HomeRepository, source: Source) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return CatalogViewModel(repository, source) as T
                }
            }
    }
}

@androidx.compose.runtime.Immutable
data class CatalogUiState(
    val isLoading:     Boolean         = false,
    val isLoadingMore: Boolean         = false,
    val canLoadMore:   Boolean         = false,
    val items:         List<Content>   = emptyList(),
    val error:         String?         = null,
)
