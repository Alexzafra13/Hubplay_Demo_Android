@file:Suppress("MatchingDeclarationName")

package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgElevated
import com.alex.hubplay.ui.theme.TextSecondary

// ═══════════════════════════════════════════════════════════════════════════
//  Panel lateral para todo lo que despliega opciones (Opciones y pistas del
//  reproductor, "Ver más" de la ficha). Entra desde la derecha sobre un velo,
//  el vídeo o la ficha siguen viéndose a la izquierda. Es un overlay, no un
//  `Dialog`/`ModalBottomSheet`: una ventana nueva costaba 0,5-0,9 s en el TV
//  box y el foco quedaba en modo táctil.
//
//  Filas con el mismo lenguaje que los botones de la ficha: sin foco
//  transparentes, con foco blanco sólido y texto oscuro. La opción elegida
//  lleva un check en acento a la izquierda. Atrás vuelve un nivel
//  ([onBack]) o cierra ([onDismiss]); el foco no sale del panel.
// ═══════════════════════════════════════════════════════════════════════════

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

/** Panel con [title] (y [subtitle]) y el contenido del nivel [level]. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SidePanel(
    title:        String,
    onDismiss:    () -> Unit,
    subtitle:     String? = null,
    level:        PanelLevel = PanelLevel(),
    width:        Dp = PANEL_WIDTH,
    content:      @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = level.onBack ?: onDismiss)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(PANEL_ENTER_MS, easing = FastOutSlowInEasing)) }
    val group = remember { FocusRequester() }
    LaunchedEffect(level.key) {
        runCatching { (level.initialFocus ?: group).requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = enter.value }
            .background(Color.Black.copy(alpha = SCRIM_ALPHA)),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer { translationX = (1f - enter.value) * PANEL_SLIDE.toPx() }
                .width(width)
                .fillMaxHeight()
                .background(BgElevated.copy(alpha = PANEL_ALPHA))
                .padding(horizontal = 20.dp, vertical = 28.dp),
        ) {
            Text(
                text       = title,
                style      = MaterialTheme.typography.headlineSmall,
                color      = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis,
                modifier   = Modifier.padding(horizontal = 12.dp),
            )
            subtitle?.let {
                Text(
                    text     = it,
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.padding(top = 16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .focusRequester(group)
                    .focusProperties { exit = { FocusRequester.Cancel } }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
    }
}

/** Título pequeño de sección dentro del panel ("SUBTÍTULOS", "REPARTO"). */
@Composable
fun PanelSection(text: String) {
    Text(
        text       = text.uppercase(),
        style      = MaterialTheme.typography.labelMedium,
        color      = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier   = Modifier.padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
    )
}

/**
 * Fila del panel. [value] sale a la derecha en gris (lo elegido en un
 * submenú) y [chevron] indica que abre otro nivel. [selected] no nulo es
 * una opción de una lista: reserva el hueco del check (así la lista queda
 * alineada) y lo pinta si es true.
 */
@Composable
fun PanelRow(
    label:     String,
    onClick:   () -> Unit,
    modifier:  Modifier = Modifier,
    value:     String? = null,
    selected:  Boolean? = null,
    chevron:   Boolean = false,
    /** Segunda línea bajo el texto (personaje de un actor…). */
    detail:    String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(ROW_FOCUS_MS), label = "panel-row")
    val fg = lerp(Color.White, PanelFocusedContent, f)
    val muted = lerp(TextSecondary, PanelFocusedMuted, f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .clip(RoundedCornerShape(ROW_CORNER))
            .onFocusChanged { focused = it.isFocused }
            .background(Color.White.copy(alpha = f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selected != null) {
            Box(modifier = Modifier.size(ICON_SIZE), contentAlignment = Alignment.Center) {
                if (selected) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = lerp(Accent, PanelFocusedContent, f))
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text       = label,
                style      = MaterialTheme.typography.bodyLarge,
                color      = fg,
                fontWeight = if (selected == true || focused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis,
            )
            detail?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        value?.let {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1)
        }
        if (chevron) {
            Icon(
                imageVector        = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint               = muted,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ROW_CORNER))
            .onFocusChanged { focused = it.isFocused }
            .background(Color.White.copy(alpha = if (focused) INFO_FOCUS_ALPHA else 0f))
            .clickable { }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Text(text = value, style = MaterialTheme.typography.bodyLarge, color = Color.White)
    }
}

private val PANEL_WIDTH = 400.dp
private val PANEL_SLIDE = 80.dp
private val ROW_HEIGHT = 44.dp
private val ROW_CORNER = 10.dp
private val ICON_SIZE = 22.dp
private val PanelFocusedContent = Color(0xFF0B0F17)
private val PanelFocusedMuted = Color(0xFF4A5163)
private const val PANEL_ENTER_MS = 220
private const val ROW_FOCUS_MS = 120
private const val PANEL_ALPHA = 0.97f
private const val SCRIM_ALPHA = 0.5f
private const val INFO_FOCUS_ALPHA = 0.08f
