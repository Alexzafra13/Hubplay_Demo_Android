package com.alex.hubplay.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.LiquidLens
import com.alex.hubplay.ui.components.lensRow
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase

/** Fila de Ajustes; el fondo del foco lo pone la lente de la columna. */
@Composable
internal fun SettingRow(
    lens:     LiquidLens,
    text:     RowText,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    row:      Any = text.label,
    trailing: @Composable RowScope.(cover: () -> Float) -> Unit = {},
) {
    val cover = remember(lens, row) { { lens.cover(row) } }
    Row(
        modifier              = modifier
            .fillMaxWidth()
            .lensRow(lens, row)
            // Sin el gris de Material encima: el foco ya se ve.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .heightIn(min = ROW_HEIGHT)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        text.icon?.let {
            Icon(
                painter            = rememberVectorPainter(it),
                tint               = { strongColor(cover()) },
                contentDescription = null,
                modifier           = Modifier.size(22.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                text     = text.label,
                style    = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color    = { strongColor(cover()) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            text.detail?.let {
                BasicText(
                    text     = it,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = { softColor(cover()) },
                    maxLines = DETAIL_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing(cover)
    }
}

/** Fila que abre otra pantalla. */
@Composable
internal fun LinkRow(lens: LiquidLens, text: RowText, onClick: () -> Unit, modifier: Modifier = Modifier) {
    SettingRow(lens, text, onClick, modifier) { cover -> Chevron(cover) }
}

/** Para lo que cuesta deshacer: el primer OK pregunta en la propia fila; al irse el foco se olvida. */
@Composable
internal fun ConfirmRow(
    lens:      LiquidLens,
    text:      RowText,
    onConfirm: () -> Unit,
    modifier:  Modifier = Modifier,
    row:       Any = text.label,
    trailing:  @Composable RowScope.(cover: () -> Float) -> Unit = {},
) {
    var asking by remember { mutableStateOf(false) }
    val shown = if (asking) RowText(text.label, stringResource(R.string.action_press_again), text.icon) else text
    SettingRow(
        lens     = lens,
        text     = shown,
        onClick  = {
            if (asking) onConfirm()
            asking = !asking
        },
        modifier = modifier.onFocusChanged { if (!it.hasFocus) asking = false },
        row      = row,
        trailing = trailing,
    )
}

/** Fila con interruptor. */
@Composable
internal fun SwitchRow(lens: LiquidLens, text: RowText, checked: Boolean, onToggle: () -> Unit, row: Any) {
    val state = stringResource(if (checked) R.string.home_layout_shown else R.string.home_layout_hidden)
    SettingRow(lens, text, onToggle, Modifier.semantics { stateDescription = state }, row = row) { cover ->
        Switch(checked, cover)
    }
}

/** Lo que hará OK en la fila, dicho a la derecha. */
@Composable
internal fun RowAction(@StringRes label: Int, cover: () -> Float) {
    BasicText(stringResource(label), style = MaterialTheme.typography.labelLarge, color = { softColor(cover()) })
}

@Composable
private fun Chevron(cover: () -> Float) {
    Icon(
        painter            = rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight),
        tint               = { softColor(cover()) },
        contentDescription = null,
        modifier           = Modifier.size(24.dp),
    )
}

/** El mando del interruptor se alarga al cruzar, como la lente de la lista. */
@Composable
private fun Switch(checked: Boolean, cover: () -> Float) {
    val at = animateFloatAsState(
        targetValue   = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label         = "switch",
    )
    Spacer(
        Modifier.size(width = 46.dp, height = 26.dp).drawBehind {
            val t = at.value.coerceIn(0f, 1f)
            val off = lerp(Color.White.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.18f), cover())
            drawRoundRect(lerp(off, Accent, t), cornerRadius = CornerRadius(size.height / 2))
            val inset = 3.dp.toPx()
            val knob = size.height - inset * 2
            val stretch = knob * SWITCH_STRETCH * t * (1f - t)
            val x = inset + (size.width - inset * 2 - knob - stretch) * t
            drawRoundRect(Color.White, Offset(x, inset), Size(knob + stretch, knob), CornerRadius(knob / 2))
        },
    )
}

/** Texto principal: blanco, y oscuro sobre la lente blanca. */
internal fun strongColor(cover: Float): Color = lerp(Color.White, BgBase, cover)

internal fun softColor(cover: Float): Color = lerp(Color.White.copy(alpha = 0.66f), BgBase.copy(alpha = 0.68f), cover)

private val ROW_HEIGHT = 58.dp
private const val SWITCH_STRETCH = 1.6f

/** Tres: la fecha y las dos líneas de la huella de un certificado. */
private const val DETAIL_LINES = 3
