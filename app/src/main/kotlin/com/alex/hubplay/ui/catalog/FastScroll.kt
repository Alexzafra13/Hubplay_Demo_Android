package com.alex.hubplay.ui.catalog

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.ui.theme.BgBase
import java.text.Normalizer

/**
 * Letra de sección de un título para el paso rápido: la primera letra, sin
 * tildes y en mayúscula; números y símbolos van a "#". El artículo NO se
 * quita: el servidor ordena "El Señor de los Anillos" en la E, y la letra
 * tiene que coincidir con lo que se ve pasar.
 */
internal fun sectionLetter(title: String): String {
    val first = Normalizer.normalize(title, Normalizer.Form.NFD)
        .firstOrNull { it.isLetterOrDigit() }
        ?: return "#"
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}

/**
 * Letra que más se repite alrededor de [index]: un título mal ordenado por el
 * servidor (p. ej. "The Bourne…" entre las D) no hace parpadear la letra.
 */
internal fun dominantLetter(index: Int, titleAt: (Int) -> String?): String =
    ((index - LETTER_WINDOW)..(index + LETTER_WINDOW))
        .mapNotNull { i -> titleAt(i)?.let(::sectionLetter) }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
        .orEmpty()

/** Títulos a cada lado del enfocado que votan la letra. */
private const val LETTER_WINDOW = 4

/**
 * Clave de orden alfabético sin tildes ni mayúsculas, para listas que ordena
 * la app (Colecciones), con el mismo criterio que las del servidor.
 */
fun alphabeticalSortKey(title: String): String =
    Normalizer.normalize(title.trim(), Normalizer.Form.NFD)
        .filter { it.isLetterOrDigit() || it == ' ' }
        .lowercase()

/**
 * Estado del paso rápido de una rejilla: se activa al MANTENER ↑/↓ (repetición
 * de tecla) y se apaga al soltar. Mientras dura, limita el ritmo de las
 * repeticiones: si la tele no da abasto, las teclas se acumulaban y la
 * rejilla seguía bajando sola después de soltar.
 */
@Stable
class FastScrollState {
    var active by mutableStateOf(false)
        private set

    /** Índice del elemento con foco (lo escribe cada celda al enfocarse). */
    var focusedIndex by mutableIntStateOf(0)

    private var lastMoveAt = 0L

    /** true = consumir la tecla (repetición demasiado seguida). */
    internal fun onKey(event: KeyEvent): Boolean {
        val vertical = event.key == Key.DirectionDown || event.key == Key.DirectionUp
        return when {
            !vertical -> false
            event.type == KeyEventType.KeyUp -> {
                active = false
                false
            }
            event.type != KeyEventType.KeyDown -> false
            event.nativeKeyEvent.repeatCount < FAST_SCROLL_AFTER_REPEATS -> false
            else -> {
                active = true
                throttle()
            }
        }
    }

    private fun throttle(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastMoveAt < FAST_SCROLL_MIN_STEP_MS) return true
        lastMoveAt = now
        return false
    }
}

@Composable
fun rememberFastScrollState(): FastScrollState = remember { FastScrollState() }

/** Engancha el paso rápido a las teclas de la rejilla (va en su contenedor). */
fun Modifier.fastScrollKeys(state: FastScrollState): Modifier =
    onPreviewKeyEvent { state.onKey(it) }

/**
 * Atenúa (y difumina en Android 12+, donde hay RenderEffect) la rejilla
 * mientras se pasa rápido, para que las carátulas pasen de fondo. Leído en
 * la fase de dibujo: la rejilla no recompone por esto.
 */
@Composable
fun Modifier.fastScrollBackdrop(state: FastScrollState): Modifier {
    val amount = animateFloatAsState(
        targetValue   = if (state.active) 1f else 0f,
        animationSpec = tween(if (state.active) FADE_IN_MS else FADE_OUT_MS),
        label         = "fast-scroll-backdrop",
    )
    return graphicsLayer {
        val a = amount.value
        alpha = 1f - (1f - DIMMED_ALPHA) * a
        renderEffect = if (a > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val r = BLUR_RADIUS.toPx() * a
            BlurEffect(r, r, TileMode.Decal)
        } else {
            null
        }
    }
}

