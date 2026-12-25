package com.alex.hubplay.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.data.HomeRailsStore
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Ajustes → Inicio, en dos bloques:
 * - Principales (Continuar viendo, Lo último en cada biblioteca, En
 *   directo): mostrar u ocultar se guarda en el servidor
 *   (`PUT /me/home/layout`, por perfil). Cada cambio se aplica en pantalla
 *   al instante y se guarda detrás; si falla, vuelve a lo del servidor.
 * - Opcionales (A continuación, Tendencias, Porque viste…): se activan en
 *   esta tele por perfil ([HomeRailsStore]); por defecto apagados.
 *
 * El orden de Inicio es fijo (ver `homeRailsToShow`).
 */
class HomeLayoutViewModel(
    private val repository:  HomeRepository,
    optionalRails:           Flow<Set<HomeRailType>> = emptyFlow(),
    private val setOptional: suspend (HomeRailType, Boolean) -> Unit = { _, _ -> },
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeLayoutUiState())
    val ui: StateFlow<HomeLayoutUiState> = _ui.asStateFlow()

    init {
        optionalRails.onEach { enabled -> _ui.update { it.copy(optionalEnabled = enabled) } }.launchIn(viewModelScope)
        load()
    }

    fun load() {
        _ui.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            runCatching { repository.fetchHomeSections() }
                .onSuccess { sections -> _ui.update { it.copy(sections = sections, isLoading = false) } }
                .onFailure { err ->
                    _ui.update { it.copy(isLoading = false, error = friendlyError(err, "No se pudo cargar la configuración")) }
                }
        }
    }

    fun toggleVisible(id: String) = mutate { list ->
        list.map { if (it.id == id) it.copy(visible = !it.visible) else it }
    }

    fun toggleOptional(type: HomeRailType) {
        val enable = type !in _ui.value.optionalEnabled
        viewModelScope.launch { setOptional(type, enable) }
    }

    fun clearError() = _ui.update { it.copy(error = null) }

    private fun mutate(transform: (List<HomeSectionDto>) -> List<HomeSectionDto>) {
        val before = _ui.value.sections
        val next = transform(before)
        if (next == before) return
        _ui.update { it.copy(sections = next, error = null) }
        viewModelScope.launch {
            runCatching { repository.saveHomeSections(next) }
                .onSuccess { saved -> _ui.update { it.copy(sections = saved) } }
                .onFailure { err ->
                    _ui.update { it.copy(sections = before, error = friendlyError(err, "No se pudo guardar")) }
                }
        }
    }

    companion object {
        fun factory(repository: HomeRepository, store: HomeRailsStore) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeLayoutViewModel(repository, store.enabled, store::setEnabled) as T
        }
    }
}

@androidx.compose.runtime.Immutable
data class HomeLayoutUiState(
    val sections:        List<HomeSectionDto> = emptyList(),
    val optionalEnabled: Set<HomeRailType> = emptySet(),
    val isLoading:       Boolean = true,
    val error:           String? = null,
) {
    /**
     * Rails principales en el orden en que salen en Inicio. A continuación
     * y Tendencias del servidor no se listan aquí: son opcionales. Tampoco
     * los que solo pinta la web (las listas online), aunque se guardan.
     */
    val mainSections: List<HomeSectionDto>
        get() = sections
            .filter { it.type in MAIN_ORDER }
            .sortedBy { MAIN_ORDER.indexOf(it.type) }

    private companion object {
        val MAIN_ORDER = listOf("continue_watching", "latest_in_library", "live_now")
    }
}
