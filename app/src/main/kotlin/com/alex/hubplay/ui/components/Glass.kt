package com.alex.hubplay.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Cristal para la tele. La refracción se calcula UNA vez, fuera del hilo
 * principal, y queda en una textura: a la GPU solo le toca estirar una
 * imagen. Hacerlo en vivo con un shader no cabe en los 16 ms de la Mi TV, y
 * así además vale para cualquier Android. [behind]: el vídeo que tiene detrás;
 * sin él, el fondo de [AuroraBackground].
 */
@Composable
fun GlassPane(
    modifier: Modifier = Modifier,
    corner:   Dp = GLASS_PANE_CORNER,
    behind:   VideoTint? = null,
    content:  @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current.density
    val window = LocalWindowInfo.current.containerSize
    val shape = remember(corner) { RoundedCornerShape(corner) }
    var place by remember { mutableStateOf<GlassPlace?>(null) }
    var texture by remember { mutableStateOf<ImageBitmap?>(null) }
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(place, behind) {
        val next = place?.let { withContext(Dispatchers.Default) { it.bake(behind) } } ?: return@LaunchedEffect
        // Al cambiar la escena, de un color a otro sin salto.
        previous = texture.takeIf { behind != null }
        fade.snapTo(if (previous == null) 1f else 0f)
        texture = next
        fade.animateTo(1f, tween(SCENE_FADE_MS))
        previous = null
    }
    Box(
        modifier = modifier
            .onGloballyPositioned {
                val bounds = it.boundsInRoot()
                place = GlassPlace(
                    left = bounds.left, top = bounds.top, size = it.size, window = window,
                    corner = corner.value * density, density = density,
                )
            }
            .clip(shape)
            .drawBehind {
                previous?.let { drawImage(it, dstSize = size.toIntSize()) }
                texture?.let { drawImage(it, dstSize = size.toIntSize(), alpha = fade.value) } ?: drawRect(PaneFallback)
            }
            .border(1.dp, RimBrush, shape),
        content = content,
    )
}

/**
 * Cristal sobre una foto: no hay fondo conocido que refractar, así que solo
 * velo y canto con luz. Una pasada pequeña; sin desenfoque.
 */
fun Modifier.glassBar(shape: Shape): Modifier = this
    .clip(shape)
    .background(BarFill)
    .border(1.dp, RimBrush, shape)

/** Fondo con manchas de color muy apagadas: lo que el cristal deforma. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    var left by remember { mutableStateOf(0f) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { left = it.boundsInRoot().left }
            .drawWithCache {
                val texture = bakeAurora(size, left, window)
                onDrawBehind { drawImage(texture, dstSize = size.toIntSize()) }
            },
        content = content,
    )
}

/** Mancha de color, en fracciones de la ventana. */
private class Blob(val x: Float, val y: Float, val radius: Float, val color: Color, val strength: Float)

private val Blobs = listOf(
    Blob(x = 0.82f, y = 0.00f, radius = 0.46f, color = Color(0xFF2A9CF0), strength = 0.20f),
    Blob(x = 1.00f, y = 0.95f, radius = 0.40f, color = Color(0xFF6D5BE8), strength = 0.16f),
)

/** Color del fondo en un punto; [out] recibe rojo, verde y azul. */
private fun aurora(x: Float, y: Float, window: IntSize, out: FloatArray) {
    val u = x / window.width
    // A la izquierda se apaga: ahí va el menú lateral, que es liso.
    val fade = ((u - FADE_FROM) / (FADE_TO - FADE_FROM)).coerceIn(0f, 1f)
    out[0] = BgBase.red
    out[1] = BgBase.green
    out[2] = BgBase.blue
    for (b in Blobs) {
        val dx = (u - b.x) / b.radius
        val dy = (y / window.height - b.y) * window.height / window.width / b.radius
        val a = exp(-(dx * dx + dy * dy) * 2f) * b.strength * fade
        out[0] += (b.color.red - out[0]) * a
        out[1] += (b.color.green - out[1]) * a
        out[2] += (b.color.blue - out[2]) * a
    }
}

private fun bakeAurora(size: Size, left: Float, window: IntSize): ImageBitmap {
    val rgb = FloatArray(RGB)
    return bake(size.width, size.height, AURORA_SCALE) { x, y ->
        aurora(left + x, y, window, rgb)
        pack(rgb[0], rgb[1], rgb[2])
    }
}