/**
 * Letra grande en el centro mientras se pasa rápido. Solo esta capa
 * recompone al cambiar de letra (no al cambiar de tarjeta).
 */
@Composable
fun BoxScope.FastScrollLetter(state: FastScrollState, titleAt: (Int) -> String?) {
    val letter by remember(state, titleAt) {
        derivedStateOf { dominantLetter(state.focusedIndex, titleAt) }
    }
    AnimatedVisibility(
        visible  = state.active && letter.isNotEmpty(),
        enter    = fadeIn(tween(FADE_IN_MS)) + scaleIn(tween(FADE_IN_MS), initialScale = POP_SCALE),
        exit     = fadeOut(tween(FADE_OUT_MS)) + scaleOut(tween(FADE_OUT_MS), targetScale = POP_SCALE),
        modifier = Modifier.align(Alignment.Center),
    ) {
        Box(
            modifier = Modifier
                .size(BADGE_SIZE)
                .background(
                    Brush.verticalGradient(
                        0f to BgBase.copy(alpha = BADGE_ALPHA_TOP),
                        1f to BgBase.copy(alpha = BADGE_ALPHA_BOTTOM),
                    ),
                    BadgeShape,
                )
                .border(1.dp, Color.White.copy(alpha = BADGE_BORDER_ALPHA), BadgeShape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState    = letter,
                transitionSpec = {
                    val down = targetState > initialState
                    val enterFrom: (Int) -> Int = { h -> if (down) h / LETTER_SLIDE else -h / LETTER_SLIDE }
                    val exitTo: (Int) -> Int = { h -> -enterFrom(h) }
                    (slideInVertically(tween(LETTER_MS), enterFrom) + fadeIn(tween(LETTER_MS)))
                        .togetherWith(slideOutVertically(tween(LETTER_MS), exitTo) + fadeOut(tween(LETTER_MS)))
                },
                label = "fast-scroll-letter",
            ) { shown ->
                Text(
                    text       = shown,
                    color      = Color.White,
                    fontSize   = LETTER_SIZE,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Scrim de fondo de la letra: un velo radial que oscurece el centro. */
@Composable
fun BoxScope.FastScrollScrim(state: FastScrollState) {
    AnimatedVisibility(
        visible  = state.active,
        enter    = fadeIn(tween(FADE_IN_MS)),
        exit     = fadeOut(tween(FADE_OUT_MS)),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        0f to BgBase.copy(alpha = SCRIM_CENTER_ALPHA),
                        1f to BgBase.copy(alpha = SCRIM_EDGE_ALPHA),
                    ),
                ),
        )
    }
}

/** Repeticiones de tecla antes de considerar que el usuario "mantiene". */
private const val FAST_SCROLL_AFTER_REPEATS = 2

/** Ritmo máximo de filas en paso rápido (~16 filas/s). */
private const val FAST_SCROLL_MIN_STEP_MS = 60L

private const val FADE_IN_MS  = 180
private const val FADE_OUT_MS = 280
private const val LETTER_MS   = 110

/** La letra nueva entra desde un tercio de su alto. */
private const val LETTER_SLIDE = 3

private const val POP_SCALE   = 0.85f
private const val DIMMED_ALPHA = 0.45f
private val BLUR_RADIUS = 18.dp

private val BADGE_SIZE = 180.dp
private val BadgeShape = RoundedCornerShape(36.dp)
private const val BADGE_ALPHA_TOP    = 0.78f
private const val BADGE_ALPHA_BOTTOM = 0.92f
private const val BADGE_BORDER_ALPHA = 0.14f
private val LETTER_SIZE = 104.sp

private const val SCRIM_CENTER_ALPHA = 0.55f
private const val SCRIM_EDGE_ALPHA   = 0.15f
