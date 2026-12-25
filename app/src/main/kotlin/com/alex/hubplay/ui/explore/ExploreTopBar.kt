package com.alex.hubplay.ui.explore

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.rememberEditOnOk
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/** "Explorar" a la izquierda y la píldora de búsqueda a la derecha. */
@Composable
internal fun ExploreTopBar(query: String, isSearching: Boolean, onChange: (String) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier
            .fillMaxWidth()
            .height(TopBarHeight)
            .padding(start = 24.dp, end = 32.dp),
    ) {
        Icon(
            imageVector        = Icons.Default.Explore,
            contentDescription = null,
            tint               = Accent,
            modifier           = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text       = stringResource(R.string.explore_title),
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color      = TextPrimary,
        )
        Spacer(Modifier.weight(1f))
        SearchPill(query = query, isSearching = isSearching, onChange = onChange)
    }
}

/**
 * Buscador compacto de TV: píldora translúcida que se ilumina con el foco
 * (borde de acento y fondo más claro), sin el recuadro de Material, que en
 * la tele quedaba enorme y plano.
 */
@Composable
private fun SearchPill(query: String, isSearching: Boolean, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val edit = rememberEditOnOk()
    val glow by animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(SEARCH_FOCUS_MS, easing = FastOutSlowInEasing),
        label         = "search-focus",
    )
    val width = if (focused || query.isNotEmpty()) SearchWidthOpen else SearchWidthIdle
    val shape = RoundedCornerShape(percent = PILL_PERCENT)
    BasicTextField(
        value           = query,
        onValueChange   = onChange,
        singleLine      = true,
        readOnly        = edit.readOnly,
        textStyle       = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
        cursorBrush     = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction      = ImeAction.Search,
        ),
        modifier        = Modifier
            .width(width)
            .height(SearchHeight)
            .onFocusChanged { focused = it.isFocused }
            .then(edit.modifier()),
        decorationBox   = { field ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier          = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = SEARCH_BG_IDLE + (SEARCH_BG_FOCUS - SEARCH_BG_IDLE) * glow), shape)
                    .border(
                        width = 2.dp,
                        color = Accent.copy(alpha = glow),
                        shape = shape,
                    )
                    .padding(horizontal = 16.dp),
            ) {
                SearchPillContent(query, isSearching, focused, onClear = { onChange("") }, field)
            }
        },
    )
}

@Composable
private fun RowScope.SearchPillContent(
    query:       String,
    isSearching: Boolean,
    focused:     Boolean,
    onClear:     () -> Unit,
    field:       @Composable () -> Unit,
) {
    Icon(
        imageVector        = Icons.Default.Search,
        contentDescription = null,
        tint               = if (focused) TextPrimary else TextSecondary,
        modifier           = Modifier.size(20.dp),
    )
    Spacer(Modifier.width(10.dp))
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) {
            Text(
                text     = stringResource(R.string.explore_search_placeholder),
                style    = MaterialTheme.typography.bodyLarge,
                color    = TextSecondary,
                maxLines = 1,
            )
        }
        field()
    }
    when {
        isSearching -> CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier    = Modifier.size(18.dp),
            color       = TextSecondary,
        )
        query.isNotEmpty() -> Icon(
            imageVector        = Icons.Default.Close,
            contentDescription = stringResource(R.string.action_clear),
            tint               = TextSecondary,
            modifier           = Modifier
                .size(20.dp)
                .clickable(onClick = onClear),
        )
    }
}

private val SearchHeight = 42.dp
private val SearchWidthIdle = 320.dp
private val SearchWidthOpen = 420.dp

private const val PILL_PERCENT = 50

internal const val SEARCH_FOCUS_MS = 180
internal const val SEARCH_BG_IDLE = 0.12f
internal const val SEARCH_BG_FOCUS = 0.16f
