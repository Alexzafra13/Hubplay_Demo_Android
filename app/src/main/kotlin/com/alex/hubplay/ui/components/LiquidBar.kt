package com.alex.hubplay.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.AccentLight

/**
 * Barra de lo visto, la misma en tarjetas, botones y reproductor: un tubo de
 * cristal con el líquido dentro. [buffered], lo que ya está descargado;
 * [whiten] lo aclara (0 a 1) cuando el fondo ya es del acento.
 */
internal fun DrawScope.liquidBar(
    tube:     Rect,
    fraction: Float,
    buffered: Float = 0f,
    track:    Color = TubeColor,
    whiten:   Float = 0f,
) {
    val radius = CornerRadius(tube.height / 2)

    // Nunca más corto que ancho: por debajo dejaría de ser redondo.
    fun filled(part: Float) = Size((tube.width * part.coerceIn(0f, 1f)).coerceAtLeast(tube.height), tube.height)
    drawRoundRect(track, tube.topLeft, tube.size, radius)
    if (buffered > fraction) drawRoundRect(BufferedColor, tube.topLeft, filled(buffered), radius)
    if (fraction > 0f) {
        val liquid = Brush.verticalGradient(
            colors = listOf(lerp(AccentLight, Color.White, whiten), lerp(Accent, Color.White, whiten)),
            startY = tube.top - tube.height / 2,
            endY   = tube.bottom,
        )
        drawRoundRect(liquid, tube.topLeft, filled(fraction), radius)
    }
}

/** Tubo de [height] pegado abajo, con [inset] a los lados y [bottom] hasta el borde. */
internal fun DrawScope.tubeAtBottom(height: Float, inset: Float, bottom: Float): Rect =
    Rect(Offset(inset, size.height - bottom - height), Size(size.width - inset * 2, height))

private val TubeColor = Color.White.copy(alpha = 0.24f)
private val BufferedColor = Color.White.copy(alpha = 0.22f)
