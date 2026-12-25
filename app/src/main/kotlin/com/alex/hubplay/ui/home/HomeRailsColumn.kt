package com.alex.hubplay.ui.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/**
 * Lo que asoma del rail SIGUIENTE bajo el rail con foco (estilo Netflix /
 * Prime): su encabezado entero (12 + 28 + 10 dp) y el borde de arriba de
 * sus tarjetas, que se funde con el fondo. El hero se queda con el resto.
 */
internal val NEXT_RAIL_PEEK = 74.dp

/** Fundido sobre el borde inferior: tapa las tarjetas que asoman, no el encabezado. */
private val RAILS_BOTTOM_FADE = 26.dp

/**
 * Aire bajo el último rail: el scroll topa con el final de la columna y se
 * queda pegado abajo, sin hueco negro, con el rail anterior asomando arriba.
 */
private val LAST_RAIL_BOTTOM_PAD = 16.dp

private val BottomFade = Brush.verticalGradient(0f to Color.Transparent, 1f to BgBase)

/** El desplazamiento vertical lo lleva [FollowActiveRail], no el foco de cada tarjeta. */
@OptIn(ExperimentalFoundationApi::class)
private val NoVerticalBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * Los rails de Inicio. Columna con scroll y no perezosa: son pocos y así
 * todos existen siempre en su sitio; subir o bajar no compone nada y el foco
 * siempre encuentra el rail de al lado.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeRailsColumn(
    rails:         List<HomeRailContent>,
    state:         HomeRailsState,
    actions:       HomeActions,
    onItemFocused: (Content) -> Unit,
    onLongSelect:  (Content) -> Unit,
    modifier:      Modifier = Modifier,
) {
    val density = LocalDensity.current
    // Dónde empieza cada rail: la suma de los de encima.
    val tops = remember(rails, density) {
        rails.runningFold(0f) { top, rail -> top + with(density) { rail.config.height.toPx() } }
    }
    // Solo para arrancar en él: leído dentro de `remember`, no se vuelve a componer al cambiar.
    val startAt = remember {
        val index = Snapshot.withoutReadObservation { rails.indexOfFirst { it.config.id == state.activeRailId } }
        tops.getOrElse(index) { 0f }.roundToInt()
    }
    val scroll = remember { ScrollState(startAt) }

    FollowActiveRail(rails, tops, state, scroll)
    KeepFocusInRails(rails, state)

    Box(modifier.onFocusChanged { state.hasFocus = it.hasFocus }) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoVerticalBringIntoView) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll),
            ) {
                rails.forEachIndexed { index, rail ->
                    key(rail.config.id) {
                        RailSlot(rail, state, isFirst = index == 0, Modifier.fadeAsItLeaves(scroll, tops[index])) {
                            HomeRailRow(
                                rail          = rail,
                                actions       = actions,
                                initialItemId = remember { state.lastItemId(rail.config.id) },
                                requester     = state.requester(rail.config.id),
                                onFocused     = { item ->
                                    state.onItemFocused(rail.config.id, item.id)
                                    onItemFocused(item)
                                },
                                onLongSelect  = onLongSelect,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(LAST_RAIL_BOTTOM_PAD))
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(RAILS_BOTTOM_FADE)
                .background(BottomFade),
        )
    }
}

/** El hueco de un rail: altura fija y el foco entra siempre por su última tarjeta. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RailSlot(
    rail:     HomeRailContent,
    state:    HomeRailsState,
    isFirst:  Boolean,
    modifier: Modifier,
    content:  @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(rail.config.height)
            .fillMaxWidth()
            .focusProperties {
                enter = { state.requester(rail.config.id) }
                // Encima del primero no hay nada: ↑ no debe escaparse al menú lateral.
                if (isFirst) up = FocusRequester.Cancel
            }
            .focusGroup(),
        contentAlignment = Alignment.TopStart,
    ) { content() }
}

/**
 * El rail con foco se coloca arriba del hueco. Se observa con snapshotFlow y
 * no como clave de composición: leerlo en composición recomponía Inicio
 * entero justo en el fotograma de la pulsación.
 */
@Composable
private fun FollowActiveRail(rails: List<HomeRailContent>, tops: List<Float>, state: HomeRailsState, scroll: ScrollState) {
    val currentTops by rememberUpdatedState(rails.mapIndexed { i, rail -> rail.config.id to tops[i] }.toMap())
    LaunchedEffect(scroll) {
        var shownId = state.activeRailId
        snapshotFlow { state.activeRailId to currentTops[state.activeRailId] }.collectLatest { (id, top) ->
            if (top == null) return@collectLatest
            if (id == shownId) {
                // Mismo rail en otro sitio (ha aparecido uno encima): sin animar, no se nota.
                scroll.scrollTo(top.roundToInt())
            } else {
                shownId = id
                scroll.animateScrollTo(
                    value         = top.roundToInt(),
                    // ~250 ms sin rebote; el de por defecto tardaba el doble y con la cruceta se notaba.
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium),
                )
            }
        }
    }
}

/**
 * El foco entra en los rails al abrir Inicio (en el que estaba, si se vuelve
 * de una ficha) y no se pierde si la tarjeta que lo tenía desaparece al
 * renovarse los datos: sin esto caía en la lupa del menú lateral.
 */
@Composable
private fun KeepFocusInRails(rails: List<HomeRailContent>, state: HomeRailsState) {
    LaunchedEffect(Unit) {
        withFrameNanos { }
        state.requestFocus(rails)
    }
    // Se mira al componer, antes de que la tarjeta que ya no está suelte el foco.
    val hadFocus = remember(rails) { state.hasFocus }
    LaunchedEffect(rails) {
        withFrameNanos { }
        if (hadFocus && !state.hasFocus) state.requestFocus(rails)
    }
}

/**
 * El rail que se va por arriba se apaga según se esconde, en vez de quedar
 * cortado en seco sobre el hero (se nota en el último rail, con el anterior
 * asomando). Capa propia: al desplazar la columna el rail solo se mueve, no
 * se vuelve a dibujar; el scroll se lee ahí y no recompone nada.
 */
private fun Modifier.fadeAsItLeaves(scroll: ScrollState, top: Float): Modifier = graphicsLayer {
    val hidden = (scroll.value - top) / size.height
    alpha = (1f - hidden * FADE_SPEED).coerceIn(0f, 1f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Con medio rail escondido ya no se ve el resto. */
private const val FADE_SPEED = 2f
