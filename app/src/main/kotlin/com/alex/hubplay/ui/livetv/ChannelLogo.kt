package com.alex.hubplay.ui.livetv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.runtime.Immutable
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Cómo se pinta un logo: qué trozo tiene dibujo y sobre qué color va. */
@Immutable
internal data class LogoLook(
    val left:       Int,
    val top:        Int,
    /** Exclusivos. */
    val right:      Int,
    val bottom:     Int,
    /** ARGB de la casilla; 0 = ninguno (la oscura de siempre). */
    val background: Int,
    /** Una foto llega hasta el borde; un logo lleva aire alrededor. */
    val isPhoto:    Boolean = false,
)

/**
 * Los logos de las listas vienen como quieren: con su fondo blanco, con
 * mucho margen, o transparentes y oscuros (no se veían sobre la casilla).
 * Con fondo propio, la casilla toma su color; transparente, el que contraste.
 */
internal fun logoLook(pixels: IntArray, width: Int, height: Int): LogoLook {
    val border = ArrayList<Int>((width + height) * 2)
    for (x in 0 until width) {
        border += pixels[x]
        border += pixels[(height - 1) * width + x]
    }
    for (y in 0 until height) {
        border += pixels[y * width]
        border += pixels[y * width + width - 1]
    }
    val transparent = border.count { alpha(it) < SEE_THROUGH } * 2 > border.size
    val background = if (transparent) contrastWith(pixels, width, height) else median(border)
    if (!transparent && border.count { difference(it, background) <= SAME_COLOR } < border.size * PLAIN_SHARE) {
        return LogoLook(0, 0, width, height, background, isPhoto = true)
    }
    val drawn = pixels.indices.filter {
        if (transparent) alpha(pixels[it]) >= SEE_THROUGH else difference(pixels[it], background) > DRAWN
    }
    if (drawn.isEmpty()) return LogoLook(0, 0, width, height, background)
    return LogoLook(
        left       = drawn.minOf { it % width },
        top        = drawn.first() / width,
        right      = drawn.maxOf { it % width } + 1,
        bottom     = drawn.last() / width + 1,
        background = background,
    )
}

/** Claro si lo que toca el fondo es sobre todo oscuro. Lo de dentro (letras en su caja) no cuenta. */
private fun contrastWith(pixels: IntArray, width: Int, height: Int): Int {
    val around = intArrayOf(-OUTLINE, OUTLINE, -OUTLINE * width, OUTLINE * width)
    fun touches(i: Int): Boolean {
        val inside = i % width in OUTLINE until width - OUTLINE && i / width in OUTLINE until height - OUTLINE
        return inside && alpha(pixels[i]) > SOLID && around.any { alpha(pixels[i + it]) < SEE_THROUGH }
    }
    val outline = pixels.indices.filter(::touches).map { luminance(pixels[it]) }
    return if (outline.count { it < DARK } > outline.count { it > LIGHT }) LIGHT_CELL else 0
}

private fun median(colors: List<Int>): Int {
    fun channel(shift: Int) = colors.map { it shr shift and BYTE }.sorted()[colors.size / 2] shl shift
    return OPAQUE or channel(RED) or channel(GREEN) or channel(0)
}

private fun alpha(color: Int) = color ushr ALPHA

private fun difference(a: Int, b: Int): Int = maxOf(
    abs((a shr RED and BYTE) - (b shr RED and BYTE)),
    abs((a shr GREEN and BYTE) - (b shr GREEN and BYTE)),
    abs((a and BYTE) - (b and BYTE)),
)

@Suppress("MagicNumber") // Rec. 601
private fun luminance(color: Int): Int =
    ((color shr RED and BYTE) * 299 + (color shr GREEN and BYTE) * 587 + (color and BYTE) * 114) / 1000

/** Deja el logo listo a la medida de su casilla, para que la fila solo pinte una imagen. */
internal class LogoCell(private val width: Int, private val height: Int, private val inset: Int) : Transformation() {
    override val cacheKey: String = "logo-cell-$width-$height-$inset"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val pixels = IntArray(input.width * input.height)
        input.getPixels(pixels, 0, input.width, 0, 0, input.width, input.height)
        val look = logoLook(pixels, input.width, input.height)
        val source = Rect(look.left, look.top, look.right, look.bottom)
        val room = if (look.isPhoto) 0 else inset
        val fit = min((width - room * 2f) / source.width(), (height - room * 2f) / source.height())
        // Los que son casi todo margen se quedan pequeños antes que borrosos.
        val scale = min(fit, max(MAX_ZOOM, height.toFloat() / input.height))
        val w = source.width() * scale
        val h = source.height() * scale
        val target = RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { cell ->
            Canvas(cell).run {
                drawColor(look.background)
                drawBitmap(input, source, target, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }
    }
}

private const val ALPHA = 24
private const val RED = 16
private const val GREEN = 8
private const val BYTE = 0xFF
private const val OPAQUE = BYTE shl ALPHA
private const val LIGHT_CELL = 0xFFF2F2F2.toInt()

private const val SEE_THROUGH = 40
private const val SOLID = 200
private const val DARK = 80
private const val LIGHT = 175

/** Píxeles hasta el borde del dibujo: se salta el suavizado. */
private const val OUTLINE = 2
private const val SAME_COLOR = 24
private const val DRAWN = 40

/** Parte del borde que tiene que ser de un color para darlo por fondo. */
private const val PLAIN_SHARE = 0.6
private const val MAX_ZOOM = 1.6f
