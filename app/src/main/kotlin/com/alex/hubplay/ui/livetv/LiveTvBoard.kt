package com.alex.hubplay.ui.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.components.ClearShellRail
import com.alex.hubplay.ui.components.LocalShellChrome
import com.alex.hubplay.ui.components.ShellContentEntry
import com.alex.hubplay.ui.home.components.onLongSelect
import com.alex.hubplay.ui.theme.TextPrimary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private enum class LiveArea { Tabs, Categories, Channels }

/** Dónde está el mando dentro de la pantalla y cómo se pasa de una zona a otra. */
@Stable
private class LiveBoardState(
    private val scope:  CoroutineScope,
    private val slotPx: Int,
    startKey:           String,
) {
    /** Clave de la fila actual ([LiveItem.key]). */
    var rowKey by mutableStateOf(startKey)
    var column by mutableStateOf(LiveColumn.Now)
    var area = LiveArea.Channels
        private set
    private var below = LiveArea.Channels

    val list = LazyListState()
    val categories = LazyListState()
    val row = FocusRequester()
    val category = FocusRequester()
    val tab = FocusRequester()

    /** A dónde se vuelve desde el menú. */
    val entry: () -> FocusRequester = { requesterOf(area) }

    private fun requesterOf(area: LiveArea) = when (area) {
        LiveArea.Tabs       -> tab
        LiveArea.Categories -> category
        LiveArea.Channels   -> row
    }

    fun onFocus(focused: LiveArea) {
        if (focused != LiveArea.Tabs) below = focused
        area = focused
    }

    fun toTabs() = go(LiveArea.Tabs)
    fun toCategories() {
        column = LiveColumn.Now
        go(LiveArea.Categories)
    }

    fun toBelow() = go(below)

    private fun go(target: LiveArea) {
        scope.launch { requestWhenReady(requesterOf(target)) }
    }

    /** ← en un canal: siguiente, ahora, logo y, por último, las categorías. */
    fun left(from: LiveColumn?, repeated: Boolean) {
        when (from) {
            LiveColumn.Next -> column = LiveColumn.Now
            LiveColumn.Now  -> column = LiveColumn.Logo
            else            -> if (!repeated) toCategories()
        }
    }

    fun right(from: LiveColumn?) {
        column = if (from == LiveColumn.Logo) LiveColumn.Now else LiveColumn.Next
    }

    /** Lleva la lista al canal [index] sin tocar el foco. */
    suspend fun jumpTo(rows: LiveRows, index: Int) {
        rowKey = rows.items[index].key
        list.scrollToItem(index, -slotPx)
        // Un frame para recomponer con la fila nueva y otro para que su FocusRequester exista.
        repeat(2) { withFrameNanos { } }
    }

    /** ← en las categorías: a Favoritos, por muy abajo que se esté; false = ya se está ahí o no hay. */
    fun toFavorites(rows: LiveRows, from: String?): Boolean {
        if (from == FAVORITES_KEY || rows.sections.first().key != FAVORITES_KEY) return false
        scope.launch {
            categories.scrollToItem(0)
            jumpTo(rows, rows.firstOf(rows.sections.first()))
            requestWhenReady(category)
        }
        return true
    }

    /** Entra en la lista por la sección elegida (si ya es la que se ve, por donde estaba). */
    fun enterSection(current: CurrentRow, section: LiveSection) {
        column = LiveColumn.Now
        scope.launch {
            if (section.key != current.sectionKey) jumpTo(current.rows, current.rows.firstOf(section))
            requestWhenReady(row)
        }
    }
}

/**
 * A qué fila se vuelve desde otra pantalla. Al reproductor: a la misma
 * sección, en el canal que se estuviera viendo. A la guía o a ordenar: a la
 * misma fila. Desde otra pestaña no hay vuelta y se entra de nuevo.
 */
