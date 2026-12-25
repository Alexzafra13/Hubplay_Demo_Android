package com.alex.hubplay.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary

/**
 * Botón de texto para la tele: apagado en reposo y BLANCO con el foco, como
 * el menú lateral. Los de Material solo aclaran un poco el fondo y a tres
 * metros no se sabe dónde está el mando.
 */
@Composable
fun TvButton(
    label:    String,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    icon:     ImageVector? = null,
    enabled:  Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    Button(
        onClick  = onClick,
        enabled  = enabled,
        shape    = RoundedCornerShape(10.dp),
        colors   = ButtonDefaults.buttonColors(
            containerColor = if (focused) Color.White else Color.White.copy(alpha = IDLE_ALPHA),
            contentColor   = if (focused) BgBase else TextPrimary,
        ),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label)
    }
}

/**
 * Para lo que cuesta deshacer (perder el emparejado de la tele): el primer
 * OK solo pregunta en el propio botón; al irse el foco se olvida.
 */
@Composable
fun ConfirmTvButton(label: String, onConfirm: () -> Unit, icon: ImageVector? = null) {
    var asking by remember { mutableStateOf(false) }
    TvButton(
        label    = if (asking) stringResource(R.string.action_press_again) else label,
        onClick  = {
            if (asking) onConfirm()
            asking = !asking
        },
        modifier = Modifier.onFocusChanged { if (!it.hasFocus) asking = false },
        icon     = icon,
    )
}

private const val IDLE_ALPHA = 0.06f
