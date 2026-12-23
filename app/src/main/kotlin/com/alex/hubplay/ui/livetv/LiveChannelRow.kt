package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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

/**
 * Un canal: logo, lo que echan y lo siguiente. El foco es de la fila entera
 * y ←/→ solo cambian qué celda se pinta: así ↑/↓ nunca saltan de columna.
 * Sin guía, una sola celda ancha con el nombre del canal.
 */
@Composable
internal fun LiveChannelRow(
    channel:  LiveChannel,
    state:    LiveRowState,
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(LIVE_ROW_HEIGHT)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(LIVE_CELL_GAP),
    ) {
        LogoCell(channel, state.isFavorite, look(LiveColumn.Logo))
        val now = state.now
        ProgramCell(
            title    = now?.title ?: channel.name,
            subtitle = if (now != null) remainingLabel(now, state.time) else channelNumberLabel(channel),
            progress = now?.progressAt(state.time),
            look     = look(LiveColumn.Now),
            modifier = Modifier.weight(1f),
        )
        state.next?.let { next ->
            ProgramCell(
                title    = next.title,
                subtitle = "${clock(next.startTime)} – ${clock(next.endTime)}",
                progress = null,
                look     = look(LiveColumn.Next),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Blanco translúcido: el color lo pone el fondo ([rememberAmbient]). */
private enum class CellLook(val background: Color, val primary: Color, val secondary: Color, val bar: Color, val track: Color) {
    Normal(Color.White.copy(alpha = 0.13f), Color.White, Color.White.copy(alpha = 0.82f), Color.White.copy(alpha = 0.75f), LiveShade),
    Current(Color.White.copy(alpha = 0.28f), Color.White, Color.White.copy(alpha = 0.9f), Color.White, LiveShade),
    Focused(Color.White, BgBase, BgBase.copy(alpha = 0.75f), Accent, BgBase.copy(alpha = 0.25f)),
}

@Composable
private fun ProgramCell(title: String, subtitle: String?, progress: Float?, look: CellLook, modifier: Modifier) {
    Box(modifier = modifier.fillMaxHeight().clip(CellShape).background(look.background)) {
        Column(
            modifier            = Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text       = title,
                color      = look.primary,
                fontSize   = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = subtitle, color = look.secondary, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                    if (progress != null) LiveProgress(progress, look, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Lo que va de programa: cruza lo que quede de celda. */
@Composable
private fun LiveProgress(progress: Float, look: CellLook, modifier: Modifier = Modifier) {
    Box(modifier = modifier.height(2.dp).clip(CircleShape).background(look.track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(look.bar))
    }
}

/** Siempre sobre fondo oscuro: muchos logos son blancos y con el foco se perderían. */
@Composable
private fun LogoCell(channel: LiveChannel, isFavorite: Boolean, look: CellLook) {
    Box(
        modifier         = Modifier
            .width(LOGO_WIDTH)
            .fillMaxHeight()
            .clip(CellShape)
            .background(if (look == CellLook.Focused) Color.White else LiveShade)
            .padding(if (look == CellLook.Focused) 2.dp else 0.dp)
            .clip(CellShape)
            .background(if (look == CellLook.Focused) BgBase else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (channel.logoUrl.isNullOrBlank()) {
            Text(
                text       = (channel.logoInitials ?: initialsFromName(channel.name)).take(2),
                color      = Color.White.copy(alpha = 0.8f),
                fontWeight = FontWeight.Bold,
                fontSize   = 13.sp,
            )
        } else {
            AsyncImage(
                model              = channel.logoUrl,
                contentDescription = null,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
        if (isFavorite) {
            Icon(
                imageVector        = Icons.Filled.Star,
                contentDescription = stringResource(R.string.cd_favorite),
                tint               = Accent,
                modifier           = Modifier.align(Alignment.TopEnd).padding(2.dp).size(11.dp),
            )
        }
    }
}

private val CellShape = RoundedCornerShape(6.dp)

/** Negro translúcido de los logos, las pestañas y la hora. */
internal val LiveShade = Color.Black.copy(alpha = 0.55f)

internal val LIVE_ROW_HEIGHT = 44.dp
internal val LOGO_WIDTH = 66.dp
internal val LIVE_CELL_GAP = 4.dp
