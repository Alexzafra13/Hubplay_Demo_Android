package com.alex.hubplay.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.components.AuroraBackground
import com.alex.hubplay.ui.components.GlassPane
import com.alex.hubplay.ui.components.RailReturn
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.components.rememberEditOnOk
import com.alex.hubplay.ui.components.rememberRailReturn
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CardExtras
import com.alex.hubplay.ui.home.components.CardMark
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.LiveChannelCard
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.NoBringIntoView
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.AccentLight
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * Buscar en todo a la vez: el teclado abajo y, encima, lo que va saliendo de la
 * biblioteca, internet, los amigos y los canales. Un icono en cada carátula
 * dice de dónde viene.
 */
@Composable
fun SearchScreen(
    viewModel:     SearchViewModel,
    onTabSelected: (Tab) -> Unit,
    onOpen:        (SearchHit) -> Unit,
    /** [Tab.Explore]: se busca solo en lo online. */
    tab:           Tab = Tab.Search,
    onSettings:    () -> Unit = {},
) {
    val ui by viewModel.ui.collectAsState()
    val keyboard = remember { FocusRequester() }
    val results = remember { FocusRequester() }
    val back = rememberRailReturn("search")
    var inResults by remember { mutableStateOf(false) }

    // El teclado baja y deja sitio mientras se miran los resultados.
    val away = animateFloatAsState(if (inResults) 1f else 0f, tween(KEYBOARD_MS), label = "keyboard")

    // Al volver de una ficha, en lo que se abrió; si no, a escribir.
    LaunchedEffect(Unit) { if (!back.restore()) runCatching { keyboard.requestFocus() } }
    BackHandler(enabled = inResults) { keyboard.requestFocus() }

    TvShell(selectedTab = tab, onNavigateToTab = onTabSelected, onOpenSettings = onSettings, padContent = false) {
        AuroraBackground {
            Column(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
                QueryField(ui.query, ui.isSearching, placeholder(tab), viewModel::onQueryChange)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onFocusChanged { inResults = it.hasFocus }
                        .cutAbove(away)
                        .focusRequester(results)
                        .focusGroup(),
                ) {
                    Results(ui, inResults, back, onOpen)
                }
            }
            GlassPane(
                Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { translationY = KEYBOARD_SPACE.toPx() * away.value }
                    .padding(start = SIDEBAR_WIDTH, bottom = 20.dp),
            ) {
                SearchKeyboard(
                    query    = ui.query,
                    onChange = viewModel::onQueryChange,
                    entry    = keyboard,
                    // Geométricamente iba al campo de texto, saltándose las carátulas.
                    onUp     = { results.requestFocus() },
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** Los resultados acaban donde empieza el teclado: si no, asomaban por los lados y por debajo. */
private fun Modifier.cutAbove(away: State<Float>): Modifier = drawWithContent {
    clipRect(left = -SIDEBAR_WIDTH.toPx(), top = -size.height, bottom = size.height - KEYBOARD_SPACE.toPx() * (1f - away.value)) {
        this@drawWithContent.drawContent()
    }
}

@Composable
private fun Results(ui: SearchUiState, inResults: Boolean, back: RailReturn, onOpen: (SearchHit) -> Unit) {
    val sections = ui.found ?: ui.popular
    when {
        ui.failed             -> Hint(stringResource(R.string.search_failed))
        sections.isNotEmpty() -> Sections(ui.query, sections, inResults, back, onOpen)
        ui.isSearching        -> Unit
        ui.found != null      -> Hint(stringResource(R.string.search_no_results, ui.query.trim()))
        else                  -> Hint(stringResource(R.string.search_empty_hint))
    }
}

@Composable
private fun placeholder(tab: Tab) =
    stringResource(if (tab == Tab.Explore) R.string.search_placeholder_online else R.string.search_placeholder)

/** Lo escrito. Con OK sale el teclado del sistema, para dictar o usar el del móvil. */
@Composable
private fun QueryField(query: String, isSearching: Boolean, placeholder: String, onChange: (String) -> Unit) {
    val edit = rememberEditOnOk()
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value           = query,
        onValueChange   = onChange,
        singleLine      = true,
        readOnly        = edit.readOnly,
        textStyle       = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
        cursorBrush     = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { edit.done() }),
        modifier        = Modifier
            .padding(start = 24.dp, top = 20.dp)
            .size(FIELD_WIDTH, 46.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(edit.modifier()),
        decorationBox   = { field ->
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier              = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = if (focused) 0.24f else 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text     = placeholder,
                            style    = MaterialTheme.typography.bodyMedium,
                            color    = TextSecondary,
                            maxLines = 1,
                        )
                    }
                    field()
                }
                if (isSearching) CircularProgressIndicator(Modifier.size(16.dp), color = TextSecondary, strokeWidth = 2.dp)
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Sections(
    query:     String,
    sections:  List<SearchSection>,
    inResults: Boolean,
    back:      RailReturn,
    onOpen:    (SearchHit) -> Unit,
) {
    val list = rememberLazyListState()
    var focusedRow by remember { mutableIntStateOf(-1) }
    // La fila con el foco sube entera, con su título; si ya cabe, no se mueve nada.
    // Con el teclado a la vista solo hay sitio para una: arriba, la última en la que se estuvo.
    LaunchedEffect(inResults) { if (!inResults && focusedRow >= 0) list.animateScrollToItem(focusedRow) }
    LaunchedEffect(query) {
        if (focusedRow >= 0) list.scrollToItem(0)
        focusedRow = -1
    }
    LaunchedEffect(focusedRow) {
        val view = list.layoutInfo
        val row = view.visibleItemsInfo.firstOrNull { it.index == focusedRow }
        val fits = row != null && row.offset >= 0 && row.offset + row.size <= view.viewportEndOffset
        if (focusedRow >= 0 && !fits) list.animateScrollToItem(focusedRow)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoView) {
        LazyColumn(
            state               = list,
            contentPadding      = PaddingValues(bottom = 300.dp),
            // Con aire entre filas, la segunda no asoma por las esquinas del teclado.
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier            = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(sections, key = { _, section -> section.group }) { row, section ->
                val slot = back.slot(section.group.name)
                BaseRail(
                    title                = stringResource(section.group.title),
                    items                = section.hits,
                    onFocused            = { focusedRow = row },
                    initialFocusedItemId = slot.cardId,
                    railFocusRequester   = slot.focus,
                    extras               = RailExtras(badge = section.hits.size.toString()),
                ) { hit, onFocused, modifier ->
                    HitCard(
                        hit       = hit,
                        onFocused = { onFocused(hit) },
                        onClick   = {
                            slot.leave(hit.id)
                            onOpen(hit)
                        },
                        modifier  = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun HitCard(hit: SearchHit, onFocused: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    val content = hit.content
    if (content is Content.LiveChannel) {
        LiveChannelCard(item = content, onFocused = { onFocused() }, onClick = { onClick() }, modifier = modifier)
        return
    }
    val style = if (content is Content.Episode) CardStyle.Landscape else CardStyle.PosterCompact
    MediaCard(
        item      = content,
        style     = style,
        slotWidth = railCardWidth(style),
        onFocused = { onFocused() },
        onClick   = { onClick() },
        extras    = CardExtras(mark = markOf(hit)),
        modifier  = modifier,
    )
}

/** Lo de un amigo ya lleva su nombre en la carátula. */
@Composable
private fun markOf(hit: SearchHit): CardMark? = when (hit.origin) {
    SearchOrigin.Library -> CardMark(Icons.Outlined.Folder, AccentLight, stringResource(R.string.online_badge_local))
    SearchOrigin.Online  -> CardMark(Icons.Outlined.Language, Color.White, stringResource(R.string.search_origin_online))
    SearchOrigin.Friend  -> null
}

@Composable
private fun Hint(text: String) {
    Column(
        modifier            = Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(44.dp))
        Text(text = text, style = MaterialTheme.typography.titleMedium, color = TextSecondary, textAlign = TextAlign.Center)
    }
}

private val FIELD_WIDTH = 420.dp
private const val KEYBOARD_MS = 260

/** Lo que ocupa abajo, con su margen. */
private val KEYBOARD_SPACE = 222.dp
