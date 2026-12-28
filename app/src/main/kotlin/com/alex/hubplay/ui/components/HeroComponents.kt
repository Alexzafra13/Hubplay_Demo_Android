package com.alex.hubplay.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.Accent

/**
 * Shared hero-surface bits used by both DetailScreen (movies) and
 * SeriesScreen. Keeping them in one place keeps the two surfaces
 * visually consistent — the back pill, the focus visuals, and the
 * Netflix-style "fill width" pill button all behave identically.
 */

/**
 * Floating back button with the Accent border + scale visual that the
 * rest of the TV-focus surfaces use. Pass alignment / padding via the
 * `modifier` parameter at the call site.
 */
@Composable
fun BackPill(
    onBack:   () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.08f else 1.0f,
        animationSpec = tween(180),
        label         = "back-pill-scale",
    )
    IconButton(
        onClick  = onBack,
        modifier = modifier
            .scale(scale)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, Accent, CircleShape) else Modifier),
    ) {
        Icon(
            imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            tint               = Color.White,
        )
    }
}

/** [GlassButton] con icono y texto. */
@Composable
fun HeroGlassButton(
    label:    String,
    icon:     ImageVector,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    primary:  Boolean = false,
    enabled:  Boolean = true,
    progress: Float? = null,
) {
    val ink = Color.White.copy(alpha = if (enabled) 1f else DISABLED_ALPHA)
    GlassButton(onClick, modifier, primary, enabled, progress) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.padding(start = 20.dp, end = 10.dp).size(24.dp))
        Text(
            text       = label,
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color      = ink,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
            modifier   = Modifier.padding(end = 22.dp),
        )
    }
}

/** "Reanudar 12:34" o, pasada la hora, "Reanudar 1:15:12". */
@Composable
fun resumeLabel(resumeSec: Long): String {
    val h = resumeSec / SECONDS_PER_HOUR
    val m = resumeSec % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val s = resumeSec % SECONDS_PER_MINUTE
    return if (h > 0) {
        stringResource(R.string.detail_resume_hours_format, h, m, s)
    } else {
        stringResource(R.string.detail_resume_format, m, s)
    }
}

private const val DISABLED_ALPHA = 0.45f
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
