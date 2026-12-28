package com.alex.hubplay.ui.search

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.BgBase

/**
 * Teclado propio: el del sistema tapa los resultados mientras se escribe y
 * cambia de una tele a otra. Una sola gota va de tecla en tecla, como en
 * los menús. [entry] entra por la última tecla usada.
 */
@Composable
internal fun SearchKeyboard(
    query:    String,
    onChange: (String) -> Unit,
    entry:    FocusRequester,
    /** "Arriba" desde la primera fila; false si no hay adonde ir. */
    onUp:     () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var current by rememberSaveable { mutableIntStateOf(FirstKey) }
    var focused by remember { mutableStateOf(false) }
    val drop = remember { Animatable(Keys[current].bounds(density), Rect.VectorConverter) }
    val light = animateFloatAsState(if (focused) 1f else 0f, label = "key-light")
    LaunchedEffect(current) { drop.animateTo(Keys[current].bounds(density), DropSpring) }

    Box(
        modifier = modifier
            .size(KeyWidth * COLUMNS, KeyHeight * Letters.size)
            .onFocusChanged { focused = it.hasFocus }
            .keyLines()
            .drawBehind {
                if (light.value > 0f) {
                    drawRoundRect(Color.White, drop.value.topLeft, drop.value.size, CornerRadius(KEY_CORNER.toPx()), alpha = light.value)
                }
            }
            .focusProperties {
                onEnter = { entry.requestFocus() }
                onExit = { if (requestedFocusDirection == FocusDirection.Up) onUp() }
            }
            .focusGroup(),
    ) {
        Keys.forEachIndexed { index, key ->
            val bounds = remember(density) { key.bounds(density) }
            // Se lee al dibujar: la letra oscurece justo cuando la gota la tapa.
            val ink = remember(bounds) { { lerp(Color.White, BgBase, covered(bounds, drop.value) * light.value) } }
            Box(
                contentAlignment = Alignment.Center,
                modifier         = Modifier
                    .offset(KeyWidth * key.column, KeyHeight * key.row)
                    .size(KeyWidth, KeyHeight)
                    .then(if (index == current) Modifier.focusRequester(entry) else Modifier)
                    .onFocusChanged { if (it.isFocused) current = index }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onChange(key.press(query)) },
            ) { KeyFace(key, ink) }
        }
    }
}

/** Hilos de luz entre las teclas, que se apagan hacia los bordes del teclado. */
private fun Modifier.keyLines(): Modifier = drawWithCache {
    val line = 1.dp.toPx()
    val across = Brush.horizontalGradient(LineStops)
    val down = Brush.verticalGradient(LineStops)
    onDrawBehind {
        for (row in 1 until Letters.size) {
            drawRect(across, Offset(0f, KeyHeight.toPx() * row - line / 2), Size(size.width, line))
        }
        for (column in 1 until COLUMNS) {
            drawRect(down, Offset(KeyWidth.toPx() * column - line / 2, 0f), Size(line, size.height))
        }
    }
}

@Composable
private fun KeyFace(key: SearchKey, ink: () -> Color) {
    if (key.icon != null && key.label != null) {
        Icon(rememberVectorPainter(key.icon), tint = ink, contentDescription = stringResource(key.label), modifier = Modifier.size(20.dp))
    } else {
        BasicText(text = key.char.toString(), style = MaterialTheme.typography.titleMedium, color = ink)
    }
}

private class SearchKey(
    val row:    Int,
    val column: Int,
    val char:   Char = ' ',
    val icon:   ImageVector? = null,
    @StringRes val label: Int? = null,
    val press:  (String) -> String = { it + char },
) {
    fun bounds(density: Density): Rect = with(density) {
        val inset = KEY_INSET.toPx()
        Rect(
            Offset(KeyWidth.toPx() * column, KeyHeight.toPx() * row),
            Size(KeyWidth.toPx(), KeyHeight.toPx()),
        ).deflate(inset)
    }
}

/** Parte de la tecla que tapa la gota (0 a 1). */
private fun covered(key: Rect, drop: Rect): Float {
    val overlap = key.intersect(drop)
    if (overlap.isEmpty) return 0f
    return overlap.width * overlap.height / (key.width * key.height)
}

private fun withoutLast(text: String) = text.dropLast(1)

private const val COLUMNS = 10
private val Letters = listOf("1234567890", "qwertyuiop", "asdfghjklñ", "zxcvbnm")
private val KeyWidth = 82.dp
private val KeyHeight = 44.dp
private val KEY_INSET = 2.dp
private val KEY_CORNER = 12.dp
private val LineLight = Color.White.copy(alpha = 0.11f)
private val LineStops = listOf(Color.Transparent, LineLight, LineLight, Color.Transparent)
private val DropSpring = spring<Rect>(dampingRatio = 0.82f, stiffness = 900f)

private val Keys: List<SearchKey> = Letters.flatMapIndexed { row, line ->
    line.mapIndexed { column, char -> SearchKey(row, column, char) }
} + listOf(
    SearchKey(3, 7, icon = Icons.Outlined.SpaceBar, label = R.string.search_key_space),
    SearchKey(3, 8, icon = Icons.AutoMirrored.Outlined.Backspace, label = R.string.search_key_delete, press = ::withoutLast),
    SearchKey(3, 9, icon = Icons.Outlined.Close, label = R.string.action_clear, press = { "" }),
)

/** En medio: desde ahí todo queda cerca. */
private val FirstKey = Keys.indexOfFirst { it.char == 'g' }
