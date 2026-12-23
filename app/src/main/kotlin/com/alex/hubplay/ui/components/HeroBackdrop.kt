@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.delay

// ─── Vista previa ───────────────────────────────────────────────────────────

/** Modo vista previa: si está activo y qué hacer con cada tecla. */
internal class PreviewMode(
    val active: Boolean,
    val onKey:  (KeyEvent) -> Boolean,
)

/**
 * Con [eligible] (tráiler revelado, página arriba, sin diálogo) y
 * [PREVIEW_IDLE_MS] sin pulsar nada, `active` pasa a true. Cualquier tecla
 * reinicia el contador; si estábamos en vista previa, esa primera tecla se
 * consume (solo "despierta" la ficha), también Atrás: no sale de la ficha.
 */
@Composable
internal fun rememberPreviewMode(eligible: Boolean): PreviewMode {
    var inputTick by remember { mutableIntStateOf(0) }
    var idle      by remember { mutableStateOf(false) }
    LaunchedEffect(eligible, inputTick) {
        idle = false
        if (!eligible) return@LaunchedEffect
        delay(PREVIEW_IDLE_MS)
        idle = true
    }
    val active      = idle && eligible
    val activeState = rememberUpdatedState(active)
    val onKey: (KeyEvent) -> Boolean = remember {
        var swallowBackUp = false
        fun(event: KeyEvent): Boolean {
            // Atrás también solo despierta la ficha (antes salía de ella):
            // se traga su KeyDown y su KeyUp, que es el que dispara el back.
            if (event.type == KeyEventType.KeyUp) {
                val swallow = swallowBackUp && event.key == Key.Back
                if (swallow) swallowBackUp = false
                return swallow
            }
            if (event.type != KeyEventType.KeyDown) return false
            val wasActive = activeState.value
            inputTick++
            if (wasActive && event.key == Key.Back) swallowBackUp = true
            return wasActive
        }
    }
    return PreviewMode(active = active, onKey = onKey)
}

// ─── Backdrop ───────────────────────────────────────────────────────────────

/**
 * Capa fija detrás del scroll: backdrop (con el crossfade al tráiler) y los
 * degradados de legibilidad. El tráiler no se monta aquí — vive en
 * TrailerHostOverlay (root); aquí solo se registra el claim y se baja el
 * alpha del backdrop cuando el host lo revela para ESTE item.
 */
@Composable
internal fun HeroBackdrop(item: Content, trailerResumeSec: Long) {
    val trailerKey  = (item as? Content.Movie)?.trailerKey  ?: (item as? Content.Series)?.trailerKey
    val trailerSite = (item as? Content.Movie)?.trailerSite ?: (item as? Content.Series)?.trailerSite

    val trailerHost = LocalTrailerHost.current
    val trailerRevealed = trailerHost.revealed.value &&
        trailerHost.current.value?.itemId == item.id

    DisposableEffect(item.id, trailerKey, trailerSite, trailerResumeSec) {
        // trailerResumeSec solo se usa si la key es NUEVA; con la misma key
        // (continuidad desde Inicio) el WebView ni se entera.
        val token = if (trailerKey != null && trailerSite != null) {
            trailerHost.activate(
                itemId     = item.id,
                videoKey   = trailerKey,
                site       = trailerSite,
                startAtSec = trailerResumeSec,
            )
        } else {
            null
        }
        onDispose { token?.let { trailerHost.deactivate(it) } }
    }

    val backdropAlpha by animateFloatAsState(
        targetValue   = if (trailerRevealed) 0f else 1f,
        animationSpec = trailerBackdropAlphaSpec(trailerRevealed, trailerHost.fadeOutOnHide.value),
        label         = "backdrop-fade",
    )

    // Al entrar, el fondo se asienta con un zoom suave (de 1,06 a 1): da
    // sensación de llegada sin mover nada más. Una capa, sin recomponer.
    val settle = remember(item.id) { Animatable(BACKDROP_ENTRY_SCALE) }
    LaunchedEffect(item.id) {
        settle.animateTo(1f, tween(BACKDROP_SETTLE_MS, easing = FastOutSlowInEasing))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model              = item.backdropUrl ?: item.posterUrl,
            contentDescription = item.title,
            contentScale       = ContentScale.Crop,
            modifier           = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = settle.value
                    scaleY = settle.value
                }
                .alpha(backdropAlpha),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f                 to BgBase.copy(alpha = LEFT_FADE_START_ALPHA),
                        LEFT_FADE_MID_STOP to BgBase.copy(alpha = LEFT_FADE_MID_ALPHA),
                        1f                 to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to BgBase.copy(alpha = BOTTOM_FADE_ALPHA),
                    ),
                ),
        )
    }
}

/** Degradado izquierdo de legibilidad y fundido inferior del backdrop. */
private const val LEFT_FADE_START_ALPHA = 0.96f
private const val LEFT_FADE_MID_STOP = 0.6f
private const val LEFT_FADE_MID_ALPHA = 0.72f
private const val BOTTOM_FADE_ALPHA = 0.85f

/** Vista previa: espera sin tocar el mando. */
private const val PREVIEW_IDLE_MS = 5_000L

/** Zoom de llegada del fondo de la ficha. */
private const val BACKDROP_ENTRY_SCALE = 1.06f
private const val BACKDROP_SETTLE_MS = 1_400
