@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.ui.metadata.IdentifyState
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.BgElevated
import com.alex.hubplay.ui.theme.Border
import kotlinx.coroutines.delay

// ─── Identificar ────────────────────────────────────────────────────────────

/**
 * "Identificar": buscar el item en TMDb y aplicar el match correcto
 * (sobrescribe título, sinopsis, reparto e imágenes), con "Actualizar
 * metadatos" como acción secundaria.
 *
 * Es un overlay dentro del árbol de la ficha, NO un `Dialog`: abrir una
 * ventana nueva con su propia composición costaba 0,5-0,9 s de hilo
 * principal en el TV box (primer frame de 500 ms), y al cerrarla la ficha
 * se quedaba sin foco. Aquí solo se compone el panel. El foco queda
 * atrapado dentro (`exit = Cancel`) y Back lo cierra.
 *
 * Adaptado a D-pad: el foco arranca en Buscar y salta al primer resultado
 * cuando llega la lista, nunca al campo de texto (el teclado del TV se
 * abriría solo).
 */
@Composable
fun IdentifyOverlay(
    state:     IdentifyState,
    onSearch:  (String, Int?) -> Unit,
    onPick:    (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstResultFocus = remember { FocusRequester() }
    val searchFocus      = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) {
        runCatching { searchFocus.requestFocus() }
    }
    LaunchedEffect(state.candidates) {
        if (state.candidates.isEmpty()) return@LaunchedEffect
        runCatching { firstResultFocus.requestFocus() }
        // Cerrar el IME con reintento, como hace Login: a veces ignora la
        // primera petición mientras aún se está mostrando.
        keyboard?.hide()
        delay(KEYBOARD_HIDE_RETRY_MS)
        keyboard?.hide()
        delay(KEYBOARD_HIDE_RETRY_MS * 2)
        keyboard?.hide()
    }
    Box(
        modifier         = Modifier
            .fillMaxSize()
            .zIndex(IDENTIFY_Z_INDEX)
            .background(BgBase.copy(alpha = IDENTIFY_SCRIM_ALPHA))
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape    = RoundedCornerShape(16.dp),
            color    = BgElevated,
            modifier = Modifier
                .width(IDENTIFY_DIALOG_WIDTH)
                .border(1.dp, Border, RoundedCornerShape(16.dp)),
        ) {
            Column(
                modifier            = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text       = stringResource(R.string.identify_title),
                    style      = MaterialTheme.typography.titleLarge,
                    color      = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text  = stringResource(R.string.identify_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IdentifySearchRow(state = state, onSearch = onSearch, searchFocus = searchFocus)
                IdentifyStatus(state = state)
                LazyColumn(
                    modifier            = Modifier.heightIn(max = IDENTIFY_LIST_MAX_HEIGHT),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(state.candidates, key = { _, c -> c.externalId }) { index, candidate ->
                        CandidateRow(
                            candidate = candidate,
                            enabled   = !state.applying,
                            modifier  = if (index == 0) Modifier.focusRequester(firstResultFocus) else Modifier,
                            onClick   = { onPick(candidate.externalId) },
                        )
                    }
                }
                IdentifyFooter(state = state, onRefresh = onRefresh, onDismiss = onDismiss)
            }
        }
    }
}