@Stable
private class LiveReturn(private val key: MutableState<String?>, private val played: MutableState<Boolean>) {
    fun leave(rowKey: String, toPlayer: Boolean) {
        key.value = rowKey
        played.value = toPlayer
    }

    fun take(rows: LiveRows, tunedId: String?): String {
        val saved = key.value
        key.value = null
        val back = if (played.value) saved?.let { "${it.substringBeforeLast('/')}/$tunedId" } else saved
        return rows.items[if (back == null) rows.entry(tunedId) else rows.indexOf(back, tunedId)].key
    }
}

@Composable
private fun rememberLiveReturn(): LiveReturn {
    val key = rememberSaveable { mutableStateOf<String?>(null) }
    val played = rememberSaveable { mutableStateOf(false) }
    return remember { LiveReturn(key, played) }
}

/**
 * La fila actual. Se pasa entera y cada parte lee solo lo suyo: al moverse
 * se recomponen la fila que pierde el foco y la que lo gana, no la pantalla.
 */
@Stable
private class CurrentRow(val rows: LiveRows, position: State<Int>) {
    val index by position
    val item: LiveItem get() = rows.items[index]
    val sectionKey by derivedStateOf { item.section.key }
}

@Composable
private fun rememberCurrentRow(rows: LiveRows, state: LiveBoardState, focusedChannelId: String?): CurrentRow {
    val channelId = rememberUpdatedState(focusedChannelId)
    return remember(rows, state) { CurrentRow(rows, derivedStateOf { rows.indexOf(state.rowKey, channelId.value) }) }
}

/** Lo que cambia en las filas sin moverse: la guía, la hora y los favoritos. */
@Immutable
private class LiveRowData(
    private val schedule:  Map<String, List<EpgProgram>>,
    private val favorites: Set<String>,
    nowEpoch:              Long,
) {
    private val time: Instant = Instant.ofEpochMilli(nowEpoch)

    /** Sin "a continuación" (canales sin guía), esa columna cae en la de ahora. */
    fun rowState(channel: LiveChannel, column: LiveColumn?): LiveRowState {
        val programs = schedule[channel.id]
        val next = programs?.firstOrNull { it.startTime.isAfter(time) }
        return LiveRowState(
            now        = programs?.firstOrNull { it.isLiveAt(time) },
            next       = next,
            time       = time,
            isFavorite = channel.id in favorites,
            isLoading  = programs == null,
            column     = if (column == LiveColumn.Next && next == null) LiveColumn.Now else column,
        )
    }
}

/**
 * La parrilla, con la estructura de Plex: ficha del programa enfocado arriba,
 * columna de categorías a la izquierda y todos los canales en una sola
 * lista por secciones, con lo que echan y lo siguiente. La columna es el
 * índice de esa lista: moverse por ella la lleva a cada sección.
 */
