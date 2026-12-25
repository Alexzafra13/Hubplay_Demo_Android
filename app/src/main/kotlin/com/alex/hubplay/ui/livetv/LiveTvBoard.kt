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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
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
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.components.ClearShellRail
import com.alex.hubplay.ui.components.LocalShellChrome
import com.alex.hubplay.ui.components.ShellContentEntry
import com.alex.hubplay.ui.home.components.onLongSelect
import com.alex.hubplay.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * La parrilla, con la estructura de Plex: ficha del programa enfocado arriba,
 * columna de bloques a la izquierda (todos, favoritos, grupos…) y los canales
 * del bloque elegido, con lo que echan y lo siguiente. Se entra en todos los
 * canales, por el 1; moverse por la columna ya enseña cada bloque.
 */
@Composable
internal fun LiveTvBoard(ui: LiveTvUiState, actions: LiveTvActions, shortcuts: LiveTvShortcuts, holder: FocusHolder) {
    val sections = rememberLiveSections(ui)
    val back = rememberLiveReturn()
    val scope = rememberCoroutineScope()
    val slotPx = with(LocalDensity.current) { ROW_SLOT.roundToPx() }
    val state = remember { LiveBoardState(scope, slotPx, back.take(sections, ui.tunedChannelId)) }
    val current = remember(sections, state) { CurrentRow(sections, state) }
    val data = remember(ui.scheduleByChannel, ui.favorites, ui.nowEpoch) {
        LiveRowData(ui.scheduleByChannel, ui.favorites, ui.nowEpoch)
    }

    ShellContentEntry(state.entry)
    ClearShellRail()
    LaunchedEffect(Unit) {
        holder.handOver {
            state.show(current.section, current.channel.id)
            requestWhenReady(state.row)
        }
    }
    ShownChannels(state.list, current.section.channels, actions.onShow)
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
            ReorderPill(
                onFocus  = { state.onFocus(LiveArea.Reorder) },
                onClick  = {
                    back.leave(state.place, toPlayer = false)
                    shortcuts.onReorderChannels()
                },
                modifier = Modifier.offset(CONTENT_START, 16.dp).focusRequester(state.reorder).onArrowKey { key, _ ->
                    if (key == Key.DirectionDown) state.toBelow()
                    key == Key.DirectionDown || key == Key.DirectionUp
                },
            )
            SettledDetail(state, current, data, Modifier.offset(CONTENT_START, 96.dp))
            CategoryColumn(state, current)
        }
        ClockAndTuned(ui.nowEpoch, ui.tunedChannel, current, Modifier.align(Alignment.TopEnd))
        ColumnTitle(stringResource(R.string.livetv_on_air), Modifier.offset(NOW_START, TITLES_TOP))
        ColumnTitle(stringResource(R.string.livetv_up_next), Modifier.offset(NEXT_START, TITLES_TOP))
        Box(Modifier.offset(LIST_START, LIST_TOP - 3.dp).width(LIST_WIDTH).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
        ChannelList(state, current, data, actions) { channel ->
            back.leave(state.place, toPlayer = true)
            actions.onPlay(channel, current.section.channels)
        }
    }
}

