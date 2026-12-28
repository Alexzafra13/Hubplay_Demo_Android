package com.alex.hubplay.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextMuted
import com.alex.hubplay.ui.theme.TextPrimary

/**
 * Ancho de la franja colapsada (solo iconos). Es lo que el contenido
 * reserva a la izquierda en todas las pantallas de primer nivel; la
 * expansión flota por encima del contenido sin desplazarlo.
 */
val SIDEBAR_WIDTH = 56.dp

/** Ancho expandido: icono + label + aire. */
private val SidebarExpandedWidth = 228.dp

private val SidebarRowHeight   = 44.dp
private val SidebarIconPill    = 36.dp
private val SidebarBrandHeight = 30.dp

private const val LABEL_FADE_IN_MS  = 180
private const val LABEL_FADE_OUT_MS = 120
private const val BG_EXPAND_MS      = 180
private const val BG_COLLAPSE_MS    = 140

/** Plegado, la marca es un cuadrado redondeado con solo el icono; abierto, la gota abraza la etiqueta. */
private val MarkCorner = 10.dp
private val LensHeight = 38.dp
private val RowInset   = 9.dp
private val IconInset  = 9.dp
private val LabelSlide = 10.dp

/** Hasta dónde llega el fondo abierto: más allá de las filas, para apagarse despacio. */
private val OpenBackdrop = 330.dp

/** Casi opaco bajo las etiquetas y un final largo: sin canto que corte el contenido. */
private val SidebarBrush = Brush.horizontalGradient(
    0f    to BgBase.copy(alpha = 0.97f),
    0.45f to BgBase.copy(alpha = 0.97f),
    0.62f to BgBase.copy(alpha = 0.84f),
    0.78f to BgBase.copy(alpha = 0.46f),
    0.90f to BgBase.copy(alpha = 0.16f),
    1f    to Color.Transparent,
)

/**
 * Menú lateral único de HubPlay. Colapsado enseña solo iconos con el
 * logo arriba; al recibir foco se expande con las etiquetas y el
 * wordmark, montado por encima del contenido (el caller decide el
 * scrim, ver [TvShell]).
 *
 * Tres estados por fila, claramente distintos a 3 metros:
 * - **Foco** (el cursor del mando): la gota blanca de [LensColumn].
 * - **Activo** (la pantalla en la que estás): icono y label en primario y,
 *   sin el foco en el menú, la marca de cristal de la gota detrás. Se ve
 *   también colapsado, así siempre sabes dónde estás.
 * - **Resto**: icono y label apagados.
 *
 * Sin blur real (API 30 en boxes baratas): el "glass" es un degradado
 * horizontal opaco→transparente en el borde derecho.
 */
