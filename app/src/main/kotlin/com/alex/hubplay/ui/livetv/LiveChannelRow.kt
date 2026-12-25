package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import com.alex.hubplay.R
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import java.time.Instant

/** Las tres columnas de una fila, de izquierda a derecha. */
internal enum class LiveColumn { Logo, Now, Next }

/** Lo que una fila enseña además del canal. */
@Immutable
internal data class LiveRowState(
    val now:        EpgProgram?,
    val next:       EpgProgram?,
    val time:       Instant,
    val isFavorite: Boolean,
    /** Columna elegida si es la fila actual; null en las demás. */
    val column:     LiveColumn?,
    /** Su guía aún no ha llegado: no decir que no tiene. */
    val isLoading:  Boolean,
)

/** Con qué se escriben las filas: uno para toda la lista, que guarda los textos ya medidos. */
@Immutable
internal class LiveRowText(val measurer: TextMeasurer, base: TextStyle) {
    val title = base.merge(TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold))
    val subtitle = base.merge(TextStyle(fontSize = 12.sp, lineHeight = 15.sp))
    val initials = base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
}

@Composable
internal fun rememberLiveRowText(): LiveRowText {
    val measurer = rememberTextMeasurer(cacheSize = MEASURED_TEXTS)
    val base = LocalTextStyle.current
    return remember(measurer, base) { LiveRowText(measurer, base) }
}

/**
 * Un canal: logo, lo que echan y lo siguiente. El foco es de la fila entera
 * y ←/→ solo cambian qué celda se pinta: así ↑/↓ nunca saltan de columna.
 * Sin guía, una sola celda ancha con el nombre del canal.
 *
 * Fondos y textos se dibujan en un solo nodo: en cada paso del mando entra
 * una fila nueva, y crearla con un nodo por texto y por caja daba tirones
 * en la Mi TV.
 */
@Composable
internal fun LiveChannelRow(
    channel:  LiveChannel,
    state:    LiveRowState,
    text:     LiveRowText,
    onFocus:  () -> Unit,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    fun look(column: LiveColumn) = when {
        state.column != column -> CellLook.Normal
        focused                -> CellLook.Focused
        else                   -> CellLook.Current
    }
    var logoFailed by remember(channel.logoUrl) { mutableStateOf(false) }
    val noLogo = channel.logoUrl.isNullOrBlank() || logoFailed
    val initials = if (noLogo) (channel.logoInitials ?: initialsFromName(channel.name)).take(2) else null
    val logo = look(LiveColumn.Logo)
    val now = CellContent(
        title    = state.now?.title ?: channel.name,
        subtitle = state.now?.let { listOfNotNull(channel.numberLabel, remainingLabel(it, state.time)).joinToString("  ·  ") }
            ?: channelNumberLabel(channel),
        progress = state.now?.progressAt(state.time),
        look     = look(LiveColumn.Now),
    )
    val next = state.next?.let {
        CellContent(it.title, "${clock(it.startTime)} – ${clock(it.endTime)}", progress = null, look(LiveColumn.Next))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(LIVE_ROW_HEIGHT)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .semantics {
                val texts = listOfNotNull(initials, now.title, now.subtitle, next?.title, next?.subtitle)
                set(SemanticsProperties.Text, texts.map(::AnnotatedString))
            }
            .drawWithCache {
                val gap = LIVE_CELL_GAP.toPx()
                val start = LOGO_WIDTH.toPx() + gap
                val width = if (next == null) size.width - start else (size.width - start - gap) / 2
                val drawLogo = logoCell(initials, logo, text)
                val drawNow = programCell(now, start, width, text)
                val drawNext = next?.let { programCell(it, start + width + gap, width, text) }
                onDrawBehind {
                    drawLogo()
                    drawNow()
                    drawNext?.invoke(this)
                }
            },
    ) {
        if (initials == null) {
            // Enfocado, deja ver el contorno.
            val inset = if (logo == CellLook.Focused) LOGO_FOCUS_INSET else 0.dp
            AsyncImage(
                model              = rememberLogoRequest(channel.logoUrl),
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                onError            = { logoFailed = true },
                modifier           = Modifier
                    .width(LOGO_WIDTH)
                    .fillMaxHeight()
                    .padding(inset)
                    .clip(RoundedCornerShape(CELL_RADIUS - inset / 2)),
            )
        }
        if (state.isFavorite) {
            Icon(
                imageVector        = Icons.Filled.Star,
                contentDescription = stringResource(R.string.cd_favorite),
                tint               = Accent,
                modifier           = Modifier.offset(x = LOGO_WIDTH - STAR_SIZE - 2.dp, y = 2.dp).size(STAR_SIZE),
            )
        }
    }
}