/** La ficha espera a que el foco se pare: pasar rápido no la recompone en cada fila. */
@Composable
private fun SettledDetail(state: LiveBoardState, current: CurrentRow, data: LiveRowData, modifier: Modifier) {
    val channel = current.channel
    val row = data.rowState(channel, state.column)
    val detail by produceState(channel to row, channel, row) {
        delay(DETAIL_SETTLE_MS)
        value = channel to row
    }
    LiveTvDetail(detail.first, detail.second, modifier)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryColumn(state: LiveBoardState, current: CurrentRow) {
    val sections = current.sections.list
    val slot = with(LocalDensity.current) { ((CATEGORY_HEIGHT + LIVE_CELL_GAP) * CATEGORY_SLOT).toPx() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val currentIndex = sections.indexOf(current.section)

    // Al volver de otra pantalla, la columna enseña el bloque en el que se está.
    LaunchedEffect(currentIndex) {
        if (state.area == LiveArea.Channels) state.categories.scrollToItem((currentIndex - CATEGORY_SLOT).coerceAtLeast(0))
    }
    LaunchedEffect(focusedKey) {
        val section = sections.find { it.key == focusedKey } ?: return@LaunchedEffect
        delay(CATEGORY_SETTLE_MS)
        if (state.area == LiveArea.Categories && section !== current.section) state.show(section)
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
                            sections.find { it.key == focusedKey }?.let { state.enter(it) }
                            true
                        }
                        // Primero a Favoritos; desde ahí, desde Todos o sin favoritos, al menú.
                        Key.DirectionLeft -> repeated || state.toFavorites(current.sections, focusedKey)
                        Key.DirectionUp   -> (focusedKey == sections.first().key).also { if (it && !repeated) state.toReorder() }
                        Key.DirectionDown -> focusedKey == sections.last().key
                        else              -> false
                    }
                },
        ) {
            items(sections, key = { it.key }) { section ->
                val selected = section === current.section
                LiveCategoryRow(
                    label    = section.label,
                    selected = selected,
                    onFocus  = {
                        focusedKey = section.key
                        state.onFocus(LiveArea.Categories)
                    },
                    onClick  = { state.enter(section) },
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
    onPlay:  (LiveChannel) -> Unit,
) {
    val section = current.section
    val channels = section.channels
    val slot = with(LocalDensity.current) { ROW_SLOT.toPx() }
    val focusManager = LocalFocusManager.current
    val text = rememberLiveRowText()
    // Con el mando, no al componer: leer aquí la fila actual recompondría la lista en cada paso.
    val shownColumn = { data.rowState(current.channel, state.column).column }
    val toggleFavorite = {
        val channel = current.channel
        val toggle = { actions.onToggleFavorite(channel) }
        when {
            section.key != FAVORITES_KEY -> toggle()
            // Quitarlo borra su fila (o el bloque, si era el último): el foco sale antes de ella.
            channels.size == 1 -> state.enter(current.sections.all, channel.id, toggle)
            else -> {
                focusManager.moveFocus(if (current.index == channels.lastIndex) FocusDirection.Up else FocusDirection.Down)
                toggle()
            }
        }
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
                        // Manteniendo ↑ se para arriba del todo; otra pulsación pasa a "Reordenar".
                        Key.DirectionUp   -> (current.index == 0).also { if (it && !repeated) state.toReorder() }
                        Key.DirectionDown -> current.index == channels.lastIndex
                        else              -> false
                    }
                },
        ) {
            // La clave lleva el bloque: al cambiar a otro se empieza por arriba, no por el canal que se veía.
            itemsIndexed(channels, key = { _, channel -> "${section.key}/${channel.id}" }) { i, channel ->
                val selected by remember(current, i) { derivedStateOf { current.index == i } }
                LiveChannelRow(
                    channel  = channel,
                    state    = data.rowState(channel, if (selected) state.column else null),
                    text     = text,
                    onFocus  = {
                        state.channelId = channel.id
                        state.onFocus(LiveArea.Channels)
                    },
                    onClick  = { if (shownColumn() == LiveColumn.Logo) toggleFavorite() else onPlay(channel) },
                    modifier = if (selected) Modifier.focusRequester(state.row) else Modifier,
                )
            }
        }
    }
}

/** La hora y, si la ficha es de otro canal, cuál es el que se está viendo. */
@Composable
private fun ClockAndTuned(nowEpoch: Long, tuned: LiveChannel?, current: CurrentRow, modifier: Modifier) {
    val onOther by remember(current, tuned) { derivedStateOf { current.channel.id != tuned?.id } }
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

/** Flechas del mando antes que la búsqueda de foco; true = consumida. */
private fun Modifier.onArrowKey(onKey: (key: Key, repeated: Boolean) -> Boolean): Modifier = onPreviewKeyEvent { event ->
    event.type == KeyEventType.KeyDown && onKey(event.key, event.nativeKeyEvent.repeatCount > 0)
}

private const val DETAIL_SETTLE_MS = 120L
private const val CATEGORY_SETTLE_MS = 200L
private const val MENU_FADE_MS = 140

/** Filas de categorías por encima de la enfocada. */
private const val CATEGORY_SLOT = 3

/**
 * Altura a la que se queda quieta la fila con foco dentro de la lista: justo
 * una línea por debajo del borde, así que encima queda una entera.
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
