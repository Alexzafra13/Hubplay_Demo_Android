package com.alex.hubplay.ui.livetv

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Los dos tonos (grados) de los que sale el fondo de la pantalla. */
@Immutable
internal data class AmbientHues(val main: Float, val second: Float)

/** El fondo ya pintado. [behindVideo] rellena su hueco mientras no hay vídeo ni imagen. */
@Immutable
internal class Ambient(val image: ImageBitmap, val behindVideo: Color)

/** Azul HubPlay y verde agua: cuando el canal no da ningún color. */
private val BrandHues = AmbientHues(main = 200f, second = 174f)

private const val FULL_CIRCLE = 360f
private const val HUE_BINS = 24
private const val BIN_WIDTH = FULL_CIRCLE / HUE_BINS
private const val MIN_SATURATION = 0.2f
private const val MIN_VALUE = 0.15f

/** Con menos color que esto (peso medio por píxel) la imagen cuenta como gris. */
private const val MIN_COLOR = 0.02f
private const val MIN_HUE_GAP = 40f
private const val SECOND_SHARE = 0.2f

/** Sin un segundo color claro en la imagen, un vecino del principal. */
private const val NEIGHBOUR_HUE = 28f

/** El tono que más pesa y otro bien distinto (o un vecino); null si la imagen no tiene color. */
internal fun ambientHues(pixels: IntArray): AmbientHues? {
    val weight = FloatArray(HUE_BINS)
    val x = FloatArray(HUE_BINS)
    val y = FloatArray(HUE_BINS)
    pixels.forEach { pixel ->
        val hsv = pixel.toHsv() ?: return@forEach
        val bin = (hsv.hue / BIN_WIDTH).toInt().coerceIn(0, HUE_BINS - 1)
        val angle = Math.toRadians(hsv.hue.toDouble())
        weight[bin] += hsv.weight
        x[bin] += hsv.weight * cos(angle).toFloat()
        y[bin] += hsv.weight * sin(angle).toFloat()
    }
    if (weight.sum() < MIN_COLOR * pixels.size || pixels.isEmpty()) return null
    fun hueOf(bin: Int) = normalizeHue(Math.toDegrees(atan2(y[bin], x[bin]).toDouble()).toFloat())
    val best = weight.indices.maxBy { weight[it] }
    val main = hueOf(best)
    val second = weight.indices
        .filter { weight[it] >= weight[best] * SECOND_SHARE && hueGap(hueOf(it), main) >= MIN_HUE_GAP }
        .maxByOrNull { weight[it] }
    return AmbientHues(main, second?.let(::hueOf) ?: normalizeHue(main - NEIGHBOUR_HUE))
}

private fun normalizeHue(hue: Float) = (hue % FULL_CIRCLE + FULL_CIRCLE) % FULL_CIRCLE

private fun hueGap(a: Float, b: Float) = abs(a - b).let { minOf(it, FULL_CIRCLE - it) }

private class HueSample(val hue: Float, val weight: Float)

