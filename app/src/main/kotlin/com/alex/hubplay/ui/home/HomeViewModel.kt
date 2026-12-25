package com.alex.hubplay.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.ContinueSources
import com.alex.hubplay.data.HomeData
import com.alex.hubplay.data.HomeOnline
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.MeEvent
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.homeRows
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@OptIn(FlowPreview::class)
class HomeViewModel(
    private val feed:       HomeFeed,
    private val eventsFlow: Flow<MeEvent>,
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeUiState(isLoading = true))
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    // DOS flows desde el mismo focusBus, con debounces distintos:
    //  - focusedItemForUi (150ms): drive heroItem + backdrop. Snappy.
    //  - focusedItem (500ms): drive trailer fetch + activate. Evita spam
    //    de loads cuando el usuario hace D-pad rápido por las cards.
    // Esta separación es lo que da el "feel" de Netflix/Prime: la UI
    // (cover + sinopsis) cambia casi al instante, el trailer espera a
    // que el foco se estabilice.
    private val _focusedItemForUi = MutableStateFlow<Content?>(null)
    val focusedItemForUi: StateFlow<Content?> = _focusedItemForUi.asStateFlow()

    private val _focusedItem = MutableStateFlow<Content?>(null)

    /**
     * Trailer info for the currently focused item. Fetched lazily when
     * the focused item changes and cached by item id so repeated
     * focuses on the same card don't re-fetch.
     */
    private val _trailerInfo = MutableStateFlow<TrailerInfo?>(null)
    val trailerInfo: StateFlow<TrailerInfo?> = _trailerInfo.asStateFlow()

    /**
     * Hero carousel slide index — selects which trending item the hero
     * region renders when focus is NOT on a rail card. ←/→ on the hero
     * Play button shifts the index; an idle timer auto-rotates every
     * 8s when the hero loses focus (matches web client behaviour, see
     * web/src/components/home/HeroBanner.tsx).
     */
    private val _heroSlideIndex = MutableStateFlow(0)
    val heroSlideIndex: StateFlow<Int> = _heroSlideIndex.asStateFlow()

    /**
     * Shift the hero slide by `delta` (typically ±1). Clamps the index
     * to the current hero size; no-ops if the hero is empty.
     */
    fun shiftHeroSlide(delta: Int) {
        val size = _ui.value.data.hero.size
        if (size <= 0) return
        val current = _heroSlideIndex.value
        // Wrap-around so ← on slot 0 jumps to the last, → on the last
        // jumps back to 0. Mirrors web's dot navigation.
        val next = ((current + delta) % size + size) % size
        _heroSlideIndex.value = next
    }

    private val focusBus = MutableSharedFlow<Content?>(
        replay = 0, extraBufferCapacity = 16,
    )

    private val rebuildDebouncer = MutableSharedFlow<Unit>(
        replay = 0, extraBufferCapacity = 8,
    )

    // Two-collection cache. ConcurrentHashMap doesn't allow null values, so
    // we split "fetched and has a trailer" from "fetched and confirmed no
    // trailer" instead of using a nullable map. Without this, focusing a
    // live channel (or any item the server returns without trailer pair)
    // would crash with NPE inside ConcurrentHashMap.putVal.
    private val trailerCache       = java.util.concurrent.ConcurrentHashMap<String, TrailerInfo>()
    private val noTrailerItems     = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var refreshJob: Job? = null

    /** Pocas a la vez: cada lista es una consulta del servidor al add-on. */
    private val listSlots = Semaphore(LIST_CONCURRENCY)

    init {
        // Ajustes → Inicio guardó otras filas u otro orden: se recarga entero.
        feed.version
            .drop(1)
            .onEach { refresh() }
            .launchIn(viewModelScope)
        refresh()
        // Flow rápido para la UI: hero + backdrop deben sentirse instantáneos.
        focusBus
            .debounce(UI_FOCUS_DEBOUNCE_MS)
            .onEach { _focusedItemForUi.value = it }
            .launchIn(viewModelScope)

        // Flow lento para el trailer: evita reloads en navegación rápida.
        focusBus
            .debounce(FOCUS_DEBOUNCE_MS)
            .onEach { _focusedItem.value = it }
            .launchIn(viewModelScope)

        // `_focusedItem` ya viene estabilizado (debounce FOCUS_DEBOUNCE_MS
        // sobre `focusBus`), así que disparamos el fetch en cuanto cambia el
        // id. Un segundo debounce aquí solo sumaba ~600ms de latencia sin
        // ahorrar llamadas — `focusBus` ya está quieto cuando esto emite, y
        // la caché por id evita refetches sobre la misma card.
        _focusedItem
            .distinctUntilChangedBy { it?.id }
            .onEach { item -> fetchTrailerInfo(item) }
            .launchIn(viewModelScope)

        eventsFlow
            .onEach { event ->
                when (event) {
                    is MeEvent.ProgressUpdated, is MeEvent.PlayedToggled -> rebuildDebouncer.tryEmit(Unit)
                    is MeEvent.FavoriteToggled                            -> Unit
                    MeEvent.ChannelOrderUpdated                           -> Unit
                }
            }
            .launchIn(viewModelScope)
        // ProgressUpdated / PlayedToggled solo afectan a "Seguir viendo": se
        // refresca esa fila y no Inicio entero. Si el Home está en error (p.ej.
        // arrancamos sin red), el evento SSE prueba que el servidor ya
        // responde, así que aprovechamos para un refresh completo.
        rebuildDebouncer
            .debounce(SSE_REFRESH_DEBOUNCE_MS)
            .onEach {
                if (_ui.value.error != null) refresh() else refreshContinue(feed::withLocal)
            }
            .launchIn(viewModelScope)
    }

    /**
     * Al volver a Inicio (del reproductor o de una ficha): lo que se ve
     * online o en un amigo no llega por SSE, se repide.
     */
    fun refreshElsewhere() = refreshContinue(feed::withElsewhere)

    /** Repide parte de "Seguir viendo" y deja intacto lo demás. */
    private fun refreshContinue(fetch: suspend (ContinueSources) -> ContinueSources) {
        val state = _ui.value
        if (state.isLoading || state.error != null) return
        if (state.data.rows.none { it.id == HomeRowId.CONTINUE }) return
        viewModelScope.launch {
            val before = _ui.value.data.continueSources
            val fresh = fetch(before)
            // Mientras tanto pudo cambiar la otra mitad (el SSE llega justo al
            // volver del reproductor): solo se toca lo que trae esta.
            updateSources { now ->
                now.copy(
                    local  = if (fresh.local !== before.local) fresh.local else now.local,
                    nextUp = if (fresh.nextUp !== before.nextUp) fresh.nextUp else now.nextUp,
                    online = if (fresh.online !== before.online) fresh.online else now.online,
                    shared = if (fresh.shared !== before.shared) fresh.shared else now.shared,
                )
            }
        }
    }

    private fun updateSources(change: (ContinueSources) -> ContinueSources) =
        updateData { it.copy(continueSources = change(it.continueSources)) }

    private fun updateOnline(change: (HomeOnline) -> HomeOnline) = updateData { it.copy(online = change(it.online)) }

    private fun updateData(change: (HomeData) -> HomeData) = _ui.update { it.copy(data = change(it.data)) }

    private fun fetchTrailerInfo(item: Content?) {
        // Lo de un amigo y lo online no tienen ficha en nuestro servidor
        // (`/items/{id}` daría 404) ni tráiler que buscar.
        if (item == null || item is Content.Shared || item is Content.Online) {
            _trailerInfo.value = null
            return
        }
        val cached = trailerCache[item.id]
        if (cached != null) {
            _trailerInfo.value = cached
            return
        }
        if (item.id in noTrailerItems) {
            _trailerInfo.value = null
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                // Only movies and series carry a trailer pair on the
                // /items/{id} response — episodes and live channels never
                // populate it. We pattern-match instead of using a nullable
                // common field so the type system reflects reality.
                val detail = feed.itemDetail(item.id)
                val (key, site) = when (detail) {
                    is Content.Movie  -> detail.trailerKey to detail.trailerSite
                    is Content.Series -> detail.trailerKey to detail.trailerSite
                    else              -> null to null
                }
                if (key != null && site != null) {
                    TrailerInfo(itemId = item.id, key = key, site = site)
                } else null
            }
            val info = result.getOrNull()
            when {
                info != null     -> trailerCache[item.id] = info
                result.isSuccess -> noTrailerItems.add(item.id)
                // Un corte no dice que no tenga: se vuelve a pedir al enfocarla.
                else             -> Log.w("HomeViewModel", "trailer fetch failed for ${item.id}", result.exceptionOrNull())
            }
            if (_focusedItem.value?.id == item.id) {
                _trailerInfo.value = info
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _ui.update { it.copy(isLoading = true, error = null) }
        refreshJob = viewModelScope.launch {
            val prefs = feed.preferences()
            // Sin respuesta, las filas que ya se veían antes que las de serie.
            val rows = _ui.value.data.rows.takeIf { prefs == null && it.isNotEmpty() }
                ?: homeRows(prefs?.rows.orEmpty(), lists = null).filter { it.visible }
            val local = feed.load(rows)
            // Lo online que ya se veía se queda mientras llega lo nuevo: al
            // guardar otro orden en Ajustes las filas no parpadean.
            val data = _ui.value.data.let { before ->
                local.copy(online = before.online.copy(platform = prefs?.platform ?: before.online.platform))
            }
            val waitsOnline = rows.any { it.id !in LOCAL_ROWS }
            val ready = HomeUiState(data = data)
            // Con algo que enseñar no se espera a los add-ons, que tardan más.
            _ui.value = ready.copy(isLoading = waitsOnline && ready.sections.isEmpty())
            if (waitsOnline) {
                val online = feed.onlineLists(data.online)
                updateOnline { it.copy(lists = online.lists, popular = online.popular) }
            }
            _ui.update {
                val nothing = rows.isNotEmpty() && it.sections.isEmpty()
                it.copy(isLoading = false, error = if (nothing) nothingToShow(serverAnswers = prefs != null) else null)
            }
            rows.mapNotNull { _ui.value.data.online.shown(it.id) }.forEach { list -> launch { loadTitles(list) } }
        }
    }

    private suspend fun loadTitles(list: OnlineList) {
        val titles = listSlots.withPermit { feed.titles(list) }
        updateOnline {
            // Si falla al refrescar, se quedan los de antes.
            if (titles.isEmpty() && !it.titles[list.key].isNullOrEmpty()) it else it.copy(titles = it.titles + (list.key to titles))
        }
    }

    /** Otra plataforma, u otra lista de Cine. La plataforma se recuerda, como en la web. */
    fun chooseList(rowId: String, list: OnlineList) {
        if (_ui.value.data.online.shown(rowId)?.key == list.key) return
        updateOnline { if (rowId == HomeRowId.PLATFORMS) it.copy(platform = list.id) else it.copy(cinema = list.id) }
        viewModelScope.launch {
            if (rowId == HomeRowId.PLATFORMS) launch { feed.savePlatform(list.id) }
            // Vacía cuenta como no pedida: pudo fallar y elegirla otra vez la repide.
            if (_ui.value.data.online.titles[list.key].isNullOrEmpty()) loadTitles(list)
        }
    }

    private fun nothingToShow(serverAnswers: Boolean): String = if (serverAnswers) {
        "Tu servidor aún no tiene nada que ver. Añade una biblioteca desde la web de HubPlay."
    } else {
        "No se pudo cargar el contenido. Comprueba tu conexión e inténtalo de nuevo."
    }

    /**
     * Quita [item] de Seguir viendo: optimista (desaparece ya) y, si el
     * servidor falla, vuelve a su sitio. El SSE de vuelta solo confirma.
     */
    fun removeFromContinueWatching(item: Content) {
        val before = _ui.value.data.continueSources
        if (!before.canRemove(item)) return
        updateSources { it.without(item) }
        viewModelScope.launch {
            runCatching { feed.remove(item) }
                .onFailure { err ->
                    Log.w("HomeViewModel", "remove from continue watching ${item.id}: ${err.message}")
                    updateSources { before }
                }
        }
    }

    private val _trailerCurrentTimeSec = MutableStateFlow(0L)
    val trailerCurrentTimeSec: StateFlow<Long> = _trailerCurrentTimeSec.asStateFlow()

    fun onTrailerTimeUpdate(sec: Long) { _trailerCurrentTimeSec.value = sec }

    /** Card enfocada en un rail: manda en el hero (y, con calma, en el tráiler). */
    fun onCardFocused(item: Content?) {
        focusBus.tryEmit(item)
    }

    /**
     * Snapshot del estado de navegación del Home persistido en el VM para
     * sobrevivir Home → Detail → back. El NavHost guarda `rememberSaveable`
     * pero algunas piezas (qué item enfocado en cada rail) no caben ahí —
     * las guardamos aquí para que la recomposición tras back las pueda
     * leer y reanudar `LazyRow.scrollToItem` + `FocusRequester.requestFocus`.
     *
     * - [railId]: la fila en la que estaba. Por id y no por posición: las
     *   de los add-ons llegan después y pueden colarse por encima.
     * - [focusedItemIdByRail]: el `Content.id` que tenía el foco en cada fila.
     */
    @androidx.compose.runtime.Immutable
    data class HomeScrollSnapshot(
        val railId:              String? = null,
        val focusedItemIdByRail: Map<String, String> = emptyMap(),
    )

    private val _scrollSnapshot = MutableStateFlow(HomeScrollSnapshot())
    val scrollSnapshot: StateFlow<HomeScrollSnapshot> = _scrollSnapshot.asStateFlow()

    fun saveScrollSnapshot(railId: String?, focusedItemIdByRail: Map<String, String>) {
        _scrollSnapshot.value = HomeScrollSnapshot(railId, focusedItemIdByRail)
    }

    companion object {
        // UI snappy: heroItem/backdrop responden en 150ms tras el último focus.
        private const val UI_FOCUS_DEBOUNCE_MS = 150L
        // Trailer: 500ms para evitar spam de loads en barrido rápido.
        private const val FOCUS_DEBOUNCE_MS = 500L

        // Debounce del refresh por SSE. El camino normal ahora es selectivo
        // (solo Seguir viendo), que es barato, así que bajamos de 5s a 2s para que el sync cross-device se sienta más vivo
        // sin recargar todo el Home.
        private const val SSE_REFRESH_DEBOUNCE_MS = 2_000L

        /** Listas online pidiéndose a la vez, como en Explorar. */
        private const val LIST_CONCURRENCY = 3

        /** Las filas que salen de este servidor y de los amigos; el resto, de los add-ons. */
        private val LOCAL_ROWS =
            setOf(HomeRowId.CONTINUE, HomeRowId.LIVE, HomeRowId.RECENT, HomeRowId.RECOMMENDED, HomeRowId.FRIENDS)

        fun factory(feed: HomeFeed, events: Flow<MeEvent>) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(feed, events) as T
        }
    }
}

@androidx.compose.runtime.Immutable
data class HomeUiState(
    val isLoading: Boolean   = false,
    val data:      HomeData  = HomeData(),
    val error:     String?   = null,
) {
    /** Las filas ya montadas, en su orden. */
    val sections: List<HomeSection> = homeSections(data)
}

@androidx.compose.runtime.Immutable
data class TrailerInfo(
    val itemId: String,
    val key:    String,
    val site:   String,
)
