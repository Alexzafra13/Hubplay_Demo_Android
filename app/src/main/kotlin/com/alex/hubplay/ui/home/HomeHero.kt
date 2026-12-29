package com.alex.hubplay.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.data.IdleController
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.components.bakedScrim
import com.alex.hubplay.ui.components.trailerBackdropAlphaSpec
import com.alex.hubplay.ui.home.components.HeroInfo
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.LiveChannelHeroFallback
import com.alex.hubplay.ui.livetv.ChannelPreviewPlayer
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * El fondo de Inicio: la imagen de lo que tiene el foco, el canal en directo
 * o, cuando arranca, su tráiler (que vive en la raíz, debajo de todo esto).
 *
 * [hero] llega como State y solo se lee aquí: mover el foco no recompone
 * los rails.
 */
@Composable
internal fun HomeHeroBackground(
    hero:           State<Content?>,
    viewModel:      HomeViewModel,
    idleController: IdleController?,
    live:           HomeLivePreview?,
) {
    val item = hero.value
    val backdropAlpha = trailerBackdropAlpha(item, viewModel, idleController)
    val channel = item as? Content.LiveChannel

    // Un canal no usa su logo de fondo: a pantalla completa sale pixelado.
    HomeBackdrop(
        url      = if (channel == null) item?.let { it.backdropUrl ?: it.posterUrl } else null,
        alpha    = { backdropAlpha.value },
        modifier = Modifier.fillMaxSize().drawWithContent {
            clipRect(bottom = size.height * OPAQUE_FROM) { this@drawWithContent.drawContent() }
        },
    )
    if (channel != null && live != null) {
        ChannelPreviewPlayer(
            channel      = remember(channel.id) { channel.toLiveChannel() },
            authState    = live.authState,
            okHttpClient = live.okHttpClient,
            modifier     = Modifier.fillMaxSize(),
            fallback     = { LiveChannelHeroFallback(channel) },
        )
    }
    // Por debajo de [OPAQUE_FROM] la sombra es negro del todo: solo hay que
    // pintarla si detrás hay vídeo (el tráiler o la vista previa del canal).
    Box(Modifier.fillMaxSize().heroScrim { if (backdropAlpha.value < 1f || channel != null) 1f else OPAQUE_FROM })
}

/** El título de un rail: el de su última tarjeta con foco. Al pasar deprisa por varias, solo el de la que se queda. */
@Composable
internal fun RailHero(rail: HomeRailContent, state: HomeRailsState, modifier: Modifier = Modifier) {
    val id = rail.config.id
    var shownId by remember { mutableStateOf(Snapshot.withoutReadObservation { state.lastItemId(id) }) }
    LaunchedEffect(state, id) {
        snapshotFlow { state.lastItemId(id) }.collectLatest { focusedId ->
            if (focusedId != shownId) delay(TITLE_DELAY_MS)
            shownId = focusedId
        }
    }
    HeroInfo(item = rail.items.firstOrNull { it.id == shownId } ?: rail.items.firstOrNull(), modifier = modifier)
}

/**
 * Pide el tráiler de [item] al host de la raíz y dice cuánto se ve el fondo:
 * 1 lo tapa, 0 lo deja a la vista.
 */
@Composable
private fun trailerBackdropAlpha(
    item:           Content?,
    viewModel:      HomeViewModel,
    idleController: IdleController?,
): State<Float> {
    val host = LocalTrailerHost.current
    val info by viewModel.trailerInfo.collectAsState()
    val trailer = info?.takeIf { it.itemId == item?.id }
    val revealed = host.revealed.value && host.current.value?.itemId == item?.id

    DisposableEffect(trailer) {
        val token = trailer?.let { host.activate(it.itemId, it.key, it.site) }
        onDispose { token?.let(host::deactivate) }
    }
    // Tarjeta sin tráiler: el anterior se quita ya, con su audio. Sin esto
    // seguía medio segundo, enseñando el final de YouTube sobre la nueva.
    LaunchedEffect(trailer) { if (trailer == null) host.hideNow() }
    // Al abrir la ficha, el tráiler sigue por donde iba.
    LaunchedEffect(host) { snapshotFlow { host.currentTimeSec.value }.collect(viewModel::onTrailerTimeUpdate) }
    DisposableEffect(revealed) {
        if (revealed) idleController?.setSuspended(true)
        onDispose { if (revealed) idleController?.setSuspended(false) }
    }
    return animateFloatAsState(
        targetValue   = if (revealed) 0f else 1f,
        animationSpec = trailerBackdropAlphaSpec(revealed, host.fadeOutOnHide.value),
        label         = "backdrop-fade",
    )
}

private fun Content.LiveChannel.toLiveChannel() = LiveChannel(
    id           = id,
    name         = title,
    number       = 0,
    groupName    = "",
    category     = "",
    logoUrl      = logoUrl,
    logoInitials = logoInitials,
    logoBg       = logoBg,
    logoFg       = logoFg,
    libraryId    = "",
    isActive     = true,
    healthStatus = "ok",
)

/** Sombra a la izquierda (título) y abajo (rails), en una sola pasada. */
internal fun Modifier.heroScrim(heightFraction: () -> Float): Modifier = bakedScrim("home", heightFraction) {
    val leftWidth = size.width * LEFT_FRACTION
    val top = size.height * BOTTOM_FROM
    drawRect(
        brush = Brush.horizontalGradient(colorStops = LeftStops, endX = leftWidth),
        size  = Size(leftWidth, size.height),
    )
    drawRect(
        brush   = Brush.verticalGradient(colorStops = BottomStops, startY = top, endY = size.height * OPAQUE_FROM),
        topLeft = Offset(0f, top),
        size    = Size(size.width, size.height - top),
    )
}

private const val TITLE_DELAY_MS = 150L
private const val LEFT_FRACTION   = 0.55f
private const val BOTTOM_FROM     = 0.42f

/** Desde aquí hacia abajo (altura de pantalla) solo hay rails sobre negro. */
private const val OPAQUE_FROM     = 0.86f

private val LeftStops = arrayOf(
    0f to BgBase.copy(alpha = 0.92f),
    0.55f to BgBase.copy(alpha = 0.70f),
    1f to Color.Transparent,
)

private val BottomStops = arrayOf(
    0f to Color.Transparent,
    0.26f to BgBase.copy(alpha = 0.50f),
    0.66f to BgBase.copy(alpha = 0.88f),
    1f to BgBase,
)
