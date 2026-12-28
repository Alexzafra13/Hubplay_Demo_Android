package com.alex.hubplay.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import com.alex.hubplay.ui.theme.BgBase

/** Copia en miniatura de lo que se está viendo; null si no hay vídeo. */
val LocalVideoFrame = staticCompositionLocalOf<suspend () -> Bitmap?> { { null } }

/**
 * Los colores de un fotograma, difuminados y oscurecidos: lo que se ve a
 * través del cristal de un panel. Por clara que sea la escena, el texto
 * blanco se lee encima.
 */
class VideoTint(private val width: Int, private val height: Int, private val pixels: IntArray) {

    private val rgb = FloatArray(pixels.size * RGB) { i ->
        (pixels[i / RGB] shr (BYTE * (RGB - 1 - i % RGB)) and BYTE_MASK) / BYTE_MASK.toFloat()
    }.let { blur(blur(it)) }

    fun sameAs(other: VideoTint?): Boolean = other != null && pixels.contentEquals(other.pixels)

    /** Color en un punto de la pantalla, en fracciones; [out] recibe rojo, verde y azul. */
    fun color(u: Float, v: Float, out: FloatArray) {
        val x = (u * width - HALF).coerceIn(0f, width - 1f)
        val y = (v * height - HALF).coerceIn(0f, height - 1f)
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = minOf(x0 + 1, width - 1)
        val y1 = minOf(y0 + 1, height - 1)
        val fx = smooth(x - x0)
        val fy = smooth(y - y0)
        for (c in 0 until RGB) {
            val top = at(x0, y0, c) + (at(x1, y0, c) - at(x0, y0, c)) * fx
            val bottom = at(x0, y1, c) + (at(x1, y1, c) - at(x0, y1, c)) * fx
            out[c] = top + (bottom - top) * fy
        }
        val light = out[0] * RED_LIGHT + out[1] * GREEN_LIGHT + out[2] * BLUE_LIGHT
        val gain = STRENGTH / (1f + light * TAMING)
        out[0] = tint(out[0], light, gain, BgBase.red)
        out[1] = tint(out[1], light, gain, BgBase.green)
        out[2] = tint(out[2], light, gain, BgBase.blue)
    }

    private fun tint(channel: Float, light: Float, gain: Float, base: Float) =
        (base + (light + (channel - light) * SATURATION) * gain).coerceIn(0f, 1f)

    private fun at(x: Int, y: Int, channel: Int) = rgb[(y * width + x) * RGB + channel]

    /** Media con los vecinos: sin esto se adivinaban las formas y estorbaban al leer. */
    private fun blur(from: FloatArray) = FloatArray(from.size) { i ->
        val x = i / RGB % width
        val y = i / RGB / width
        var sum = 0f
        var count = 0
        for (yy in maxOf(0, y - BLUR)..minOf(height - 1, y + BLUR)) {
            for (xx in maxOf(0, x - BLUR)..minOf(width - 1, x + BLUR)) {
                sum += from[(yy * width + xx) * RGB + i % RGB]
                count++
            }
        }
        sum / count
    }

    companion object {
        fun of(frame: Bitmap): VideoTint {
            val pixels = IntArray(frame.width * frame.height)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            return VideoTint(frame.width, frame.height, pixels)
        }
    }
}

private fun smooth(t: Float) = t * t * (SMOOTH_A - 2f * t)

private const val RGB = 3
private const val BYTE = 8
private const val BYTE_MASK = 0xFF
private const val HALF = 0.5f
private const val SMOOTH_A = 3f
private const val BLUR = 2
private const val RED_LIGHT = 0.30f
private const val GREEN_LIGHT = 0.59f
private const val BLUE_LIGHT = 0.11f
private const val SATURATION = 1.35f

/** Cuánto color de la escena pasa, y cuánto se frena en las muy claras. */
private const val STRENGTH = 0.44f
private const val TAMING = 0.75f
