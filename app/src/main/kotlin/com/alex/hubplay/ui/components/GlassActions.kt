package com.alex.hubplay.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase

/** Varios iconos en una cápsula de cristal, con la gota yendo de uno a otro. */
@Composable
internal fun GlassCapsule(lens: LiquidLens, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Box(modifier.glassBar(CircleShape).padding(CAPSULE_INSET)) {
        LensRow(lens, corner = GLASS_HEIGHT, keepsMark = false, content = content)
    }
}

/** [id] fijo: el dibujo cambia (play y pausa) y la gota no debe moverse. [active], en acento (ya en favoritos). */
internal class GlassAction(
    val id:      String,
    val icon:    ImageVector,
    val label:   String,
    val active:  Boolean = false,
    val onClick: () -> Unit,
)

/** Icono de una [GlassCapsule]. */
@Composable
internal fun GlassIcon(lens: LiquidLens, action: GlassAction, modifier: Modifier = Modifier, size: Dp = CAPSULE_ICON) {
    val resting = if (action.active) Accent else Color.White
    val color = remember(lens, action.id, resting) { { lerp(resting, BgBase, lens.cover(action.id)) } }
    Box(
        modifier         = modifier
            .lensRow(lens, action.id)
            .size(size)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = action.onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter            = rememberVectorPainter(action.icon),
            tint               = color,
            contentDescription = action.label,
            modifier           = Modifier.size(size * ICON_SHARE),
        )
    }
}

private val CAPSULE_INSET = 4.dp

/** Con el margen de la cápsula, el alto de los botones de al lado. */
private val CAPSULE_ICON = GLASS_HEIGHT - CAPSULE_INSET * 2
private const val ICON_SHARE = 0.54f
