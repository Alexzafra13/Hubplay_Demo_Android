package com.alex.hubplay.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

/**
 * Degradados de legibilidad a pantalla completa, pintados una sola vez en
 * una textura pequeña que luego se estira. La GPU de la tele va justa de
 * relleno: cada degradado suelto es otra pasada con mezcla sobre toda la
 * pantalla en CADA fotograma, y con dos o tres Inicio no llegaba a 60.
 *
 * [heightFraction] deja sin pintar lo de abajo cuando ya se sabe que ahí no
 * hay nada que oscurecer. Como [alpha], se lee al dibujar.
 */
internal fun Modifier.bakedScrim(
    heightFraction: () -> Float = { 1f },
    alpha:          () -> Float = { 1f },
    paint:          DrawScope.() -> Unit,
): Modifier = drawWithCache {
    val small = IntSize(shrink(size.width), shrink(size.height))
    val texture = ImageBitmap(small.width, small.height)
    CanvasDrawScope().draw(this, layoutDirection, Canvas(texture), Size(small.width.toFloat(), small.height.toFloat()), paint)
    onDrawBehind {
        val fraction = heightFraction()
        drawImage(
            image     = texture,
            srcOffset = IntOffset.Zero,
            srcSize   = IntSize(small.width, ceil(small.height * fraction).toInt()),
            dstSize   = IntSize(size.width.toInt(), ceil(size.height * fraction).toInt()),
            alpha     = alpha(),
        )
    }
}

private fun shrink(length: Float): Int = ceil(length / SHRINK).toInt().coerceAtLeast(1)

/** Un degradado no tiene detalle: a un octavo y estirado se ve igual. */
private const val SHRINK = 8f
