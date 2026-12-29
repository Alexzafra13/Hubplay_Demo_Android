package com.alex.hubplay.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRailContent
import com.alex.hubplay.ui.home.components.NoBringIntoView
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Lo que asoma del rail SIGUIENTE bajo el que tiene el foco: su encabezado y el borde de sus tarjetas. */
internal val NEXT_RAIL_PEEK = 62.dp

/** Fundido sobre el borde inferior: tapa las tarjetas que asoman, no el encabezado. */
private val RAILS_BOTTOM_FADE = 18.dp

private val BottomFade = Brush.verticalGradient(0f to Color.Transparent, 1f to BgBase)

/**
 * Los rails de Inicio, cada uno con su título encima, como en Plex: al bajar,
 * el que se va sube con el suyo y deja el hueco en el que aparece el nuevo.
 *
 * Columna con todos los rails y no perezosa: son pocos y así subir o bajar no
 * compone ni mide nada (cada rail es una capa que se mueve) y el foco siempre
 * encuentra el de al lado.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeRailsColumn(
    rails:         List<HomeRailContent>,
    state:         HomeRailsState,
    heroHeight:    Dp,
    actions:       HomeActions,
    onItemFocused: (Content) -> Unit,
    onLongSelect:  (Content) -> Unit,
) {
    val density = LocalDensity.current
    // Dónde empieza cada rail: la suma de los de encima.
    val tops = remember(rails, density) {
        rails.runningFold(0f) { top, rail -> top + with(density) { rail.config.height.toPx() } }
    }
    // Lo que ha avanzado la columna: el rail que empieza ahí es el que está bajo el título.
    val offset = remember {
        val index = Snapshot.withoutReadObservation { rails.indexOfFirst { it.config.id == state.activeRailId } }
        Animatable(tops.getOrElse(index) { 0f }, visibilityThreshold = 1f)
    }
    val heroPx = with(density) { heroHeight.toPx() }

    FollowActiveRail(rails, tops, state, offset)
    KeepFocusInRails(rails, state)

    Box(Modifier.fillMaxSize().onFocusChanged { state.hasFocus = it.hasFocus }) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoView) {
            Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(top = heroHeight)) {
                rails.forEachIndexed { index, rail ->
                    key(rail.config.id) {
                        RailSlot(rail, state, isFirst = index == 0, Modifier.travel(offset, tops[index], heroPx)) {
                            if (heroReady(rail.config.id, index, state)) {
                                val before = tops[index] - tops.getOrElse(index - 1) { -1f }
                                RailHero(rail, state, Modifier.above(heroHeight).appearInGap(offset, tops[index], before))
                            }
                            HomeRailRow(
                                rail          = rail,
                                actions       = actions,
                                initialItemId = remember { Snapshot.withoutReadObservation { state.lastItemId(rail.config.id) } },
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
 * El título del rail con foco está desde el principio; los demás se preparan
 * de uno en uno con Inicio ya en pantalla, para que al llegar a su rail no
 * haya que componerlos ni esperar a su logo.
 */
@Composable
private fun heroReady(railId: String, index: Int, state: HomeRailsState): Boolean {
    var prepared by remember { mutableStateOf(false) }
    val active by remember(railId, index) {
        derivedStateOf { state.activeRailId.let { if (it == null) index == 0 else it == railId } }
    }
    LaunchedEffect(Unit) {
        delay(HEROES_AFTER_MS + index * HERO_EVERY_MS)
        prepared = true
    }
    return prepared || active
}

/**
 * El rail con foco se coloca bajo el título. Se observa con snapshotFlow y
 * no como clave de composición: leerlo en composición recomponía Inicio
 * entero justo en el fotograma de la pulsación.
 */
@Composable
private fun FollowActiveRail(
    rails:  List<HomeRailContent>,
    tops:   List<Float>,
    state:  HomeRailsState,
    offset: Animatable<Float, AnimationVector1D>,
) {
    val currentTops by rememberUpdatedState(rails.mapIndexed { i, rail -> rail.config.id to tops[i] }.toMap())
    LaunchedEffect(offset) {
        var shownId = state.activeRailId
        snapshotFlow { state.activeRailId to currentTops[state.activeRailId] }.collectLatest { (id, top) ->
            if (top == null) return@collectLatest
            if (id == shownId) {
                // Mismo rail en otro sitio (ha aparecido uno encima): sin animar, no se nota.
                offset.snapTo(top)
            } else {
                shownId = id
                state.isMoving = true
                try {
                    // ~300 ms, como Plex. Muelle y no curva: con la cruceta mantenida
                    // sigue a la velocidad que llevaba en vez de arrancar en cada rail.
                    offset.animateTo(top, spring(Spring.DampingRatioNoBouncy, RAIL_STIFFNESS))
                } finally {
                    state.isMoving = false
                }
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
 * Sube con la columna y, al dejar de ser el del foco, además lo que ocupa el
 * título: se lleva el suyo y abre el hueco para el siguiente. Capa propia: el
 * rail solo se mueve, no se vuelve a dibujar.
 */
private fun Modifier.travel(offset: Animatable<Float, *>, top: Float, heroPx: Float): Modifier = graphicsLayer {
    val gone = ((offset.value - top) / size.height).coerceIn(0f, 1f)
    translationY = -offset.value - gone * heroPx
    alpha = if (gone < 1f) 1f else 0f
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Aparece cuando el rail de encima, de alto [before], ya ha dejado sitio. */
private fun Modifier.appearInGap(offset: Animatable<Float, *>, top: Float, before: Float): Modifier = graphicsLayer {
    val left = (top - offset.value) / before
    alpha = (1f - left / HERO_APPEARS_AT).coerceIn(0f, 1f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Ocupa los [height] que hay justo encima del rail, sin contar en su tamaño. */
private fun Modifier.above(height: Dp): Modifier = this
    .wrapContentHeight(Alignment.Top, unbounded = true)
    .offset(y = -height)
    .height(height)

/** Con el rail anterior a falta de esta parte por salir, el título empieza a verse. */
private const val HERO_APPEARS_AT = 0.35f
private const val RAIL_STIFFNESS = 500f
private const val HEROES_AFTER_MS = 1_000L
private const val HERO_EVERY_MS = 80L
