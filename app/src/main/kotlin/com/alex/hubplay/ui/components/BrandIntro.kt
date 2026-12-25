package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Lo que mide en pantalla una unidad del dibujo del logo. Ver splash_icon.xml. */
private val INTRO_UNIT = 0.73.dp

// Geometría de brand_wordmark.xml, en sus unidades.
private const val WORDMARK_W = 554f
private const val WORDMARK_H = 179f
private const val MARK_CENTER_X = 68.8f
private const val MARK_CENTER_Y = 84.2f

/** Borde derecho del mando: por ahí asoma el nombre. */
private const val NAME_EDGE_X = 136f

/** brand_mark.xml es el mismo mando en un lienzo de 150, desplazado (1, -10). */
private const val MARK_CANVAS = 150f
private const val MARK_SHIFT_X = -1f
private const val MARK_SHIFT_Y = 10f

/** El nombre sale un poco metido bajo el mando y se separa hasta su sitio. */
private const val NAME_DRIFT = 26f

/** Ancho del borde suave con el que se destapa. */
private const val NAME_SOFT_EDGE = 90f

// Tiempos (ms).
private const val SPLASH_TIMEOUT_MS = 400L
private const val EARLY_READY_MS = 900L
private const val REVEAL_MS = 820
private const val HOLD_MS = 420L
private const val READY_TIMEOUT_MS = 5000L
private const val EXIT_MS = 320
private const val EXIT_ZOOM = 0.06f

// Fotogramas seguidos y a tiempo que piden paso a la animación.
private const val CALM_FRAMES = 4
private const val CALM_FRAME_NS = 25_000_000L
private const val CALM_TIMEOUT_MS = 700L

/** Arranca suave (se ve de dónde sale el nombre) y se posa despacio. */
private val RevealEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

/**
 * Intro de marca, continuación exacta del splash del sistema: el mando que
 * ya estaba en pantalla se desliza a la izquierda y va destapando "HubPlay".
 * El logo se queda hasta que la primera pantalla tiene contenido y entonces
 * se abre hacia ella.
 *
 * Rendimiento: todo es UN nodo que dibuja dos vectores (rasterizados una sola
 * vez) moviéndolos; las animaciones se leen al dibujar, no recomponen, y no
 * hay capas a pantalla completa. Y no arranca mientras la app está montando
 * la pantalla de debajo ([awaitCalmFrames]): con el mando quieto, esos
 * fotogramas perdidos no se ven.
 */
@Composable
fun BrandIntro(onFinished: () -> Unit) {
    val state = remember { IntroState() }
    val mark  = painterResource(R.drawable.brand_mark)
    val name  = painterResource(R.drawable.brand_name)

    DisposableEffect(Unit) {
        BrandIntroGate.onIntroStart()
        onDispose { BrandIntroGate.onIntroEnd() }
    }
    LaunchedEffect(Unit) {
        state.play()
        onFinished()
    }

    Spacer(Modifier.fillMaxSize().drawBehind { drawIntro(state, mark, name) })
}

/**
 * Los valores que mueven el intro y su guion. El mando está entero y en su
 * sitio desde el primer fotograma, sin fundido de entrada: si el sistema ya
 * lo enseñaba, volver a hacerlo aparecer se veía como un parpadeo.
 */
private class IntroState {
    /** Tamaño del mando respecto al final (1 si el splash lo dejó igual). */
    val markScale = Animatable(1f)

    /** 0 = mando solo y centrado; 1 = logo completo. */
    val reveal = Animatable(0f)

    /** 0 = logo sobre fondo opaco; 1 = la app a la vista. */
    val exit = Animatable(0f)

    suspend fun play() {
        withTimeoutOrNull(SPLASH_TIMEOUT_MS) { BrandIntroGate.splashIconScale.filterNotNull().first() }
            ?.let { markScale.snapTo(it) }
        // Si la pantalla está a punto, mejor montarla ANTES de animar.
        withTimeoutOrNull(EARLY_READY_MS) { BrandIntroGate.contentReady.first { it } }
        awaitCalmFrames()
        coroutineScope {
            launch { markScale.animateTo(1f, tween(REVEAL_MS, easing = RevealEasing)) }
            launch { reveal.animateTo(1f, tween(REVEAL_MS, easing = RevealEasing)) }
        }
        delay(HOLD_MS)
        withTimeoutOrNull(READY_TIMEOUT_MS) { BrandIntroGate.contentReady.first { it } }
        awaitCalmFrames()
        exit.animateTo(1f, tween(EXIT_MS, easing = FastOutLinearInEasing))
    }
}

/** Espera a que el hilo principal vaya desahogado, con un tope. */
private suspend fun awaitCalmFrames() {
    withTimeoutOrNull(CALM_TIMEOUT_MS) {
        var last = withFrameNanos { it }
        var calm = 0
        while (calm < CALM_FRAMES) {
            val now = withFrameNanos { it }
            calm = if (now - last <= CALM_FRAME_NS) calm + 1 else 0
            last = now
        }
    }
}

private fun DrawScope.drawIntro(state: IntroState, mark: Painter, name: Painter) {
    val exit = state.exit.value
    drawRect(BgBase, alpha = 1f - exit)

    val unit = INTRO_UNIT.toPx()
    val reveal = state.reveal.value
    // Lo que falta para que el logo entero quede centrado: con reveal = 0 lo
    // que está en el centro de la pantalla es el mando.
    val shift = (WORDMARK_W / 2 - MARK_CENTER_X) * unit * (1f - reveal)
    val top = size.height / 2 - MARK_CENTER_Y * unit

    scale(1f + EXIT_ZOOM * exit) {
        translate(left = (size.width - WORDMARK_W * unit) / 2 + shift, top = top) {
            if (reveal > 0f) drawName(name, unit, reveal, alpha = 1f - exit)
            drawMark(mark, unit, state.markScale.value, alpha = 1f - exit)
        }
    }
}

/**
 * El nombre, destapado desde el mando hacia la derecha. El borde suave es un
 * degradado del color del fondo encima de las letras, no una máscara: una
 * máscara pediría una capa aparte en cada fotograma.
 */
private fun DrawScope.drawName(name: Painter, unit: Float, reveal: Float, alpha: Float) {
    val left  = NAME_EDGE_X * unit
    val soft  = NAME_SOFT_EDGE * unit
    val right = left + (WORDMARK_W * unit + soft - left) * reveal
    clipRect(left = left, top = 0f, right = right, bottom = WORDMARK_H * unit) {
        translate(left = -NAME_DRIFT * unit * (1f - reveal)) {
            with(name) { draw(Size(WORDMARK_W * unit, WORDMARK_H * unit), alpha) }
        }
        if (reveal < 1f) {
            drawRect(
                brush   = Brush.horizontalGradient(0f to Color.Transparent, 1f to BgBase, startX = right - soft, endX = right),
                topLeft = Offset(right - soft, 0f),
                size    = Size(soft, WORDMARK_H * unit),
            )
        }
    }
}

private fun DrawScope.drawMark(mark: Painter, unit: Float, markScale: Float, alpha: Float) {
    val center = Offset(MARK_CENTER_X * unit, MARK_CENTER_Y * unit)
    scale(markScale, pivot = center) {
        translate(left = MARK_SHIFT_X * unit, top = MARK_SHIFT_Y * unit) {
            with(mark) { draw(Size(MARK_CANVAS * unit, MARK_CANVAS * unit), alpha) }
        }
    }
}