@Composable
private fun rememberLogoRequest(url: String?): ImageRequest {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    return remember(url, context, density) {
        with(density) {
            val width = LOGO_WIDTH.roundToPx()
            val height = LIVE_ROW_HEIGHT.roundToPx()
            ImageRequest.Builder(context)
                .data(url)
                .size(width * 2, height * 2)
                .transformations(LogoCell(width, height, LOGO_INSET.roundToPx()))
                .build()
        }
    }
}

/** Una celda de programa ya resuelta a textos. */
private data class CellContent(val title: String, val subtitle: String?, val progress: Float?, val look: CellLook)

/** Blanco translúcido: el color lo pone el fondo ([rememberAmbient]). */
private enum class CellLook(val background: Color, val primary: Color, val secondary: Color, val bar: Color, val track: Color) {
    Normal(Color.White.copy(alpha = 0.13f), Color.White, Color.White.copy(alpha = 0.82f), Color.White.copy(alpha = 0.75f), LiveShade),
    Current(Color.White.copy(alpha = 0.28f), Color.White, Color.White.copy(alpha = 0.9f), Color.White, LiveShade),
    Focused(Color.White, BgBase, BgBase.copy(alpha = 0.75f), Accent, BgBase.copy(alpha = 0.25f)),
}

private fun CacheDrawScope.line(value: String, style: TextStyle, text: LiveRowText, maxWidth: Float): TextLayoutResult =
    text.measurer.measure(
        text        = value,
        style       = style,
        overflow    = TextOverflow.Ellipsis,
        maxLines    = 1,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(0)),
        density     = this,
    )

/** Título y, debajo, el detalle con lo que va de programa cruzando lo que quede de celda. */
private fun CacheDrawScope.programCell(cell: CellContent, left: Float, width: Float, text: LiveRowText): DrawScope.() -> Unit {
    val inset = 12.dp.toPx()
    val room = width - inset * 2
    val title = line(cell.title, text.title, text, room)
    val subtitle = cell.subtitle?.let { line(it, text.subtitle, text, room) }
    val spacing = 1.dp.toPx()
    val height = title.size.height + if (subtitle == null) 0f else spacing + subtitle.size.height
    val top = ((size.height - height) / 2).toInt().toFloat()
    val textLeft = left + inset
    return {
        drawRoundRect(cell.look.background, Offset(left, 0f), Size(width, size.height), CornerRadius(CELL_RADIUS.toPx()))
        drawText(title, cell.look.primary, Offset(textLeft, top))
        if (subtitle != null) {
            val subtitleTop = top + title.size.height + spacing
            drawText(subtitle, cell.look.secondary, Offset(textLeft, subtitleTop))
            if (cell.progress != null) {
                val barLeft = textLeft + subtitle.size.width + 8.dp.toPx()
                drawProgress(cell.progress, cell.look, Offset(barLeft, subtitleTop + subtitle.size.height / 2f), textLeft + room - barLeft)
            }
        }
    }
}

private fun DrawScope.drawProgress(progress: Float, look: CellLook, leftCenter: Offset, width: Float) {
    if (width <= 0f) return
    val height = 2.dp.toPx()
    val topLeft = leftCenter.copy(y = leftCenter.y - height / 2)
    val radius = CornerRadius(height / 2)
    drawRoundRect(look.track, topLeft, Size(width, height), radius)
    drawRoundRect(look.bar, topLeft, Size(width * progress.coerceIn(0f, 1f), height), radius)
}

/** Siempre sobre fondo oscuro: muchos logos son blancos y con el foco se perderían. */
private fun CacheDrawScope.logoCell(initials: String?, look: CellLook, text: LiveRowText): DrawScope.() -> Unit {
    val cell = Size(LOGO_WIDTH.toPx(), size.height)
    val label = initials?.let { line(it, text.initials, text, cell.width) }
    return {
        val radius = CornerRadius(CELL_RADIUS.toPx())
        if (look == CellLook.Focused) {
            val border = 2.dp.toPx()
            drawRoundRect(Color.White, Offset.Zero, cell, radius)
            drawRoundRect(BgBase, Offset(border, border), Size(cell.width - border * 2, cell.height - border * 2), radius)
        } else {
            drawRoundRect(LiveShade, Offset.Zero, cell, radius)
        }
        label?.let {
            drawText(it, Color.White.copy(alpha = 0.8f), Offset((cell.width - it.size.width) / 2, (cell.height - it.size.height) / 2))
        }
    }
}

private val CELL_RADIUS = 6.dp
private val STAR_SIZE = 11.dp
private val LOGO_INSET = 5.dp
private val LOGO_FOCUS_INSET = 4.dp

/** Textos medidos que se guardan: unas cuatro pantallas de filas. */
private const val MEASURED_TEXTS = 96

/** Negro translúcido de los logos, las pestañas y la hora. */
internal val LiveShade = Color.Black.copy(alpha = 0.55f)

internal val LIVE_ROW_HEIGHT = 44.dp
internal val LOGO_WIDTH = 66.dp
internal val LIVE_CELL_GAP = 4.dp