/** null si es transparente, gris o casi negro: no aporta color. */
@Suppress("MagicNumber") // Fórmula estándar RGB → HSV.
private fun Int.toHsv(): HueSample? {
    val r = (this shr 16 and 0xFF) / 255f
    val g = (this shr 8 and 0xFF) / 255f
    val b = (this and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val delta = max - minOf(r, g, b)
    val opaque = (this ushr 24) > 127
    if (!opaque || max < MIN_VALUE || delta / max < MIN_SATURATION) return null
    val sector = when (max) {
        r    -> (g - b) / delta
        g    -> (b - r) / delta + 2f
        else -> (r - g) / delta + 4f
    }
    return HueSample(normalizeHue(sector * 60f), delta)
}

// Oscuro arriba (ficha) y vivo abajo (lista), como Plex. Los brillos son
// fijos: del canal solo sale el tono, así el texto blanco siempre se lee.
private const val MAX_LUMINANCE = 0.1f

private fun corner(hue: Float, saturation: Float, value: Float): Color {
    val color = Color.hsv(hue, saturation, value)
    // Los verdes y amarillos brillan mucho más que los azules con el mismo valor.
    var dimmed = color
    var step = 1f
    while (dimmed.luminance() > MAX_LUMINANCE) {
        step -= DIM_STEP
        dimmed = Color.hsv(hue, saturation, value * step)
    }
    return dimmed
}

private const val DIM_STEP = 0.05f
private const val AMBIENT_WIDTH = 96
private const val AMBIENT_HEIGHT = 54

/** Hueco del vídeo, en fracción de pantalla: arriba a la derecha, dos tercios. */
private const val VIDEO_LEFT = 1f / 3f
private const val VIDEO_BOTTOM = 2f / 3f

/** Dónde el vídeo está ya limpio (desde la izquierda) y dónde empieza a irse (por abajo). */
private const val CLEAR_FROM_X = 0.66f
private const val FADE_FROM_Y = 0.28f

/** Sombra suave arriba, para la hora. */
private const val TOP_SHADE = 0.35f
private const val TOP_SHADE_END = 0.16f

@Suppress("MagicNumber") // smoothstep: 3t² − 2t³.
private fun smooth(from: Float, to: Float, at: Float): Float {
    val t = ((at - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Cuánto tapa el fondo en ese punto: todo, salvo el hueco del vídeo. */
private fun coverAt(x: Float, y: Float): Float {
    val left = 1f - smooth(VIDEO_LEFT, CLEAR_FROM_X, x)
    val bottom = smooth(FADE_FROM_Y, VIDEO_BOTTOM - 1f / AMBIENT_HEIGHT, y)
    val top = TOP_SHADE * (1f - smooth(0f, TOP_SHADE_END, y))
    return 1f - (1f - left) * (1f - bottom) * (1f - top)
}

/**
 * El fondo entero en una textura diminuta que se estira a toda la pantalla:
 * degradado entre cuatro esquinas y, en el alfa, el hueco por el que se ve
 * el vídeo. Se pinta encima de él, así se funden sin costuras y de una vez.
 */
internal fun ambientOf(hues: AmbientHues): Ambient {
    val topLeft = corner(hues.second, saturation = 0.5f, value = 0.15f)
    val topRight = corner(hues.main, saturation = 0.55f, value = 0.22f)
    val bottomLeft = corner(hues.main, saturation = 0.8f, value = 0.48f)
    val bottomRight = corner(hues.second, saturation = 0.62f, value = 0.42f)
    fun colorAt(x: Float, y: Float) = lerp(lerp(topLeft, topRight, x), lerp(bottomLeft, bottomRight, x), y)
    val pixels = IntArray(AMBIENT_WIDTH * AMBIENT_HEIGHT) { i ->
        val x = (i % AMBIENT_WIDTH) / (AMBIENT_WIDTH - 1f)
        val y = (i / AMBIENT_WIDTH) / (AMBIENT_HEIGHT - 1f)
        colorAt(x, y).copy(alpha = coverAt(x, y)).toArgb()
    }
    val bitmap = Bitmap.createBitmap(pixels, AMBIENT_WIDTH, AMBIENT_HEIGHT, Bitmap.Config.ARGB_8888)
    return Ambient(bitmap.asImageBitmap(), behindVideo = colorAt(1f - VIDEO_LEFT, 1f - VIDEO_BOTTOM))
}

private const val SAMPLE_SIZE = 64
private const val CACHED_IMAGES = 64

/** Tonos ya sacados, por URL: al volver del reproductor el fondo sale con su color. */
private val huesByUrl = LruCache<String, AmbientHues>(CACHED_IMAGES)

/** El fondo con los colores de [imageUrl]; mientras carga (o si es gris), los de [colorHex]. */
@Composable
internal fun rememberAmbient(imageUrl: String?, colorHex: String?): Ambient {
    val context = LocalContext.current
    val fallback = remember(colorHex) {
        parseHex(colorHex)?.let { ambientHues(intArrayOf(it.toArgb())) } ?: BrandHues
    }
    val hues by produceState(imageUrl?.let(huesByUrl::get) ?: fallback, imageUrl, fallback) {
        val url = imageUrl?.takeIf { it.isNotBlank() }
        value = url?.let(huesByUrl::get) ?: fallback
        if (url == null || huesByUrl.get(url) != null) return@produceState
        val request = ImageRequest.Builder(context).data(url).size(SAMPLE_SIZE).allowHardware(false).build()
        val image = SingletonImageLoader.get(context).execute(request).image ?: return@produceState
        val found = withContext(Dispatchers.Default) {
            val bitmap = image.toBitmap()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            ambientHues(pixels)
        } ?: fallback
        huesByUrl.put(url, found)
        value = found
    }
    return remember(hues) { ambientOf(hues) }
}