@Composable
internal fun LiveTvBoard(ui: LiveTvUiState, actions: LiveTvActions, shortcuts: LiveTvShortcuts, holder: FocusHolder) {
    val rows = rememberLiveRows(ui)
    if (rows.first < 0) return
    val back = rememberLiveReturn()
    val scope = rememberCoroutineScope()
    val slotPx = with(LocalDensity.current) { ROW_SLOT.roundToPx() }
    val state = remember { LiveBoardState(scope, slotPx, back.take(rows, ui.tunedChannelId)) }
    val away = remember(shortcuts) {
        LiveTvShortcuts(
            onOpenGuide       = {
                back.leave(state.rowKey, toPlayer = false)
                shortcuts.onOpenGuide()
            },
            onReorderChannels = {
                back.leave(state.rowKey, toPlayer = false)
                shortcuts.onReorderChannels()
            },
        )
    }
    val current = rememberCurrentRow(rows, state, ui.focusedChannelId)
    val data = remember(ui.scheduleByChannel, ui.favorites, ui.nowEpoch) {
        LiveRowData(ui.scheduleByChannel, ui.favorites, ui.nowEpoch)
    }

    ShellContentEntry(state.entry)
    ClearShellRail()
    LaunchedEffect(Unit) {
        holder.handOver {
            state.jumpTo(rows, current.index)
            requestWhenReady(state.row)
        }
    }
    ShownChannels(state.list, rows.channels, actions.onShow)
    // Atrás abre el menú desde cualquier sitio; desde el menú, sale.
    val chrome = LocalShellChrome.current
    BackHandler(enabled = chrome != null && !chrome.sidebarExpanded) {
        runCatching { chrome?.menuEntry?.requestFocus() }
    }

    // Bajo el menú desplegado no se lee nada: solo quedan los canales, atenuados.
    val underMenu = animateFloatAsState(
        targetValue   = if (chrome?.sidebarExpanded == true) 0f else 1f,
        animationSpec = tween(MENU_FADE_MS),
        label         = "livetv-under-menu",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = underMenu.value }) {
            LiveTvTabs(
                first     = state.tab,
                onEnter   = state::toBelow,
                shortcuts = away,
                onFocus   = { state.onFocus(LiveArea.Tabs) },
                modifier  = Modifier.offset(CONTENT_START, 16.dp).onArrowKey { key, _ ->
                    if (key == Key.DirectionDown) state.toBelow()
                    key == Key.DirectionDown || key == Key.DirectionUp
                },
            )
            SettledDetail(state, current, data, actions.onFocusChannel, Modifier.offset(CONTENT_START, 96.dp))
            CategoryColumn(state, current)
        }
        ClockAndTuned(ui.nowEpoch, ui.tunedChannel, current, Modifier.align(Alignment.TopEnd))
        ColumnTitle(stringResource(R.string.livetv_on_air), Modifier.offset(NOW_START, TITLES_TOP))
        ColumnTitle(stringResource(R.string.livetv_up_next), Modifier.offset(NEXT_START, TITLES_TOP))
        Box(Modifier.offset(LIST_START, LIST_TOP - 3.dp).width(LIST_WIDTH).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
        ChannelList(state, current, data, actions) { item, channel ->
            back.leave(item.key, toPlayer = true)
            actions.onPlay(channel, item.section.channels)
        }
    }
}

