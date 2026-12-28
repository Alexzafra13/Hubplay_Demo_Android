package com.alex.hubplay.ui.explore

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineRail
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.OnlineTitle
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Explorar: lo online del servidor (Descubrir en la web). Arriba "Seguir
 * viendo" online; luego las filas trending/new/top y una fila por cada
 * lista de cada fuente ("Popular en Netflix", los catálogos de los
 * add-ons). Las listas llegan sin títulos: cada fila se pide al acercarse
 * a la pantalla ([ensureList]), así un add-on lento no frena el resto.
 * Con texto, busca en los catálogos (lo que existe; si se puede ver se
 * sabe al abrir la ficha).
 */
class ExploreViewModel(private val repository: OnlineRepository) : ViewModel() {

    private val _ui = MutableStateFlow(ExploreUiState(isLoading = true))
    val ui: StateFlow<ExploreUiState> = _ui.asStateFlow()

    private var loadJob: Job? = null
    private var continueJob: Job? = null

    /** Como mucho unas pocas listas a la vez: cada una es una petición a un add-on. */
    private val listPermits = Semaphore(LIST_CONCURRENCY)
    private val requestedLists = mutableSetOf<String>()

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        requestedLists.clear()
        _ui.update { it.copy(isLoading = true, error = null, listRails = emptyMap()) }
        loadJob = viewModelScope.launch {
            val cw = async { runCatching { repository.continueWatching() }.getOrDefault(emptyList()) }
            val home = runCatching { repository.home() }
            home.onSuccess { h ->
                _ui.update {
                    it.copy(
                        isLoading        = false,
                        rails            = h.rails,
                        lists            = h.lists.filterNot { l -> l.defaultHidden },
                        continueWatching = cw.await(),
                    )
                }
            }.onFailure { err ->
                Log.w(TAG, "online home failed", err)
                _ui.update {
                    it.copy(isLoading = false, continueWatching = cw.await(), error = "No se pudieron cargar los catálogos online.")
                }
            }
        }
    }

    /** Al volver de la ficha o del reproductor: solo "Seguir viendo" cambia. */
    fun refreshContinueWatching() {
        if (_ui.value.isLoading) return
        continueJob?.cancel()
        continueJob = viewModelScope.launch {
            runCatching { repository.continueWatching() }
                .onSuccess { cw -> _ui.update { it.copy(continueWatching = cw) } }
        }
    }

    /** La fila de una lista se acerca a la pantalla: se pide su primera página (una vez). */
    fun ensureList(list: OnlineList) {
        if (!requestedLists.add(list.key)) return
        _ui.update { it.copy(listRails = it.listRails + (list.key to ListRail(isLoading = true))) }
        viewModelScope.launch {
            val result = listPermits.withPermit { runCatching { repository.listPage(list, limit = RAIL_LIMIT) } }
            val rail = result.fold(
                onSuccess = { ListRail(items = it.items) },
                onFailure = {
                    Log.w(TAG, "list ${list.key} failed: ${it.message}")
                    ListRail(failed = true)
                },
            )
            _ui.update { it.copy(listRails = it.listRails + (list.key to rail)) }
        }
    }

    companion object {
        private const val TAG = "ExploreViewModel"
        private const val RAIL_LIMIT = 20
        private const val LIST_CONCURRENCY = 3

        fun factory(repository: OnlineRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ExploreViewModel(repository) as T
        }
    }
}

@Immutable
data class ListRail(
    val items:     List<OnlineTitle> = emptyList(),
    val isLoading: Boolean = false,
    val failed:    Boolean = false,
)

@Immutable
data class ExploreUiState(
    val isLoading:        Boolean = false,
    val error:            String? = null,
    val continueWatching: List<OnlineProgress> = emptyList(),
    val rails:            List<OnlineRail> = emptyList(),
    val lists:            List<OnlineList> = emptyList(),
    /** Primera página de cada lista ya pedida, por [OnlineList.key]. */
    val listRails:        Map<String, ListRail> = emptyMap(),
) {
    val isEmpty: Boolean get() = !isLoading && error == null && continueWatching.isEmpty() && rails.isEmpty() && lists.isEmpty()
}