private data class GlassPlace(
    val left:    Float,
    val top:     Float,
    val size:    IntSize,
    val window:  IntSize,
    val corner:  Float,
    val density: Float,
) {
    /**
     * Cada punto mira el fondo desplazado: nada en el centro y cada vez más
     * hacia el canto, como en un vidrio con el borde redondeado. Rojo y azul se
     * desplazan distinto y dejan el filo irisado.
     */
    fun bake(behind: VideoTint?): ImageBitmap? {
        if (size.width == 0 || size.height == 0) return null
        val bezel = BEZEL_DP * density
        val push = PUSH_DP * density
        val halfW = size.width / 2f
        val halfH = size.height / 2f
        val near = FloatArray(RGB)
        val far = FloatArray(RGB)
        return bake(size.width.toFloat(), size.height.toFloat(), GLASS_SCALE) { x, y ->
            val px = x - halfW
            val py = y - halfH
            // Distancia al borde del rectángulo redondeado y hacia dónde queda.
            val qx = abs(px) - (halfW - corner)
            val qy = abs(py) - (halfH - corner)
            val outside = hypot(max(qx, 0f), max(qy, 0f))
            val depth = corner - outside - min(max(qx, qy), 0f)
            val inCorner = qx > 0f && qy > 0f
            val nx = if (inCorner) qx / outside else if (qx > qy) 1f else 0f
            val ny = if (inCorner) qy / outside else if (qx > qy) 0f else 1f
            val sx = if (px < 0f) -nx else nx
            val sy = if (py < 0f) -ny else ny

            val curve = (1f - depth / bezel).coerceIn(0f, 1f).let { it * it }
            val shift = curve * push
            seen(behind, left + x + sx * shift, top + y + sy * shift, near)
            seen(behind, left + x + sx * shift * DISPERSION, top + y + sy * shift * DISPERSION, far)

            // Luz desde arriba a la izquierda; el canto contrario recoge un poco.
            val light = -(sx * LIGHT_X + sy * LIGHT_Y)
            val shine = curve * curve * (if (light > 0f) light else -light * BACK_LIGHT) * SHINE
            pack(lit(near[0], shine), lit(near[1], shine), lit(far[2], shine))
        }
    }

    private fun seen(behind: VideoTint?, x: Float, y: Float, out: FloatArray) =
        behind?.color(x / window.width, y / window.height, out) ?: aurora(x, y, window, out)

    private fun lit(channel: Float, shine: Float): Float = channel * GAIN + BODY + shine
}

/** Pinta una textura [scale] veces más pequeña preguntando el color de cada punto. */
private inline fun bake(width: Float, height: Float, scale: Float, color: (Float, Float) -> Int): ImageBitmap {
    val w = max(1, (width / scale).toInt())
    val h = max(1, (height / scale).toInt())
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        for (x in 0 until w) pixels[y * w + x] = color((x + HALF) * width / w, (y + HALF) * height / h)
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun pack(r: Float, g: Float, b: Float): Int =
    Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f)).value.shr(ARGB_SHIFT).toInt()

val GLASS_PANE_CORNER = 28.dp

private val PaneFallback = Color(0xFF111725)

private val BarFill = Brush.verticalGradient(
    listOf(Color(0xFF3A4256).copy(alpha = 0.62f), Color(0xFF141926).copy(alpha = 0.62f)),
)
private val RimBrush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.28f),
    0.35f to Color.White.copy(alpha = 0.10f),
    0.7f to Color.White.copy(alpha = 0.05f),
    1f to Color.White.copy(alpha = 0.14f),
)

private const val SCENE_FADE_MS = 700
private const val RGB = 3
private const val HALF = 0.5f
private const val ARGB_SHIFT = 32
private const val AURORA_SCALE = 12f
private const val GLASS_SCALE = 4f
private const val FADE_FROM = 0.05f
private const val FADE_TO = 0.22f
private const val BEZEL_DP = 26f
private const val PUSH_DP = 150f
private const val DISPERSION = 1.35f
private const val LIGHT_X = 0.55f
private const val LIGHT_Y = 0.83f
private const val BACK_LIGHT = 0.35f
private const val SHINE = 0.16f
private const val GAIN = 1.12f
private const val BODY = 0.035f