@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun NavSidebar(
    selectedTab:      Tab?,
    onNavigateToTab:  (Tab) -> Unit,
    onOpenSettings:   () -> Unit,
    visibleTabs:      Set<Tab>,
    onExpandedChange: (Boolean) -> Unit = {},
    modifier:         Modifier = Modifier,
) {
    // Expandido = una fila con foco real, no el del focusGroup: en Mi Box S
    // el grupo no siempre avisa al salir y el menú se quedaba "pegado".
    val lens = remember { LiquidLens() }
    val chrome = LocalShellChrome.current
    val expanded = lens.focused
    LaunchedEffect(expanded) { onExpandedChange(expanded) }
    // Sin el foco en el menú, la gota descansa en la sección abierta.
    val selectedRow = selectedTab?.let { stringResource(it.labelRes) }
    LaunchedEffect(expanded, selectedRow) { if (!expanded) lens.point(selectedRow) }

    // Al entrar en el menú (← desde el contenido) el foco aterriza en la
    // sección ACTIVA, no en la fila que quede más cerca en vertical: desde
    // el hero de Inicio se llegaba a "Películas" y desorientaba.
    val activeRequester = chrome?.menuEntry ?: remember { FocusRequester() }

    // El ancho del layout cambia de golpe (un solo relayout) y lo que se
    // anima es solo el DIBUJO del fondo, que se despliega leyendo el valor en
    // la fase de dibujo. Antes se animaba el ancho del layout: cada frame
    // volvía a medir todas las filas y la apertura se notaba lenta en la tele.
    val layoutWidth = if (expanded) SidebarExpandedWidth else SIDEBAR_WIDTH
    val bgWidth = animateDpAsState(
        targetValue   = if (expanded) OpenBackdrop else SIDEBAR_WIDTH,
        animationSpec = tween(if (expanded) BG_EXPAND_MS else BG_COLLAPSE_MS, easing = FastOutSlowInEasing),
        label         = "sidebar-bg-width",
    )

    Box(
        modifier = modifier
            .width(layoutWidth)
            .fillMaxHeight()
            .drawBehind {
                val alpha = if (chrome?.clearRail == true) openedFraction(bgWidth.value) else 1f
                // El fondo sobresale del menú: con inset el degradado toma ese ancho.
                inset(left = 0f, top = 0f, right = size.width - bgWidth.value.toPx(), bottom = 0f) {
                    drawRect(SidebarBrush, alpha = alpha)
                }
            },
    ) {
        LensColumn(
            lens      = lens,
            keepsMark = true,
            markCorner = MarkCorner,
            modifier  = Modifier
                .width(layoutWidth)
                .fillMaxHeight()
                .padding(horizontal = RowInset)
                .focusProperties {
                    enter = { activeRequester }
                    // → desde el menú: vuelve a donde estabas en la pantalla
                    // (si la pantalla lo dice), no a lo que quede más cerca.
                    // Por arriba, por abajo y por la izquierda no hay nada:
                    // seguir pulsando no debe sacar el foco del menú.
                    exit = { direction ->
                        when (direction) {
                            FocusDirection.Right -> chrome?.contentEntry?.invoke() ?: FocusRequester.Default
                            FocusDirection.Up, FocusDirection.Down, FocusDirection.Left -> FocusRequester.Cancel
                            else -> FocusRequester.Default
                        }
                    }
                },
        ) {
            SidebarBrand(expanded = expanded)

            Spacer(Modifier.weight(1f))

            // Índices estables por Tab (ordinal) — una fila oculta
            // simplemente no aparece y no descoloca al resto.
            // Si ninguna fila es la activa (pantalla sin Tab, p.ej. detalle),
            // el requester cae en Inicio para que `enter` siempre resuelva.
            val fallbackIsHome = selectedTab == null
            Tab.entries.filter { it in visibleTabs }.forEach { tab ->
                val active = tab == selectedTab
                SidebarRow(
                    lens     = lens,
                    icon     = tab.icon,
                    label    = stringResource(tab.labelRes),
                    active   = active,
                    expanded = expanded,
                    onClick  = { onNavigateToTab(tab) },
                    modifier = if (active || (fallbackIsHome && tab == Tab.Home)) {
                        Modifier.focusRequester(activeRequester)
                    } else {
                        Modifier
                    },
                )
            }

            Spacer(Modifier.weight(1f))

            SidebarRow(
                lens     = lens,
                icon     = Icons.Default.Settings,
                label    = stringResource(R.string.home_sidebar_settings),
                active   = false,
                expanded = expanded,
                onClick  = onOpenSettings,
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun openedFraction(width: Dp): Float =
    ((width - SIDEBAR_WIDTH) / (OpenBackdrop - SIDEBAR_WIDTH)).coerceIn(0f, 1f)

/**
 * Logo arriba del rail. Colapsado: solo la marca (el mando), alineada con
 * la columna de iconos. Expandido: el wordmark completo (que ya lleva la
 * marca dentro) en el mismo sitio — un crossfade, nunca los dos a la vez.
 */
@Composable
private fun SidebarBrand(expanded: Boolean) {
    Box(
        modifier = Modifier
            .padding(start = 1.dp, top = 18.dp)
            .height(SidebarBrandHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        AnimatedVisibility(
            visible = !expanded,
            enter   = fadeIn(animationSpec = tween(LABEL_FADE_IN_MS)),
            exit    = fadeOut(animationSpec = tween(LABEL_FADE_OUT_MS)),
        ) {
            Image(
                painter            = painterResource(R.drawable.brand_mark),
                contentDescription = stringResource(R.string.brand_hubplay),
                modifier           = Modifier.size(SidebarIconPill),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter   = fadeIn(animationSpec = tween(LABEL_FADE_IN_MS)),
            exit    = fadeOut(animationSpec = tween(LABEL_FADE_OUT_MS)),
        ) {
            Image(
                painter            = painterResource(R.drawable.brand_wordmark),
                contentDescription = stringResource(R.string.brand_hubplay),
                modifier           = Modifier
                    .padding(start = 2.dp)
                    .height(24.dp),
            )
        }
    }
}

@Composable
private fun SidebarRow(
    lens:     LiquidLens,
    icon:     ImageVector,
    label:    String,
    active:   Boolean,
    expanded: Boolean,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resting = when {
        active -> TextPrimary
        // Abierto, o sobre el color de la pantalla, el gris apagado no se ve.
        expanded || LocalShellChrome.current?.clearRail == true -> TextPrimary.copy(alpha = 0.72f)
        else -> TextMuted
    }
    // Se lee al dibujar: oscurece justo cuando la gota pasa por encima.
    val color = remember(lens, label, resting) { { lerp(resting, BgBase, lens.cover(label)) } }

    // fillMaxWidth: todas las filas comparten el mismo rectángulo. Con ancho
    // "wrap" (etiquetas de distinto largo) la búsqueda de foco a la DERECHA
    // encontraba otra fila del menú más ancha antes que el contenido y el
    // mando se quedaba dando vueltas por el menú.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SidebarRowHeight)
            .lensFocus(lens, label)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier          = Modifier.lensShape(lens, label).height(LensHeight).padding(horizontal = IconInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter            = rememberVectorPainter(icon),
                tint               = color,
                contentDescription = label,
                modifier           = Modifier.size(20.dp),
            )
            SidebarLabel(label = label, color = color, bold = active, visible = expanded)
        }
    }
}

/**
 * Etiqueta de fila: aparece al desplegar el menú con un fundido leído en la
 * fase de dibujo (sin `AnimatedVisibility`, que recomponía cada frame). Al
 * plegar se quita de golpe: el menú ya vuelve a su ancho de iconos.
 */
@Composable
private fun SidebarLabel(label: String, color: () -> Color, bold: Boolean, visible: Boolean) {
    if (!visible) return
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, tween(LABEL_FADE_IN_MS)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.graphicsLayer {
            this.alpha = alpha.value
            translationX = (alpha.value - 1f) * LabelSlide.toPx()
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        Spacer(Modifier.width(14.dp))
        BasicText(
            text     = label,
            color    = color,
            style    = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 9.dp),
        )
    }
}
