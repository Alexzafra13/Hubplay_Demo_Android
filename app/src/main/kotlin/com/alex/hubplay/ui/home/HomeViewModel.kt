package com.alex.hubplay.ui.home

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeLoad
import com.alex.hubplay.data.HomeLoader
import com.alex.hubplay.data.HomeLoaders
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.MeEvent
import com.alex.hubplay.data.TimeSource
import com.alex.hubplay.data.attempt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Inicio: qué rails hay ([ui]), qué título manda arriba ([focusedItem]) y su
 * tráiler ([trailerInfo]). Cómo se piden los rails lo sabe [HomeLoaders].
 */
@OptIn(FlowPreview::class)
class HomeViewModel(
    private val repository: HomeRepository,
    private val events:     Flow<MeEvent>,
    private val loaders:    HomeLoaders = HomeLoaders(HomeLoader(repository)),
    /** Rails opcionales que el perfil activó en Ajustes → Inicio. */
    optionalRails:          Flow<Set<HomeRailType>> = flowOf(emptySet()),
    private val clock:      TimeSource = TimeSource.SYSTEM,
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeUiState(isLoading = true))
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    /**
     * La tarjeta con foco sale dos veces: enseguida para el título y el fondo
     * ([focusedItem]) y con más calma para el tráiler, que al pasar deprisa
     * por un rail no debe pedirse por cada tarjeta.
     */
    private val focusBus = MutableSharedFlow<Content>(extraBufferCapacity = 16)

    private val _focusedItem = MutableStateFlow<Content?>(null)
    val focusedItem: StateFlow<Content?> = _focusedItem.asStateFlow()

    private val trailers = HomeTrailers(repository)
    val trailerInfo: StateFlow<TrailerInfo?> get() = trailers.info

    private var optional = emptySet<HomeRailType>()
    private var loadJob: Job? = null

    /** Cuándo contestó el servidor por última vez con Inicio entero; 0 = nunca. */
    private var loadedAtMs = 0L

    init {
        observeSettings(optionalRails)
        observeFocus()
        observeServerEvents()
        repository.trash?.deleted
            ?.onEach { id -> _ui.update { it.copy(data = it.data.without(id)) } }
            ?.launchIn(viewModelScope)
    }

    /** Carga al entrar y cada vez que Ajustes → Inicio cambia el orden o los rails activados. */
    private fun observeSettings(optionalRails: Flow<Set<HomeRailType>>) {
        combine(optionalRails.distinctUntilChanged(), repository.layoutVersion) { rails, _ -> rails }
            .onEach {
                optional = it
                refresh()
            }
            .launchIn(viewModelScope)
    }

    private fun observeFocus() {
        focusBus
            .debounce(HERO_DEBOUNCE_MS)
            .onEach { _focusedItem.value = it }
            .launchIn(viewModelScope)
        viewModelScope.launch {
            focusBus.debounce(TRAILER_DEBOUNCE_MS).distinctUntilChangedBy { it.id }.collectLatest(trailers::show)
        }
    }

    /** Se ha visto algo (aquí o en otro aparato): cambian Continuar viendo y A continuación. */
    private fun observeServerEvents() {
        events
            .filter { it is MeEvent.ProgressUpdated || it is MeEvent.PlayedToggled }
            .debounce(EVENTS_DEBOUNCE_MS)
            // Un evento prueba que el servidor contesta: si no lo hizo al cargar, se pide todo.
            .onEach { if (loadedAtMs == 0L) refresh() else reload(PROGRESS_RAILS) }
            .launchIn(viewModelScope)
    }

    fun refresh() {
        loadJob?.cancel()
        _ui.update { it.copy(isLoading = it.data.visible.isEmpty(), error = null) }
        loadJob = viewModelScope.launch { loaders.load(optional, _ui.value.data).collect(::show) }
    }

    private fun show(load: HomeLoad) {
        val empty = load.data.visible.isEmpty()
        if (load.done && load.serverAnswered) loadedAtMs = clock.nowMs()
        _ui.value = HomeUiState(
            isLoading = empty && !load.done,
            data      = load.data,
            error     = if (empty && load.done) nothingToShow(load.serverAnswered) else null,
        )
    }

    private fun nothingToShow(serverAnswered: Boolean): String = if (serverAnswered) {
        "Tu servidor aún no tiene nada que ver. Añade una biblioteca desde la web de HubPlay."
    } else {
        "No se pudo cargar el contenido. Comprueba tu conexión e inténtalo de nuevo."
    }

    /**
     * Inicio vuelve a la vista (de una ficha, del reproductor o de tener la
     * tele apagada). Si lleva rato sin pedirse se renueva entero; si no, solo
     * lo de los amigos, que no avisa por eventos.
     */
    fun onShown() {
        // La primera carga la lanza [observeSettings], en cuanto sabe qué rails pedir.
        if (loadJob?.isActive != false) return
        if (clock.nowMs() - loadedAtMs > STALE_AFTER_MS) refresh() else reload(setOf(HomeRailType.SharedContinue))
    }

    private fun reload(types: Set<HomeRailType>) {
        viewModelScope.launch {
            val fresh = loaders.reload(types, _ui.value.data)
            _ui.update { it.copy(data = it.data.with(fresh)) }
        }
    }

    /**
     * Quita [item] de Continuar viendo: optimista (desaparece ya) y, si el
     * servidor falla, vuelve a su sitio. El SSE de vuelta solo confirma.
     */
    fun removeFromContinueWatching(item: Content) {
        val before = _ui.value.data.rail(HomeRailType.ContinueWatching) ?: return
        val after = before.copy(items = before.items.filterNot { it.id == item.id })
        if (after == before) return
        replaceRail(after)
        viewModelScope.launch {
            attempt { repository.removeFromContinueWatching(item.id) }.onFailure { err ->
                Log.w(TAG, "remove from continue watching ${item.id}: ${err.message}")
                replaceRail(before)
            }
        }
    }

    private fun replaceRail(rail: HomeRailContent) = _ui.update { it.copy(data = it.data.with(listOf(rail))) }

    private val _trailerCurrentTimeSec = MutableStateFlow(0L)
    val trailerCurrentTimeSec: StateFlow<Long> = _trailerCurrentTimeSec.asStateFlow()

    fun onTrailerTimeUpdate(sec: Long) { _trailerCurrentTimeSec.value = sec }

    /** Tarjeta enfocada en un rail: manda en el hero (y, con calma, en el tráiler). */
    fun onCardFocused(item: Content) {
        focusBus.tryEmit(item)
    }

    /** Dónde estaba el foco al salir de Inicio; se lee al volver. No se observa. */
    var focusSnapshot: HomeFocusSnapshot = HomeFocusSnapshot()

    companion object {
        private const val TAG = "HomeViewModel"

        private const val HERO_DEBOUNCE_MS    = 150L
        private const val TRAILER_DEBOUNCE_MS = 500L
        private const val EVENTS_DEBOUNCE_MS  = 2_000L
        private const val STALE_AFTER_MS      = 10 * 60_000L

        private val PROGRESS_RAILS = setOf(HomeRailType.ContinueWatching, HomeRailType.NextUp)

        fun factory(
            repository:    HomeRepository,
            events:        Flow<MeEvent>,
            loaders:       HomeLoaders,
            optionalRails: Flow<Set<HomeRailType>>,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(repository, events, loaders, optionalRails) as T
        }
    }
}

@Immutable
data class HomeUiState(
    val isLoading: Boolean  = false,
    val data:      HomeData = HomeData(),
    val error:     String?  = null,
)

/** El rail que tenía el foco y, en cada rail, su última tarjeta enfocada (ids). */
@Immutable
data class HomeFocusSnapshot(
    val railId:       String? = null,
    val itemIdByRail: Map<String, String> = emptyMap(),
)
