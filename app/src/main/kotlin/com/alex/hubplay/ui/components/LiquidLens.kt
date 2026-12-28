package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * La selección de una lista: una sola pastilla que viaja de fila en fila en
 * vez de encenderse y apagarse en cada una. El borde de delante llega antes que
 * el de atrás, así que por el camino se estira como una gota. [horizontal]: va
 * por un [LensRow] en vez de por una columna.
 */
@Stable
class LiquidLens(private val horizontal: Boolean = false) {
    private val rows = mutableStateMapOf<Any, Rect>()
    private var target by mutableStateOf<Any?>(null)

    /** La fila señalada tiene el foco del mando. */
    var focused by mutableStateOf(false)
        private set

    /** La fila que tiene el foco ahora, si lo tiene alguna. */
    val focusedRow: Any? get() = target.takeIf { focused }

    internal val rect: Rect? get() = target?.let { rows[it] }
    internal val start = Animatable(0f)
    internal val end = Animatable(0f)
    internal val light = Animatable(0f)

    /**
     * Cuánto de una fila tapa la lente blanca (0 a 1). Se lee al dibujar: el
     * texto oscurece justo cuando la gota le pasa por encima, sin recomponer.
     */
    fun cover(row: Any): Float {
        val bounds = rows[row] ?: return 0f
        val overlap = minOf(end.value, to(bounds)) - maxOf(start.value, from(bounds))
        return (overlap / (to(bounds) - from(bounds))).coerceIn(0f, 1f) * light.value
    }

    /** Señala una fila sin darle el foco (el apartado abierto), o ninguna. */
    fun point(row: Any?) { target = row }

    internal fun from(r: Rect): Float = if (horizontal) r.left else r.top
    internal fun to(r: Rect): Float = if (horizontal) r.right else r.bottom

    /** La gota ahora mismo, con los cantos de los lados metidos [pinch]. */
    internal fun drop(resting: Rect, pinch: Float): Rect =
        if (horizontal) {
            Rect(start.value, resting.top + pinch, end.value, resting.bottom - pinch)
        } else {
            Rect(resting.left + pinch, start.value, resting.right - pinch, end.value)
        }

    internal fun place(row: Any, bounds: Rect) { rows[row] = bounds }

    internal fun focus(row: Any, hasFocus: Boolean) {
        if (hasFocus) target = row
        if (row == target) focused = hasFocus
    }
}

/** Columna con [LiquidLens]. [keepsMark]: sin foco, la elegida sigue marcada en cristal. */
@Composable
fun LensColumn(
    lens:      LiquidLens,
    modifier:  Modifier = Modifier,
    keepsMark: Boolean = false,
    corner:    Dp = LENS_CORNER,
    content:   @Composable ColumnScope.() -> Unit,
) {
    LensMotion(lens)
    Column(
        modifier            = modifier.lensDrop(lens, keepsMark, corner).focusGroup(),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        content             = content,
    )
}

/** [LensColumn] tumbada, para pestañas y botones. */
@Composable
fun LensRow(
    lens:      LiquidLens,
    corner:    Dp,
    modifier:  Modifier = Modifier,
    keepsMark: Boolean = true,
    content:   @Composable RowScope.() -> Unit,
) {
    LensMotion(lens)
    Row(
        modifier              = modifier.lensDrop(lens, keepsMark, corner).focusGroup(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
        content               = content,
    )
}

@Composable
private fun LensMotion(lens: LiquidLens) {
    val rect = lens.rect
    LaunchedEffect(rect) {
        if (rect == null) return@LaunchedEffect
        if (lens.end.value == 0f) {
            lens.start.snapTo(lens.from(rect))
            lens.end.snapTo(lens.to(rect))
        } else {
            val ahead = lens.from(rect) > lens.start.value
            launch { lens.start.animateTo(lens.from(rect), if (ahead) Trailing else Leading) }
            launch { lens.end.animateTo(lens.to(rect), if (ahead) Leading else Trailing) }
        }
    }
    LaunchedEffect(lens.focused) {
        lens.light.animateTo(if (lens.focused) 1f else 0f, spring(stiffness = Spring.StiffnessMedium))
    }
}

/** Fila de un [LensColumn] o [LensRow]. Tiene que ser hija directa: la posición es la de su padre. */
fun Modifier.lensRow(lens: LiquidLens, row: Any): Modifier = this
    .onPlaced { lens.place(row, it.boundsInParent()) }
    .lensFocus(lens, row)

/** Como [lensRow], pero la gota va solo al hijo que lleve [lensShape]. */
fun Modifier.lensFocus(lens: LiquidLens, row: Any): Modifier = onFocusChanged { lens.focus(row, it.hasFocus) }

/** Hijo directo de la fila con [lensFocus]: su tamaño es el de la gota. */
fun Modifier.lensShape(lens: LiquidLens, row: Any): Modifier = onPlaced {
    val origin = it.parentLayoutCoordinates?.positionInParent() ?: Offset.Zero
    lens.place(row, it.boundsInParent().translate(origin))
}

private fun Modifier.lensDrop(lens: LiquidLens, keepsMark: Boolean, corner: Dp): Modifier = drawBehind {
    val resting = lens.rect ?: return@drawBehind
    val focus = lens.light.value
    val alpha = if (keepsMark) IDLE_ALPHA + (1f - IDLE_ALPHA) * focus else focus
    val stretch = lens.end.value - lens.start.value - (lens.to(resting) - lens.from(resting))
    // Al estirarse adelgaza: el volumen de la gota no cambia.
    val drop = lens.drop(resting, pinch = (stretch / PINCH).coerceIn(0f, MAX_PINCH.toPx()))
    if (alpha <= 0f || drop.isEmpty) return@drawBehind
    val radius = CornerRadius(corner.toPx())
    drawRoundRect(lerp(Color.White, FocusFill, focus), drop.topLeft, drop.size, radius, alpha = alpha)
    drawRoundRect(
        EdgeBrush, drop.topLeft, drop.size, radius,
        style = Stroke(1.dp.toPx()), alpha = if (keepsMark) 1f - focus else 0f,
    )
}

private val Leading = spring<Float>(dampingRatio = 0.82f, stiffness = 900f)
private val Trailing = spring<Float>(dampingRatio = 0.86f, stiffness = 380f)
private val FocusFill = Color(0xFFF4F6FB)
private val EdgeBrush = Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.18f)),
)
private val LENS_CORNER = 18.dp
private val MAX_PINCH = 10.dp
private val ROW_GAP = 4.dp
private const val PINCH = 7f
private const val IDLE_ALPHA = 0.13f
