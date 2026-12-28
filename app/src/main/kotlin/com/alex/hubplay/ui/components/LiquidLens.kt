package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.launch

/**
 * La selección de una lista: una sola pastilla que viaja de fila en fila en
 * vez de encenderse y apagarse en cada una. El borde de delante llega antes que
 * el de atrás, así que por el camino se estira como una gota.
 */
@Stable
class LiquidLens {
    private val rows = mutableStateMapOf<Any, Rect>()
    private var target by mutableStateOf<Any?>(null)

    /** La fila señalada tiene el foco del mando. */
    var focused by mutableStateOf(false)
        private set

    internal val rect: Rect? get() = target?.let { rows[it] }
    internal val top = Animatable(0f)
    internal val bottom = Animatable(0f)
    internal val right = Animatable(0f)
    internal val light = Animatable(0f)

    /**
     * Cuánto de una fila tapa la lente blanca (0 a 1). Se lee al dibujar: el
     * texto oscurece justo cuando la gota le pasa por encima, sin recomponer.
     */
    fun cover(row: Any): Float {
        val bounds = rows[row] ?: return 0f
        val overlap = minOf(bottom.value, bounds.bottom) - maxOf(top.value, bounds.top)
        return (overlap / bounds.height).coerceIn(0f, 1f) * light.value
    }

    /** Señala una fila sin darle el foco (el apartado abierto), o ninguna. */
    fun point(row: Any?) { target = row }

    internal fun place(row: Any, bounds: Rect) { rows[row] = bounds }

    internal fun focus(row: Any, hasFocus: Boolean) {
        if (hasFocus) target = row
        if (row == target) focused = hasFocus
    }
}

/** Columna con [LiquidLens]. [keepsMark]: sin foco, la elegida sigue marcada en cristal, con esquinas de [markCorner]. */
@Composable
fun LensColumn(
    lens:      LiquidLens,
    modifier:  Modifier = Modifier,
    keepsMark: Boolean = false,
    markCorner: Dp = LENS_CORNER,
    content:   @Composable ColumnScope.() -> Unit,
) {
    val rect = lens.rect
    LaunchedEffect(rect) {
        if (rect == null) return@LaunchedEffect
        if (lens.bottom.value == 0f) {
            lens.top.snapTo(rect.top)
            lens.bottom.snapTo(rect.bottom)
            lens.right.snapTo(rect.right)
        } else {
            val down = rect.top > lens.top.value
            launch { lens.top.animateTo(rect.top, if (down) Trailing else Leading) }
            launch { lens.bottom.animateTo(rect.bottom, if (down) Leading else Trailing) }
            launch { lens.right.animateTo(rect.right, Leading) }
        }
    }
    LaunchedEffect(lens.focused) {
        lens.light.animateTo(if (lens.focused) 1f else 0f, spring(stiffness = Spring.StiffnessMedium))
    }
    Column(
        modifier            = modifier
            .drawBehind {
                val resting = lens.rect ?: return@drawBehind
                val drop = Rect(resting.left, lens.top.value, lens.right.value, lens.bottom.value)
                drawLens(drop, resting.height, lens.light.value, keepsMark, lerp(markCorner, LENS_CORNER, lens.light.value))
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        content             = content,
    )
}

/** Fila de un [LensColumn]. Tiene que ser hija directa: la posición es la de su padre. */
fun Modifier.lensRow(lens: LiquidLens, row: Any): Modifier = this
    .onPlaced { lens.place(row, it.boundsInParent()) }
    .lensFocus(lens, row)

/** Como [lensRow], pero la gota abraza solo al hijo que lleve [lensShape]. */
fun Modifier.lensFocus(lens: LiquidLens, row: Any): Modifier = onFocusChanged { lens.focus(row, it.hasFocus) }

/** Hijo directo de la fila con [lensFocus]: su tamaño es el de la gota. */
fun Modifier.lensShape(lens: LiquidLens, row: Any): Modifier = onPlaced {
    val origin = it.parentLayoutCoordinates?.positionInParent() ?: Offset.Zero
    lens.place(row, it.boundsInParent().translate(origin))
}

private fun DrawScope.drawLens(drop: Rect, resting: Float, focus: Float, keepsMark: Boolean, corner: Dp) {
    val alpha = if (keepsMark) IDLE_ALPHA + (1f - IDLE_ALPHA) * focus else focus
    if (alpha <= 0f || drop.height <= 0f) return
    // Al estirarse adelgaza: el volumen de la gota no cambia.
    val pinch = ((drop.height - resting) / PINCH).coerceIn(0f, MAX_PINCH.toPx())
    val origin = Offset(drop.left + pinch, drop.top)
    val area = Size(drop.width - pinch * 2, drop.height)
    val radius = CornerRadius(corner.toPx())
    drawRoundRect(lerp(Color.White, FocusFill, focus), origin, area, radius, alpha = alpha)
    drawRoundRect(EdgeBrush, origin, area, radius, style = Stroke(1.dp.toPx()), alpha = if (keepsMark) 1f - focus else 0f)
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
