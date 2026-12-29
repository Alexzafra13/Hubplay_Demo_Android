@file:Suppress("MatchingDeclarationName")

package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Panel de opciones del reproductor: flota sobre el vídeo, en un cristal que
// coge los colores de la escena, con la gota de los menús. Es un overlay, no
// un `Dialog`/`ModalBottomSheet`: una ventana nueva costaba 0,5-0,9 s en el TV
// box y el foco quedaba en modo táctil. Atrás vuelve un nivel ([PanelLevel])
// o cierra; el foco no sale del panel. Entra y sale con [PanelTransition].

/**
 * Nivel que enseña el panel. [key] cambia al entrar en un submenú: entonces
 * el foco va a [initialFocus] o a la primera fila. Con [onBack] (submenú)
 * Atrás vuelve en vez de cerrar.
 */
class PanelLevel(
    val key:          Any = Unit,
    val onBack:       (() -> Unit)? = null,
    val initialFocus: FocusRequester? = null,
)

/** Panel con [title] y el contenido del nivel [level]. [tall]: de arriba abajo; sobre un vídeo, solo lo que ocupe. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BoxScope.SidePanel(
    title:     String,
    onDismiss: () -> Unit,
    level:     PanelLevel = PanelLevel(),
    tall:      Boolean = false,
    content:   @Composable ColumnScope.() -> Unit,
) {
    val motion = LocalPanelMotion.current
    BackHandler(enabled = !motion.leaving, onBack = level.onBack ?: onDismiss)
    val group = remember { FocusRequester() }
    LaunchedEffect(level.key) {
        runCatching { (level.initialFocus ?: group).requestFocus() }
    }
    val lens = remember(level.key) { LiquidLens() }
    // Un submenú corto no encoge el panel: que no baile al entrar y salir.
    var tallest by remember { mutableIntStateOf(0) }
    val minHeight = with(LocalDensity.current) { tallest.toDp() }
    GlassPane(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .graphicsLayer { translationX = (1f - motion.shown()) * size.width }
            .padding(PANEL_MARGIN)
            .width(PANEL_WIDTH)
            .then(if (tall) Modifier.fillMaxHeight() else Modifier.heightIn(min = minHeight))
            .onSizeChanged { tallest = maxOf(tallest, it.height) },
        behind   = rememberVideoTint(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 18.dp)) {
            PanelTitle(title, isSubmenu = level.onBack != null)
            CompositionLocalProvider(LocalPanelLens provides lens) {
                LensColumn(
                    lens     = lens,
                    corner   = ROW_CORNER,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .focusRequester(group)
                        .focusProperties { exit = { if (motion.leaving) FocusRequester.Default else FocusRequester.Cancel } },
                    content  = content,
                )
            }
        }
    }
}

/** Los colores de lo que se ve, al día mientras el panel esté abierto. */
@Composable
private fun rememberVideoTint(): VideoTint? {
    val frame = LocalVideoFrame.current
    val tint by produceState<VideoTint?>(null, frame) {
        while (true) {
            val seen = frame()?.let { withContext(Dispatchers.Default) { VideoTint.of(it) } }
            if (seen != null && !seen.sameAs(value)) value = seen
            delay(SCENE_EVERY_MS)
        }
    }
    return tint
}

@Composable
private fun PanelTitle(text: String, isSubmenu: Boolean) {
    Row(
        modifier              = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isSubmenu) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(ICON_SIZE), tint = SoftText)
        }
        Text(
            text       = text,
            style      = MaterialTheme.typography.titleLarge,
            color      = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
    }
}

/** Título pequeño de sección dentro del panel ("SUBTÍTULOS"). */
@Composable
fun PanelSection(text: String) {
    Text(
        text       = text.uppercase(),
        style      = MaterialTheme.typography.labelMedium,
        color      = SoftText,
        fontWeight = FontWeight.SemiBold,
        modifier   = Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
    )
}

/** Explicación dentro del panel. No coge el foco. */
@Composable
fun PanelNote(text: String) {
    Text(
        text     = text,
        style    = MaterialTheme.typography.bodyMedium,
        color    = SoftText,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
    )
}

/**
 * Fila del panel. [value] sale a la derecha, apagado (lo elegido en un
 * submenú), y [chevron] indica que abre otro nivel. [selected] no nulo es
 * una opción de una lista: reserva el hueco del check (así la lista queda
 * alineada) y lo pinta si es true.
 */
@Composable
fun PanelRow(
    label:    String,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    value:    String? = null,
    selected: Boolean? = null,
    chevron:  Boolean = false,
) {
    val lens = LocalPanelLens.current
    val row = remember { Any() }
    val ink = remember(lens) { { lerp(Color.White, BgBase, lens.cover(row)) } }
    val soft = remember(lens) { { lerp(SoftText, CoveredSoftText, lens.cover(row)) } }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .lensRow(lens, row)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selected != null) {
            Box(Modifier.size(ICON_SIZE)) {
                if (selected) Icon(rememberVectorPainter(Icons.Default.Check), tint = ink, contentDescription = null)
            }
        }
        BasicText(
            text     = label,
            style    = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected == true) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color    = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        value?.let { BasicText(it, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1) }
        if (chevron) {
            Icon(
                painter            = rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight),
                tint               = soft,
                contentDescription = null,
                modifier           = Modifier.size(ICON_SIZE),
            )
        }
    }
}

/**
 * Dato de solo lectura ("Vídeo  1920×1080 · HEVC"): enfocable para que el
 * scroll del panel llegue a él con el mando, con un realce suave.
 */
@Composable
fun PanelInfo(label: String, value: String) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ROW_CORNER))
            .onFocusChanged { focused = it.isFocused }
            .background(Color.White.copy(alpha = if (focused) INFO_FOCUS_ALPHA else 0f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = SoftText)
        Text(
            text      = value,
            style     = MaterialTheme.typography.bodyMedium,
            color     = Color.White,
            textAlign = TextAlign.End,
            modifier  = Modifier.weight(1f),
        )
    }
}

private val LocalPanelLens = compositionLocalOf { LiquidLens() }

private val PANEL_WIDTH = 372.dp
private val PANEL_MARGIN = 20.dp
private val ROW_HEIGHT = 42.dp
private val ROW_CORNER = 14.dp
private val ICON_SIZE = 22.dp

/** Blanco rebajado y no gris: sobre un cristal con color, el gris se perdía. */
private val SoftText = Color.White.copy(alpha = 0.72f)
private val CoveredSoftText = Color(0xFF4A5163)
private const val INFO_FOCUS_ALPHA = 0.12f

/** Cada cuánto se vuelve a mirar la escena. */
private const val SCENE_EVERY_MS = 2_000L
