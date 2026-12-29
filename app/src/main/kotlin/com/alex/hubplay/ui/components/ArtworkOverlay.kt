package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Artwork
import com.alex.hubplay.data.ArtworkKind
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.focusBorder
import com.alex.hubplay.ui.metadata.ArtworkController
import com.alex.hubplay.ui.metadata.ArtworkState
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * "Cambiar imágenes": carátula, fondo y logo de un título, en grande para
 * poder compararlos. Primero la que se usa y las guardadas; luego las de TMDb
 * y fanart.tv. OK pone una nueva; en una guardada, pregunta si usarla o borrarla.
 */
@Composable
internal fun ArtworkOverlay(state: ArtworkState, controller: ArtworkController) {
    val tabs = remember { FocusRequester() }
    val rail = remember { FocusRequester() }
    val trailer = LocalTrailerHost.current
    var asking by remember { mutableStateOf<Artwork?>(null) }
    HideShellSidebar(hidden = true)
    BackHandler(onBack = controller::close)
    LaunchedEffect(Unit) {
        trailer.hideNow()
        runCatching { tabs.requestFocus() }
    }
    // Al cerrar el panel, a la imagen que lo abrió.
    LaunchedEffect(asking == null) {
        if (asking != null || state.loading) return@LaunchedEffect
        withFrameNanos { }
        runCatching { rail.requestFocus() }
    }
    AuroraBackground(Modifier.focusProperties { onExit = { cancelFocusChange() } }.focusGroup()) {
        Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
            ArtworkHeader(busy = state.busy || state.loading)
            KindTabs(state.kind, tabs, onShow = controller::show, onConfirm = { runCatching { rail.requestFocus() } })
            Images(state, rail) { artwork ->
                when {
                    state.busy || artwork.inUse -> Unit
                    artwork.savedId != null     -> asking = artwork
                    else                        -> controller.use(artwork)
                }
            }
        }
        asking?.let { SavedImagePanel(it, controller, onDismiss = { asking = null }) }
    }
}

@Composable
private fun ArtworkHeader(busy: Boolean) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier              = Modifier.padding(horizontal = EDGE),
    ) {
        Text(
            text       = stringResource(R.string.artwork_title),
            style      = MaterialTheme.typography.titleLarge,
            color      = TextPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
    }
}

