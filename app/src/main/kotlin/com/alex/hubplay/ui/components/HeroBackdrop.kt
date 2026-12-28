package com.alex.hubplay.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

// ─── Backdrop ───────────────────────────────────────────────────────────────

/**
 * Capa fija detrás del scroll: backdrop (con el crossfade al tráiler) y los
 * degradados de legibilidad. El tráiler no se monta aquí — vive en
 * TrailerHostOverlay (root); aquí solo se registra el claim y se baja el
 * alpha del backdrop cuando el host lo revela para ESTE item.
 */
@Composable
internal fun HeroBackdrop(item: Content, trailerResumeSec: Long, previewProgress: () -> Float) {
    val trailerKey  = (item as? Content.Movie)?.trailerKey  ?: (item as? Content.Series)?.trailerKey
    val trailerSite = (item as? Content.Movie)?.trailerSite ?: (item as? Content.Series)?.trailerSite

    val trailerHost = LocalTrailerHost.current
    val trailerRevealed = trailerHost.revealed.value &&
        trailerHost.current.value?.itemId == item.id

    LaunchedEffect(item.id, trailerKey, trailerSite, trailerResumeSec) {
        if (trailerKey == null || trailerSite == null) return@LaunchedEffect
        // Si ya suena (se viene de Inicio) sigue sin cortarse; si no, primero se
        // asienta la ficha: arrancar YouTube a la vez la dejaba clavada al abrir.
        if (trailerHost.current.value?.itemId != item.id) delay(TRAILER_SETTLE_MS)
        val token = trailerHost.activate(
            itemId     = item.id,
            videoKey   = trailerKey,
            site       = trailerSite,
            startAtSec = trailerResumeSec,
        )
        try {
            awaitCancellation()
        } finally {
            trailerHost.deactivate(token)
        }
    }

    val backdropAlpha = animateFloatAsState(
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
                    alpha  = backdropAlpha.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )
        // En la vista previa no hay texto que leer: el tráiler se ve sin velo.
        Box(Modifier.fillMaxSize().detailScrim { 1f - previewProgress() })
    }
}

private fun Modifier.detailScrim(alpha: () -> Float): Modifier = bakedScrim(key = "detail", alpha = alpha) {
    drawRect(
        Brush.horizontalGradient(
            0f                 to BgBase.copy(alpha = LEFT_FADE_START_ALPHA),
            LEFT_FADE_MID_STOP to BgBase.copy(alpha = LEFT_FADE_MID_ALPHA),
            1f                 to Color.Transparent,
        ),
    )
    drawRect(
        Brush.verticalGradient(
            0f to Color.Transparent,
            1f to BgBase.copy(alpha = BOTTOM_FADE_ALPHA),
        ),
    )
}

/** Degradado izquierdo de legibilidad y fundido inferior del backdrop. */
private const val LEFT_FADE_START_ALPHA = 0.96f
private const val LEFT_FADE_MID_STOP = 0.6f
private const val LEFT_FADE_MID_ALPHA = 0.72f
private const val BOTTOM_FADE_ALPHA = 0.85f

/** Lo que se espera a que la ficha esté puesta antes de pedir su tráiler. */
private const val TRAILER_SETTLE_MS = 700L

/** Zoom de llegada del fondo de la ficha. */
private const val BACKDROP_ENTRY_SCALE = 1.06f
private const val BACKDROP_SETTLE_MS = 1_400