/** La ficha espera a que el foco se pare: pasar rápido no la recompone en cada fila. */
@Composable
private fun SettledDetail(
    state:     LiveBoardState,
    current:   CurrentRow,
    data:      LiveRowData,
    onSettled: (LiveChannel) -> Unit,
    modifier:  Modifier,
) {
    val channel = current.item.channel ?: return
    val row = data.rowState(channel, state.column)
    val detail by produceState(channel to row, channel, row) {
        delay(DETAIL_SETTLE_MS)
        value = channel to row
    }
    // El ViewModel espera más: avisarle recompone la pantalla, y a pasos sueltos se notaba.
    LaunchedEffect(channel.id) {
        delay(REPORT_SETTLE_MS)
        onSettled(channel)
    }
    LiveTvDetail(detail.first, detail.second, modifier)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryColumn(state: LiveBoardState, current: CurrentRow) {
    val rows = current.rows
    val sections = rows.sections
    val slot = with(LocalDensity.current) { ((CATEGORY_HEIGHT + LIVE_CELL_GAP) * CATEGORY_SLOT).toPx() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val currentIndex = sections.indexOfFirst { it.key == current.sectionKey }

    // Mientras se recorren canales, la columna sigue a la sección que se ve.
    LaunchedEffect(currentIndex) {
        if (state.area == LiveArea.Channels) state.categories.scrollToItem((currentIndex - CATEGORY_SLOT).coerceAtLeast(0))
    }
    LaunchedEffect(focusedKey) {
        val section = sections.find { it.key == focusedKey } ?: return@LaunchedEffect
        delay(CATEGORY_SETTLE_MS)
        if (state.area == LiveArea.Categories && section.key != current.sectionKey) state.jumpTo(rows, rows.firstOf(section))
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(slot) { FixedSlotSpec(slot) }) {
        LazyColumn(
            state               = state.categories,
            contentPadding      = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(LIVE_CELL_GAP),
            modifier            = Modifier
                .offset(CONTENT_START, LIST_TOP)
                .width(CATEGORY_WIDTH)
                .fillMaxHeight()
                .padding(bottom = LIST_TOP)
                .onArrowKey { key, repeated ->
                    when (key) {
                        Key.DirectionRight -> {
                            sections.find { it.key == focusedKey }?.let { state.enterSection(current, it) }
                            true
                        }
                        // Primero a Favoritos; desde ahí (o sin favoritos), al menú.
                        Key.DirectionLeft -> repeated || state.toFavorites(rows, focusedKey)
                        Key.DirectionUp   -> (focusedKey == sections.first().key).also { if (it && !repeated) state.toTabs() }
                        Key.DirectionDown -> focusedKey == sections.last().key
                        else              -> false
                    }
                },
        ) {
            items(sections, key = { it.key }) { section ->
                val selected = section.key == current.sectionKey
                LiveCategoryRow(
                    label    = section.label,
                    selected = selected,
                    onFocus  = {
                        focusedKey = section.key
                        state.onFocus(LiveArea.Categories)
                    },
                    onClick  = { state.enterSection(current, section) },
                    modifier = if (selected) Modifier.focusRequester(state.category) else Modifier,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelList(
    state:   LiveBoardState,
    current: CurrentRow,
    data:    LiveRowData,
    actions: LiveTvActions,
    onPlay:  (LiveItem, LiveChannel) -> Unit,
) {
    val rows = current.rows
    val slot = with(LocalDensity.current) { ROW_SLOT.toPx() }
    val focusManager = LocalFocusManager.current
    val text = rememberLiveRowText()
    // Con el mando, no al componer: leer aquí la fila actual recompondría la lista en cada paso.
    val shownColumn = { current.item.channel?.let { data.rowState(it, state.column).column } }
    val toggleFavorite = {
        // Quitarlo desde Favoritos borra su fila: el foco pasa antes al canal de al lado.
        val item = current.item
        if (item.section.key == FAVORITES_KEY) {
            focusManager.moveFocus(if (current.index == rows.items.lastIndex) FocusDirection.Up else FocusDirection.Down)
        }
        item.channel?.let(actions.onToggleFavorite)
        Unit
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(slot) { FixedSlotSpec(slot) }) {
        LazyColumn(
            state               = state.list,
            contentPadding      = PaddingValues(bottom = LIST_END),
            verticalArrangement = Arrangement.spacedBy(LIVE_CELL_GAP),
            modifier            = Modifier
                .offset(LIST_START, LIST_TOP)
                .width(LIST_WIDTH)
                .fillMaxHeight()
                .padding(bottom = LIST_TOP)
                // En la lista y no en cada fila: si el foco cambia de fila con OK
                // aún pulsado, al soltarlo se abriría el canal vecino.
                .onLongSelect(toggleFavorite)
                .onArrowKey { key, repeated ->
                    when (key) {
                        Key.DirectionLeft -> {
                            state.left(shownColumn(), repeated)
                            true
                        }
                        Key.DirectionRight -> {
                            state.right(shownColumn())
                            true
                        }
                        // Manteniendo ↑ se para arriba del todo; otra pulsación pasa a las pestañas.
                        Key.DirectionUp   -> (current.index == rows.first).also { if (it && !repeated) state.toTabs() }
                        Key.DirectionDown -> current.index == rows.items.lastIndex
                        else              -> false
                    }
                },
        ) {
            itemsIndexed(rows.items, key = { _, item -> item.key }, contentType = { _, item -> item.channel == null }) { i, item ->
                if (item.channel == null) {
                    SectionTitle(item.section.label)
                } else {
                    val selected by remember(current, i) { derivedStateOf { current.index == i } }
                    val row = data.rowState(item.channel, if (selected) state.column else null)
                    LiveChannelRow(
                        channel  = item.channel,
                        state    = row,
                        text     = text,
                        onFocus  = {
                            state.rowKey = item.key
                            state.onFocus(LiveArea.Channels)
                        },
                        onClick  = { if (shownColumn() == LiveColumn.Logo) toggleFavorite() else onPlay(item, item.channel) },
                        modifier = if (selected) Modifier.focusRequester(state.row) else Modifier,
                    )
                }
            }
        }
    }
}

/** La hora y, si la ficha es de otro canal, cuál es el que se está viendo. */
@Composable
private fun ClockAndTuned(nowEpoch: Long, tuned: LiveChannel?, current: CurrentRow, modifier: Modifier) {
    val onOther by remember(current, tuned) { derivedStateOf { current.item.channel?.id != tuned?.id } }
    Box(modifier = modifier.padding(top = 18.dp, end = 64.dp)) {
        Text(
            text       = clock(Instant.ofEpochMilli(nowEpoch)),
            color      = TextPrimary,
            fontSize   = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier   = Modifier
                .align(Alignment.TopEnd)
                .background(LiveShade, CircleShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
        tuned?.takeIf { onOther }?.let {
            Text(
                text      = stringResource(R.string.livetv_now_playing, it.name),
                color     = TextPrimary,
                fontSize  = 13.sp,
                maxLines  = 1,
                overflow  = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier  = Modifier.align(Alignment.TopEnd).padding(top = 36.dp).width(300.dp),
            )
        }
    }
}

@Composable
private fun ColumnTitle(text: String, modifier: Modifier) {
    Text(text = text, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = modifier)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text       = text,
        color      = TextPrimary,
        fontSize   = 16.sp,
        fontWeight = FontWeight.Bold,
        maxLines   = 1,
        modifier   = Modifier.height(LIVE_ROW_HEIGHT).wrapContentHeight(Alignment.Bottom).padding(bottom = 6.dp),
    )
}

/** Flechas del mando antes que la búsqueda de foco; true = consumida. */
private fun Modifier.onArrowKey(onKey: (key: Key, repeated: Boolean) -> Boolean): Modifier = onPreviewKeyEvent { event ->
    event.type == KeyEventType.KeyDown && onKey(event.key, event.nativeKeyEvent.repeatCount > 0)
}

private const val DETAIL_SETTLE_MS = 120L
private const val REPORT_SETTLE_MS = 600L
private const val CATEGORY_SETTLE_MS = 200L
private const val MENU_FADE_MS = 140

/** Filas de categorías por encima de la enfocada. */
private const val CATEGORY_SLOT = 3

/**
 * Altura a la que se queda quieta la fila con foco dentro de la lista: justo
 * una línea por debajo del borde. Títulos y canales miden lo mismo, así que
 * encima siempre queda una entera y nunca una cortada.
 */
private val ROW_SLOT = LIVE_ROW_HEIGHT + LIVE_CELL_GAP

private val CONTENT_START = 64.dp
private val CATEGORY_WIDTH = 154.dp
private val LIST_START = CONTENT_START + CATEGORY_WIDTH + 14.dp
private val LIST_WIDTH = 664.dp
private val NOW_START = LIST_START + LOGO_WIDTH + LIVE_CELL_GAP
private val NEXT_START = NOW_START + (LIST_WIDTH - LOGO_WIDTH - LIVE_CELL_GAP) / 2 + LIVE_CELL_GAP / 2
private val TITLES_TOP = 248.dp
private val LIST_TOP = 272.dp

/** Hueco tras el último canal: con él caben cinco líneas justas y la de arriba no sale cortada. */
private val LIST_END = 32.dp
