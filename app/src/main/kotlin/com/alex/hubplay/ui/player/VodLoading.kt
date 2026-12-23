package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

// ─── Carga ──────────────────────────────────────────────────────────────────

/** Backdrop de carga (fundido) y, ya reproduciendo, la rueda discreta de buffering. */
@Composable
internal fun BoxScope.LoadingAndBuffering(info: VodChromeInfo, showBackdrop: Boolean, buffering: Boolean, error: String?) {
    AnimatedVisibility(
        visible = showBackdrop,
        enter   = fadeIn(animationSpec = tween(FADE_IN_MS)),
        exit    = fadeOut(animationSpec = tween(BACKDROP_FADE_OUT_MS)),
    ) {
        LoadingBackdrop(info = info, error = error)
    }
    // Buffering en mitad de la reproducción: discreto, arriba a la derecha.
    if (buffering && !showBackdrop) {
        CircularProgressIndicator(
            color       = Color.White.copy(alpha = BUFFER_SPINNER_ALPHA),
            strokeWidth = 2.dp,
            modifier    = Modifier
                .align(Alignment.TopEnd)
                .padding(28.dp)
                .size(24.dp),
        )
    }
}

/** Backdrop del item con título y una línea de progreso fina mientras arranca. */
@Composable
private fun LoadingBackdrop(info: VodChromeInfo, error: String?) {
    // Zoom lentísimo del backdrop (Ken Burns) mientras carga: una capa
    // gráfica, sin recomponer. Da vida a la espera sin distraer.
    val zoom = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        zoom.animateTo(KEN_BURNS_SCALE, tween(KEN_BURNS_MS, easing = LinearEasing))
    }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (info.backdropUrl != null) {
            AsyncImage(
                model              = info.backdropUrl,
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                modifier           = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.value
                        scaleY = zoom.value
                    },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f                 to Color.Black.copy(alpha = LOADING_TOP_ALPHA),
                        LOADING_MID_STOP   to Color.Black.copy(alpha = LOADING_MID_ALPHA),
                        1f                 to Color.Black.copy(alpha = LOADING_BOTTOM_ALPHA),
                    ),
                ),
        )
        LoadingCenter(info = info, error = error, modifier = Modifier.align(Alignment.Center))
    }
}

/**
 * Centro de la pantalla de carga: logo del item (o su título), un anillo
 * fino girando y "Cargando…" discreto. Aparece con un fundido suave para
 * no dar un golpe si el vídeo arranca enseguida. Antes era una barrita con
 * texto abajo a la izquierda.
 */
@Composable
private fun LoadingCenter(info: VodChromeInfo, error: String?, modifier: Modifier = Modifier) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(LOADING_FADE_MS)) }
    // El logo "respira" (brillo suave) mientras carga; se lee en graphicsLayer.
    val breath by rememberInfiniteTransition(label = "loading-breath").animateFloat(
        initialValue  = 1f,
        targetValue   = LOGO_BREATH_MIN,
        animationSpec = infiniteRepeatable(
            animation  = tween(LOGO_BREATH_MS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label         = "loading-breath-alpha",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier            = modifier
            .padding(horizontal = CHROME_PADDING)
            .graphicsLayer { alpha = appear.value },
    ) {
        val breathing = Modifier.graphicsLayer { alpha = breath }
        if (!info.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model              = info.logoUrl,
                contentDescription = info.title,
                contentScale       = ContentScale.Fit,
                modifier           = breathing
                    .height(LOADING_LOGO_HEIGHT)
                    .widthIn(max = LOADING_LOGO_MAX_WIDTH),
            )
        } else {
            Text(
                text       = info.title.orEmpty(),
                color      = TextPrimary,
                style      = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign  = TextAlign.Center,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis,
                modifier   = breathing,
            )
        }
        info.subtitle?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text      = it,
                color     = TextSecondary,
                fontSize  = 16.sp,
                textAlign = TextAlign.Center,
                maxLines  = 1,
                overflow  = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(40.dp))
        if (error != null) {
            // Debajo del título, sin pisarlo (antes iba centrado encima).
            Text(
                text      = error,
                color     = MaterialTheme.colorScheme.error,
                style     = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier  = Modifier.widthIn(max = LOADING_ERROR_MAX_WIDTH),
            )
        } else {
            val loadingLabel = stringResource(R.string.player_loading)
            LoadingShimmerLine(
                modifier = Modifier
                    .width(LOADING_LINE_WIDTH)
                    .height(LOADING_LINE_HEIGHT)
                    .semantics { contentDescription = loadingLabel },
            )
        }
    }
}

/**
 * Línea fina bajo el logo con un destello que la recorre de izquierda a
 * derecha, fundido en los extremos. Todo se dibuja en el Canvas leyendo la
 * animación en la fase de dibujo: no recompone nada mientras carga.
 */
@Composable
private fun LoadingShimmerLine(modifier: Modifier = Modifier) {
    val sweep by rememberInfiniteTransition(label = "loading-sweep").animateFloat(
        initialValue  = 0f,
        targetValue   = 1f,
        animationSpec = infiniteRepeatable(tween(SHIMMER_MS, easing = FastOutSlowInEasing)),
        label         = "loading-sweep-x",
    )
    Canvas(modifier = modifier) {
        val track = Brush.horizontalGradient(
            0f to Color.Transparent,
            SHIMMER_MID to Color.White.copy(alpha = TRACK_ALPHA),
            1f to Color.Transparent,
        )
        drawRoundRect(brush = track, cornerRadius = CornerRadius(size.height / 2))
        // El destello mide un tercio y entra/sale por fuera de la línea.
        val glow  = size.width * SHIMMER_GLOW_FRACTION
        val start = -glow + (size.width + glow) * sweep
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                SHIMMER_MID to Color.White,
                1f to Color.Transparent,
                startX = start,
                endX   = start + glow,
            ),
            cornerRadius = CornerRadius(size.height / 2),
        )
    }
}

private const val BACKDROP_FADE_OUT_MS = 500

private const val LOADING_TOP_ALPHA = 0.35f
private const val LOADING_MID_STOP = 0.55f
private const val LOADING_MID_ALPHA = 0.45f
private const val LOADING_BOTTOM_ALPHA = 0.92f

internal const val TRACK_ALPHA = 0.22f

private const val BUFFER_SPINNER_ALPHA = 0.75f

internal val CHROME_PADDING = 48.dp

private val LOADING_LINE_WIDTH = 220.dp
private val LOADING_ERROR_MAX_WIDTH = 620.dp
private val LOADING_LINE_HEIGHT = 2.dp
private const val SHIMMER_MS = 1400
private const val SHIMMER_MID = 0.5f
private const val SHIMMER_GLOW_FRACTION = 0.33f
private const val LOGO_BREATH_MS = 1800
private const val LOGO_BREATH_MIN = 0.72f
private val LOADING_LOGO_HEIGHT = 120.dp
private val LOADING_LOGO_MAX_WIDTH = 520.dp
private const val LOADING_FADE_MS = 400

/** Zoom lento del backdrop durante la carga. */
private const val KEN_BURNS_SCALE = 1.08f
private const val KEN_BURNS_MS = 12_000
