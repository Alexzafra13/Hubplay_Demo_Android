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
 * Se guardan por [key]: pintarlos es cosa del procesador y cada pantalla que se
 * abría los repetía, iguales, justo en su primer fotograma.
 *
 * [heightFraction] deja sin pintar lo de abajo cuando ya se sabe que ahí no
 * hay nada que oscurecer. Como [alpha], se lee al dibujar.
 */
internal fun Modifier.bakedScrim(
    key:            String,
    heightFraction: () -> Float = { 1f },
    alpha:          () -> Float = { 1f },
    paint:          DrawScope.() -> Unit,
): Modifier = drawWithCache {
    val small = IntSize(shrink(size.width), shrink(size.height))
    val texture = baked.getOrPut(key to small) {
        ImageBitmap(small.width, small.height).also {
            CanvasDrawScope().draw(this, layoutDirection, Canvas(it), Size(small.width.toFloat(), small.height.toFloat()), paint)
        }
    }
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

/** Unos 130 KB cada uno, y hay un puñado. Solo se toca al dibujar, en el hilo principal. */
private val baked = mutableMapOf<Pair<String, IntSize>, ImageBitmap>()

private fun shrink(length: Float): Int = ceil(length / SHRINK).toInt().coerceAtLeast(1)

/** Un degradado no tiene detalle: a un octavo y estirado se ve igual. */
private const val SHRINK = 8f
