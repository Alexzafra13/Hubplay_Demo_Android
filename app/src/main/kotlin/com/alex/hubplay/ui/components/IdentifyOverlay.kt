package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.CardExtras
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.metadata.IdentifyState
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * "Identificar": buscar el título en TMDb y aplicar el correcto, a pantalla
 * completa como sagas y episodios: el resultado con el foco se lee entero
 * arriba y las carátulas van debajo.
 *
 * Va dentro del árbol de la ficha y NO en un `Dialog`: abrir otra ventana
 * costaba 0,5-0,9 s en el TV box y al cerrarla la ficha perdía el foco. El foco
 * no sale de aquí (`onExit`) y Atrás cierra.
 */
@Composable
fun IdentifyOverlay(
    state:     IdentifyState,
    onSearch:  (String, Int?) -> Unit,
    onPick:    (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val searchFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    val trailer = LocalTrailerHost.current
    HideShellSidebar(hidden = true)
    BackHandler(onBack = onDismiss)
    // Tapado del todo, el tráiler de la ficha seguiría sonando.
    LaunchedEffect(Unit) {
        trailer.hideNow()
        runCatching { searchFocus.requestFocus() }
    }
    LaunchedEffect(state.candidates) {
        if (state.candidates.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        runCatching { resultsFocus.requestFocus() }
    }
    AuroraBackground(
        Modifier
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
            IdentifyHeader()
            IdentifySearchRow(state, onSearch, searchFocus)
            Results(state, onPick, resultsFocus)
        }
    }
}

@Composable
private fun IdentifyHeader() {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier              = Modifier.padding(horizontal = EDGE),
    ) {
        Image(
            painter            = painterResource(R.drawable.tmdb_logo),
            contentDescription = "TMDB",
            modifier           = Modifier.height(40.dp),
        )
        Column {
            Text(
                text       = stringResource(R.string.identify_title),
                style      = MaterialTheme.typography.titleLarge,
                color      = TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text  = stringResource(R.string.identify_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun IdentifySearchRow(
    state:       IdentifyState,
    onSearch:    (String, Int?) -> Unit,
    searchFocus: FocusRequester,
) {
    var query by remember(state.query) { mutableStateOf(state.query) }
    var year by remember(state.year) { mutableStateOf(state.year?.toString().orEmpty()) }
    val search = { if (!state.applying) onSearch(query, year.toIntOrNull()) }
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier              = Modifier.fillMaxWidth().padding(horizontal = EDGE, vertical = 16.dp),
    ) {
        IdentifyField(
            value    = query,
            onChange = { query = it },
            label    = stringResource(R.string.identify_query_label),
            onSearch = search,
            modifier = Modifier.weight(1f),
        )
        IdentifyField(
            value        = year,
            onChange     = { year = it.filter(Char::isDigit).take(YEAR_DIGITS) },
            label        = stringResource(R.string.identify_year_label),
            onSearch     = search,
            keyboardType = KeyboardType.Number,
            modifier     = Modifier.width(96.dp),
        )
        HeroGlassButton(
            label    = stringResource(R.string.identify_search),
            icon     = Icons.Default.Search,
            primary  = true,
            onClick  = search,
            modifier = Modifier.focusRequester(searchFocus),
        )
    }
}

/** Como el de Buscar: el teclado sale con OK, no al pasar por encima. */
@Composable
private fun IdentifyField(
    value:        String,
    onChange:     (String) -> Unit,
    label:        String,
    onSearch:     () -> Unit,
    modifier:     Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val edit = rememberEditOnOk()
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value           = value,
        onValueChange   = onChange,
        singleLine      = true,
        readOnly        = edit.readOnly,
        textStyle       = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
        cursorBrush     = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                edit.done()
                onSearch()
            },
        ),
        modifier        = modifier
            .height(GLASS_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .then(edit.modifier()),
        decorationBox   = { field ->
            Column(
                verticalArrangement = Arrangement.Center,
                modifier            = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = if (focused) 0.24f else 0.10f), RoundedCornerShape(GLASS_CORNER))
                    .padding(horizontal = 16.dp),
            ) {
                Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                field()
            }
        },
    )
}

@Composable
private fun Results(state: IdentifyState, onPick: (String) -> Unit, focus: FocusRequester) {
    val titles = remember(state.candidates) { state.candidates.map { it.asContent() } }
    var focusedId by remember(titles) { mutableStateOf(titles.firstOrNull()?.id) }
    val current = titles.firstOrNull { it.id == focusedId }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).padding(horizontal = EDGE)) {
            val busy = state.loading || state.applying
            if (busy || state.error != null || current == null) {
                IdentifyStatus(state)
            } else {
                StageInfo(stageText(current), Modifier.width(INFO_WIDTH), Alignment.TopStart, overviewLines = 4)
            }
        }
        BaseRail(
            title              = null,
            items              = titles,
            onFocused          = { focusedId = it.id },
            railFocusRequester = focus,
            // El propio rail ya deja 24 dp; por la derecha sigue hasta el borde.
            modifier           = Modifier
                .padding(start = EDGE - 24.dp)
                // Tras la última, → saltaba al campo del año.
                .focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                }
                .focusGroup(),
        ) { item, onFocused, modifier ->
            MediaCard(
                item      = item,
                style     = CardStyle.PosterCompact,
                slotWidth = CARD_WIDTH,
                onFocused = { onFocused(item) },
                onClick   = { if (!state.applying) onPick(item.id) },
                // El año distingue una versión de otra; en su línea, para que no se corte.
                extras    = CardExtras(caption = item.year?.let { "$it\n${item.title}" }),
                modifier  = modifier,
            )
        }
        Spacer(Modifier.height(if (titles.isEmpty()) CARD_WIDTH / CardStyle.PosterCompact.aspect + CARD_CAPTION_HEIGHT else 16.dp))
    }
}

/** Buscando, aplicando, un fallo o nada encontrado. */
@Composable
private fun IdentifyStatus(state: IdentifyState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.loading || state.applying) {
            CircularProgressIndicator(Modifier.size(24.dp), color = Accent, strokeWidth = 2.dp)
        }
        val text = when {
            state.applying      -> stringResource(R.string.identify_applying)
            state.loading       -> null
            state.error != null -> state.error
            else                -> stringResource(R.string.identify_empty)
        }
        if (text != null) {
            Text(
                text  = text,
                style = MaterialTheme.typography.titleMedium,
                color = if (state.error != null) MaterialTheme.colorScheme.error else TextSecondary,
            )
        }
    }
}

/** Para pintarlo con las mismas tarjetas que el resto; da igual si es una serie. */
private fun IdentifyCandidate.asContent() =
    Content.Movie(id = externalId, title = title, year = year, overview = overview, posterUrl = posterUrl)

private const val YEAR_DIGITS = 4
private val EDGE = 48.dp
private val INFO_WIDTH = 720.dp
private val CARD_WIDTH = 100.dp