@Composable
private fun IdentifyFooter(state: IdentifyState, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HeroCtaButton(
            label   = stringResource(R.string.detail_action_refresh_metadata),
            icon    = Icons.Default.Refresh,
            primary = false,
            enabled = !state.applying,
            onClick = onRefresh,
        )
        HeroCtaButton(
            label   = stringResource(R.string.identify_close),
            icon    = Icons.Default.Close,
            primary = false,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun IdentifySearchRow(
    state:       IdentifyState,
    onSearch:    (String, Int?) -> Unit,
    searchFocus: FocusRequester,
) {
    var query    by remember(state.query) { mutableStateOf(state.query) }
    var yearText by remember(state.year) { mutableStateOf(state.year?.toString().orEmpty()) }
    val search = { onSearch(query, yearText.toIntOrNull()) }
    // Mientras se busca, los campos no son enfocables: si el foco inicial
    // cayera en Título el TV abriría el teclado antes de que la lista
    // existiera para llevárselo. Al llegar resultados, el foco va al primero.
    val fieldsEnabled = !state.loading && !state.applying
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IdentifyField(
            value         = query,
            onValueChange = { query = it },
            label         = stringResource(R.string.identify_query_label),
            enabled       = fieldsEnabled,
            keyboardType  = KeyboardType.Text,
            onSearch      = search,
            modifier      = Modifier.weight(1f),
        )
        IdentifyField(
            value         = yearText,
            onValueChange = { yearText = it.filter(Char::isDigit).take(YEAR_DIGITS) },
            label         = stringResource(R.string.identify_year_label),
            enabled       = fieldsEnabled,
            keyboardType  = KeyboardType.Number,
            onSearch      = search,
            modifier      = Modifier.width(120.dp),
        )
        HeroCtaButton(
            label          = stringResource(R.string.identify_search),
            icon           = Icons.Default.Search,
            primary        = true,
            onClick        = search,
            modifier       = Modifier.focusRequester(searchFocus),
        )
    }
}

/**
 * Campo del panel Identificar. Mientras no se edita es un Box enfocable con
 * borde y el mismo aspecto que un campo outlined: componer el
 * `OutlinedTextField` de Material costaba ~300 ms por campo en frío en la
 * Mi TV y era el 90 % del coste de abrir el panel (perfil 2026-09-15). Al
 * pulsarlo se compone el campo real, recibe el foco y abre el teclado; al
 * buscar o perder el foco vuelve al modo ligero.
 */
@Composable
private fun IdentifyField(
    value:         String,
    onValueChange: (String) -> Unit,
    label:         String,
    enabled:       Boolean,
    keyboardType:  KeyboardType,
    onSearch:      () -> Unit,
    modifier:      Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        val fieldFocus = remember { FocusRequester() }
        var hadFocus by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }
        OutlinedTextField(
            value           = value,
            onValueChange   = onValueChange,
            label           = { Text(label) },
            singleLine      = true,
            modifier        = modifier
                .focusRequester(fieldFocus)
                // El primer callback llega sin foco (nodo recién montado):
                // solo se sale del modo edición si el foco llegó y se fue.
                .onFocusChanged { if (it.isFocused) hadFocus = true else if (hadFocus) editing = false },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    editing = false
                    onSearch()
                },
            ),
        )
    } else {
        var focused by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(4.dp)
        Column(
            modifier            = modifier
                .height(IDENTIFY_FIELD_HEIGHT)
                .clip(shape)
                .border(if (focused) 2.dp else 1.dp, if (focused) Accent else Border, shape)
                .onFocusChanged { focused = it.isFocused }
                .clickable(enabled = enabled) { editing = true }
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text  = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (focused) Accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text     = value.ifEmpty { " " },
                style    = MaterialTheme.typography.bodyLarge,
                color    = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IdentifyStatus(state: IdentifyState) {
    when {
        state.applying -> Text(
            text  = stringResource(R.string.identify_applying),
            style = MaterialTheme.typography.bodyMedium,
            color = Accent,
        )
        state.loading -> CircularProgressIndicator(
            color    = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        state.error != null -> Text(
            text  = state.error,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        state.candidates.isEmpty() -> Text(
            text  = stringResource(R.string.identify_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CandidateRow(
    candidate: IdentifyCandidate,
    enabled:   Boolean,
    onClick:   () -> Unit,
    modifier:  Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, Accent, RoundedCornerShape(10.dp)) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(8.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model              = candidate.posterUrl,
            contentDescription = null,
            contentScale       = ContentScale.Crop,
            modifier           = Modifier
                .width(44.dp)
                .aspectRatio(POSTER_ASPECT_RATIO)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val year = candidate.year?.let { " ($it)" }.orEmpty()
            Text(
                text       = candidate.title + year,
                style      = MaterialTheme.typography.titleSmall,
                color      = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            if (candidate.overview.isNotBlank()) {
                Text(
                    text     = candidate.overview,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Alto máximo de la lista de candidatos del panel Identificar. */
private val IDENTIFY_LIST_MAX_HEIGHT = 330.dp

/** Ancho del panel Identificar. */
private val IDENTIFY_DIALOG_WIDTH = 760.dp

/** Alto del campo ligero de Identificar (igual que un OutlinedTextField). */
private val IDENTIFY_FIELD_HEIGHT = 56.dp

/** El panel Identificar va por encima del hero y los rails, con un velo detrás. */
private const val IDENTIFY_Z_INDEX = 50f
private const val IDENTIFY_SCRIM_ALPHA = 0.72f

private const val YEAR_DIGITS = 4

/** Reintento del cierre del teclado del TV al abrir Identificar. */
private const val KEYBOARD_HIDE_RETRY_MS = 150L