/** Carátula, fondo o logo: pasar por uno ya enseña los suyos. */
@Composable
private fun KindTabs(selected: ArtworkKind, focus: FocusRequester, onShow: (ArtworkKind) -> Unit, onConfirm: () -> Unit) {
    val lens = remember { LiquidLens(horizontal = true) }
    val selectedTab = remember { FocusRequester() }
    LaunchedEffect(selected) { lens.point(selected) }
    Box(
        Modifier
            .padding(start = EDGE, top = 16.dp, bottom = 20.dp)
            .glassBar(RoundedCornerShape(BAR_CORNER))
            .focusRequester(focus)
            .focusProperties { onEnter = { selectedTab.requestFocus() } }
            .focusGroup()
            .padding(BAR_INSET),
    ) {
        LensRow(lens, corner = BAR_CORNER - BAR_INSET) {
            ArtworkKind.entries.forEach { kind ->
                val isSelected = kind == selected
                val resting = if (isSelected) TextPrimary else TextSecondary
                BasicText(
                    text     = stringResource(kind.label),
                    style    = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color    = { lerp(resting, BgBase, lens.cover(kind)) },
                    modifier = (if (isSelected) Modifier.focusRequester(selectedTab) else Modifier)
                        .onFocusChanged { if (it.isFocused && !isSelected) onShow(kind) }
                        .lensRow(lens, kind)
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onConfirm)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Images(state: ArtworkState, focus: FocusRequester, onClick: (Artwork) -> Unit) {
    if (state.shown.isEmpty()) {
        if (!state.loading) {
            Text(
                text     = state.error ?: stringResource(R.string.artwork_empty),
                style    = MaterialTheme.typography.titleMedium,
                color    = if (state.error != null) MaterialTheme.colorScheme.error else TextSecondary,
                modifier = Modifier.padding(horizontal = EDGE),
            )
        }
        return
    }
    // Cada tipo, su fila: ni el desplazamiento ni el foco del anterior valen.
    key(state.kind) {
        BaseRail(
            title              = null,
            items              = state.shown,
            onFocused          = {},
            railFocusRequester = focus,
            modifier           = Modifier.padding(start = EDGE - RAIL_PADDING),
        ) { artwork, onFocused, modifier ->
            ImageCard(artwork, onFocused = { onFocused(artwork) }, onClick = { onClick(artwork) }, modifier = modifier)
        }
    }
}

@Composable
private fun ImageCard(artwork: Artwork, onFocused: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val focus = animateFloatAsState(if (focused) 1f else 0f, tween(FOCUS_MS), label = "artwork-focus")
    val size = artwork.kind.card
    Column(
        modifier = modifier
            .width(size.width)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        AsyncImage(
            model              = artwork.previewUrl,
            contentDescription = null,
            // Un logo no se recorta: se ve entero sobre gris.
            contentScale       = if (artwork.kind == ArtworkKind.Logo) ContentScale.Fit else ContentScale.Crop,
            modifier           = Modifier
                .graphicsLayer {
                    val scale = 1f + FOCUS_GROWTH * focus.value
                    scaleX = scale
                    scaleY = scale
                }
                .fillMaxWidth()
                .height(size.height)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .focusBorder { focus.value }
                .padding(if (artwork.kind == ArtworkKind.Logo) 16.dp else 0.dp),
        )
        Text(
            text     = caption(artwork),
            style    = MaterialTheme.typography.labelLarge,
            color    = if (artwork.inUse) Accent else if (focused) TextPrimary else TextSecondary,
            maxLines = 1,
            modifier = Modifier.padding(top = 12.dp, start = 2.dp),
        )
    }
}

/** "En uso", "Guardada" o, si es nueva, "ES · 2000 × 3000". */
@Composable
private fun caption(artwork: Artwork): String = when {
    artwork.inUse           -> stringResource(R.string.artwork_in_use)
    artwork.savedId != null -> stringResource(R.string.artwork_saved)
    else                    -> listOfNotNull(
        artwork.language?.uppercase(),
        "${artwork.width} × ${artwork.height}".takeIf { artwork.width > 0 },
    ).joinToString(" · ")
}

/** Usar o borrar una guardada; borrar pregunta otra vez, con el foco en no hacerlo. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SavedImagePanel(
    artwork:    Artwork,
    controller: ArtworkController,
    onDismiss:  () -> Unit,
) {
    var deleting by remember { mutableStateOf(false) }
    SidePanel(
        title     = stringResource(if (deleting) R.string.artwork_delete_ask else R.string.artwork_saved),
        onDismiss = onDismiss,
        level     = PanelLevel(key = deleting, onBack = if (deleting) ({ deleting = false }) else null),
        tall      = true,
    ) {
        if (deleting) {
            PanelRow(stringResource(R.string.action_cancel), onClick = { deleting = false })
            PanelRow(
                label   = stringResource(R.string.artwork_delete),
                onClick = {
                    controller.delete(artwork)
                    onDismiss()
                },
            )
        } else {
            PanelRow(
                label   = stringResource(R.string.artwork_use),
                onClick = {
                    controller.use(artwork)
                    onDismiss()
                },
            )
            PanelRow(stringResource(R.string.artwork_delete), onClick = { deleting = true }, chevron = true)
        }
    }
}

private class CardSize(val width: Dp, val height: Dp)

private val ArtworkKind.card: CardSize
    get() = when (this) {
        ArtworkKind.Poster   -> CardSize(200.dp, 300.dp)
        ArtworkKind.Backdrop -> CardSize(400.dp, 225.dp)
        ArtworkKind.Logo     -> CardSize(280.dp, 158.dp)
    }

@get:StringRes
private val ArtworkKind.label: Int
    get() = when (this) {
        ArtworkKind.Poster   -> R.string.artwork_poster
        ArtworkKind.Backdrop -> R.string.artwork_backdrop
        ArtworkKind.Logo     -> R.string.artwork_logo
    }

private val EDGE = 48.dp

/** Lo que [BaseRail] ya deja a los lados. */
private val RAIL_PADDING = 24.dp
private val BAR_CORNER = 21.dp
private val BAR_INSET = 4.dp
private const val FOCUS_MS = 180
private const val FOCUS_GROWTH = 0.04f
