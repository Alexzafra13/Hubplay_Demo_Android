package com.alex.hubplay.ui.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.IdleController
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.ShellContentEntry
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.components.trailerBackdropAlphaSpec
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.HeroInfo
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.LANDSCAPE_RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.LiveChannelHeroFallback
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.RemoveFromContinueOverlay
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.home.components.onLongSelect
import com.alex.hubplay.ui.livetv.ChannelPreviewPlayer
import com.alex.hubplay.ui.theme.BgBase
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/**
 * Intervalo de auto-rotación del carousel del hero. Coincide con el
 * cliente web (HeroBanner.tsx, HERO_INTERVAL=8000). Se pausa cuando
 * cualquier card de rail tiene foco.
 */
private const val HERO_AUTOROTATE_MS = 8000L

/** Altura FIJA de cada rail (título + tira de cards + caption). Una
 *  constante por estilo evita los "cards aplastados" que producía
 *  `fillParentMaxHeight(0.70)` durante la animación del peso del padre.
 *
 *  - Landscape (240×135 + caption 40): 46 (header) + 135 + 40 + 7 ≈ 228dp.
 *    Para "Seguir viendo": el fotograma del episodio
 *    con la barra de progreso es lo que Netflix/Plex enseñan ahí.
 *  - Portrait (130×195 + caption 40): 46 + 195 + 40 + 4 ≈ 285dp. Para
 *    "Recientes" / "Tendencias": la CARÁTULA es lo que identifica una
 *    peli o serie; el poster va más estrecho que en el catálogo para
 *    que quepan hero reducido + rail entero en 540dp. */
/**
 * Todas las cards de Inicio miden lo MISMO de alto (2026-09-16, pedido
 * por el usuario): carátulas 2:3 y fotogramas 16:9 se alinean en la misma
 * línea base y solo cambia el ancho (120 dp frente a 320 dp). Antes cada
 * rail tenía su altura (228 / 285 dp) y al pasar de "Seguir viendo" a
 * "Lo último" la página daba un salto y las tarjetas bailaban.
 * Rail = cabecera 46 + artwork 180 + caption 40 + aire 7 = 273 dp; cabe
 * bajo el hero reducido (540 × 0,54 = 292).
 */
private val RailHeight: Dp = 46.dp + RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT + 7.dp

/** Rails de tarjetas apaisadas (Seguir viendo, canales): más bajos. */
private val LandscapeRailHeight: Dp = 46.dp + LANDSCAPE_RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT + 7.dp

private fun railSlotHeight(section: HomeSection): Dp =
    if (section.isLandscape) LandscapeRailHeight else RailHeight

/** Dónde empieza cada fila en la columna: la suma de las de encima. */
private class RailPositions(private val ids: List<String>, val tops: List<Float>) {
    fun topOf(id: String?): Int = (tops.getOrNull(ids.indexOf(id)) ?: 0f).roundToInt()
}

/**
 * Lo que asoma del rail SIGUIENTE bajo el rail con foco (estilo Netflix /
 * Prime): su encabezado entero (12 + 28 + 10 dp) y el borde de arriba de
 * sus tarjetas, que se funde con el fondo. El hero reducido se queda con
 * el resto: alto − rail − asomo (≈195 dp en la Mi TV). Antes era un 46 %
 * fijo y del rail siguiente solo salía media línea de texto cortada.
 */
private val NEXT_RAIL_PEEK = 74.dp

/** Fundido sobre el borde inferior: tapa las tarjetas que asoman, no el encabezado. */
private val RAILS_BOTTOM_FADE = 26.dp

/** Aire bajo el último rail: queda abajo del todo, sin hueco negro debajo. */
private val LAST_RAIL_BOTTOM_PAD = 16.dp

/**
 * Funde con el fondo el trozo de rail que queda cortado arriba del hueco de
 * rails (p. ej. el anterior al último, que asoma por encima): en vez de un
 * corte seco en las carátulas, se desvanece hacia el hero. Si un rail empieza
 * justo arriba (lo normal) no hay trozo cortado y no se funde nada, así el
 * título del rail con foco nunca se apaga. Se lee el scroll en la fase de
 * dibujo: no recompone.
 */
private fun Modifier.fadeCutRailOnTop(scroll: ScrollState, railTops: () -> List<Float>): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val offset = scroll.value.toFloat()
            val nextTop = railTops().firstOrNull { it >= offset - 1f } ?: return@drawWithContent
            val cut = nextTop - offset
            if (cut < 1f) return@drawWithContent
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black,
                    startY = 0f,
                    endY   = cut,
                ),
                size      = Size(size.width, cut),
                blendMode = BlendMode.DstIn,
            )
        }

@OptIn(ExperimentalFoundationApi::class)
private val SuppressVerticalBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    viewModel:       HomeViewModel,
    actions:         HomeActions,
    profileName:     String?   = null,
    authState:       AuthState? = null,
    okHttpClient:    okhttp3.OkHttpClient? = null,
    idleController:  IdleController? = null,
) {
    val onNavigateToTab = actions.onNavigateToTab
    val onOpenSettings  = actions.onOpenSettings
    val ui by viewModel.ui.collectAsState()
    // Al volver del reproductor o de una ficha: lo que se ve online o en un
    // amigo no llega por SSE, se repide (consultas locales, baratas).
    LaunchedEffect(Unit) { viewModel.refreshElsewhere() }
    // focusedItemForUi (150ms debounce) drive heroItem + backdrop —
    // se siente snappy. focusedItem (500ms debounce) sigue siendo el
    // que activa el trailer fetch, evitando spam durante navegación rápida.
    val focusedItem by viewModel.focusedItemForUi.collectAsState()
    val trailerInfo by viewModel.trailerInfo.collectAsState()
    val heroSlideIndex by viewModel.heroSlideIndex.collectAsState()

    // El hero rinde un item del carousel propio (data.hero, los 5 trending)
    // SALVO que el usuario haya movido el foco a un rail de abajo — en ese
    // caso preserva el comportamiento anterior y muestra el focused card.
    val heroItem by remember {
        derivedStateOf {
            focusedItem ?: ui.data.hero.getOrNull(heroSlideIndex) ?: ui.data.hero.firstOrNull()
        }
    }

    // Auto-rotación del carousel cada 8s mientras el usuario NO esté
    // interactuando con el hero ni focused en un rail (cold-start). Cuando
    // hay foco en cards de abajo o el hero está activo se pausa.
    LaunchedEffect(ui.data.hero.size, focusedItem == null) {
        val size = ui.data.hero.size
        if (size <= 1 || focusedItem != null) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(HERO_AUTOROTATE_MS)
            viewModel.shiftHeroSlide(1)
        }
    }

    // El trailer ya no es local: el WebView vive en TrailerHostOverlay (root).
    // Activamos un claim para el item del hero focused; el host decide si
    // recargar (key distinta) o continuar (misma key, viene de otra pantalla).
    val trailerHost = LocalTrailerHost.current
    val activeTrailer = trailerInfo?.takeIf { it.itemId == heroItem?.id }
    val currentHostItemId = trailerHost.current.value?.itemId
    val trailerRevealed = trailerHost.revealed.value && currentHostItemId == heroItem?.id

    DisposableEffect(activeTrailer?.itemId, activeTrailer?.key, activeTrailer?.site) {
        val token = activeTrailer?.let {
            trailerHost.activate(it.itemId, it.key, it.site)
        }
        onDispose { token?.let { trailerHost.deactivate(it) } }
    }

    // Cuando el foco cae en una card SIN trailer (in-screen), forzamos
    // hideNow para que el WebView del trailer anterior desaparezca al
    // instante (audio incluido). Sin esto, el debounce de 500ms del host
    // dejaba la WebView activa medio segundo más, mostrando el end-screen
    // de YouTube con el botón Play sobre la nueva card.
    LaunchedEffect(activeTrailer) {
        if (activeTrailer == null) trailerHost.hideNow()
    }

    // Backdrop alpha asimétrica (ver trailerBackdropAlphaSpec): fundido al
    // revelar el trailer y al acabar éste por sí solo; snap a opaco en el
    // resto de ocultados para que el backdrop de la nueva card tape YA
    // cualquier resto visual del WebView anterior.
    val backdropAlpha by animateFloatAsState(
        targetValue = if (trailerRevealed) 0f else 1f,
        animationSpec = trailerBackdropAlphaSpec(trailerRevealed, trailerHost.fadeOutOnHide.value),
        label = "backdrop-fade",
    )

    // Reportamos la posición que va devolviendo el host al ViewModel
    // — lo usa el NavGraph para pasar &trailerResume= al navegar a Detail.
    LaunchedEffect(Unit) {
        snapshotFlow { trailerHost.currentTimeSec.value }
            .collect { viewModel.onTrailerTimeUpdate(it) }
    }

    DisposableEffect(trailerRevealed) {
        if (trailerRevealed) idleController?.setSuspended(true)
        onDispose { if (trailerRevealed) idleController?.setSuspended(false) }
    }

    // Mantener OK en Seguir viendo → "¿Quitar de Seguir viendo?".
    // (rail, item) pendiente; al cerrar, el foco vuelve a ese rail.
    var pendingRemoval by remember { mutableStateOf<Pair<String, Content>?>(null) }
    var refocusRail by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        // Transparente para que se vea el TrailerHostOverlay del root cuando
        // el backdrop se desvanezca (alpha=0). Color sólido cuando hay
        // backdrop opaco (alpha=1): el AsyncImage ya cubre todo.
        color = Color.Transparent,
    ) {
        when {
            ui.isLoading && ui.sections.isEmpty() -> CenteredSpinner()
            ui.error != null -> ErrorBanner(
                message = ui.error!!,
                onRetry = viewModel::refresh,
            )
            else -> {
                val sections = ui.sections
                val scrollSnapshot by viewModel.scrollSnapshot.collectAsState()
                // Las filas apaisadas miden menos que las de carátulas.
                val density = LocalDensity.current
                val rowIds = sections.map { it.id }
                val positions = remember(rowIds, density) {
                    RailPositions(
                        ids  = rowIds,
                        tops = sections.runningFold(0f) { top, s -> top + with(density) { railSlotHeight(s).toPx() } },
                    )
                }
                val currentPositions by rememberUpdatedState(positions)

                // Columna con scroll (no perezosa): Inicio tiene pocos rails y
                // así todos existen siempre en su sitio. Subir/bajar no compone
                // nada y el foco siempre encuentra el rail de al lado. La
                // posición se guarda (rememberSaveable) y arranca en el rail
                // que tenía el foco al volver de una ficha.
                val railsScroll = rememberScrollState(
                    initial = positions.topOf(scrollSnapshot.railId),
                )
                var activeRailId by remember { mutableStateOf(scrollSnapshot.railId) }

                val perRailFocused = remember { mutableMapOf<String, String>() }
                // Un FocusRequester por rail — los crea HomeScreen y se los
                // pasamos a cada fila. Al re-entrar la pantalla, el
                // LaunchedEffect de abajo pide foco al requester del rail
                // que tenía el foco antes — fuerza al sistema a meter el
                // foco en los rails (no en el sidebar) y deja que el chain
                // de `focusRestorer`s elija el item correcto dentro.
                val railFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
                LaunchedEffect(refocusRail) {
                    val railId = refocusRail ?: return@LaunchedEffect
                    withFrameNanos { }
                    runCatching { railFocusRequesters[railId]?.requestFocus() }
                    refocusRail = null
                }

                DisposableEffect(Unit) {
                    perRailFocused.putAll(scrollSnapshot.focusedItemIdByRail)
                    onDispose {
                        // Usamos `activeRailId` (cambia con el foco) y no la
                        // posición del scroll: si el
                        // usuario enfoca un rail y pulsa OK muy rápido, la
                        // animación aún no ha llegado y se guardaba otro rail.
                        viewModel.saveScrollSnapshot(
                            railId              = activeRailId,
                            focusedItemIdByRail = perRailFocused.toMap(),
                        )
                    }
                }

                // Aterrizaje: el foco va a la fila en la que estabas (al volver de
                // una ficha) o a la primera; no hay botones en el hero. Una sola
                // vez: si luego llega otra fila por encima, no se le roba el
                // foco al usuario. Sin esto iría a la lupa del menú lateral.
                val focusable = sections.filter { it.items.isNotEmpty() || it.choices.isNotEmpty() }
                val landing = focusable.firstOrNull { it.id == scrollSnapshot.railId } ?: focusable.firstOrNull()
                var landed by remember { mutableStateOf(false) }
                LaunchedEffect(landing != null) {
                    if (landed || landing == null) return@LaunchedEffect
                    withFrameNanos { }
                    railFocusRequesters[landing.id]?.let { runCatching { it.requestFocus() } }
                    landed = true
                }

                // La fila se observa con snapshotFlow y NO como clave de un
                // LaunchedEffect: leerla en composición hacía que cada cambio
                // de rail recompusiera Inicio entero (hero incluido, ~95 ms
                // en la Mi TV) justo en el frame de la pulsación.
                LaunchedEffect(railsScroll) {
                    var anchoredId = activeRailId
                    snapshotFlow { activeRailId to currentPositions }.collectLatest { (railId, rails) ->
                        if (railId == anchoredId) {
                            // La misma fila en otro sitio: ha llegado (o se ha ido)
                            // una por encima. Se la sigue sin animar, ya medida.
                            withFrameNanos { }
                            railsScroll.scrollTo(rails.topOf(railId))
                            return@collectLatest
                        }
                        anchoredId = railId
                        // El rail con foco queda arriba del hueco de rails. Spring StiffnessMedium sin
                        // rebote (~250-300 ms): el por defecto tardaba ~500 ms y
                        // en D-pad se sentía lag.
                        railsScroll.animateScrollTo(
                            value         = rails.topOf(railId),
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness    = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }

                TvShell(
                    selectedTab     = Tab.Home,
                    onNavigateToTab = onNavigateToTab,
                    onOpenSettings  = onOpenSettings,
                    padContent      = false,
                ) {
                    // → desde el menú lateral: vuelve al rail en el que
                    // estabas (su focusRestorer elige la tarjeta), sin
                    // mover el scroll. Sin esto iba al primer rail.
                    val firstRailId by rememberUpdatedState(landing?.id)
                    val railEntry = remember { { (activeRailId ?: firstRailId)?.let { railFocusRequesters[it] } } }
                    ShellContentEntry(railEntry)

                    // ── Layer 0: Full-screen backdrop ──────────────────
                    // Un canal en vivo NO usa su logo como backdrop: a
                    // pantalla completa sale pixelado y estirado. Queda el
                    // fondo base y, cuando arranca, la preview del canal.
                    // El fundido entre backdrops y el alpha del revelado
                    // del tráiler van SIN graphicsLayer (ver HomeBackdrop):
                    // las capas a pantalla completa eran la mitad del
                    // tirón al mover el foco en TV boxes.
                    HomeBackdrop(
                        url      = heroItem
                            ?.takeUnless { it is Content.LiveChannel }
                            ?.let { it.backdropUrl ?: it.posterUrl },
                        alpha    = { backdropAlpha },
                        modifier = Modifier.fillMaxSize(),
                    )

                    val liveChannelItem = heroItem as? Content.LiveChannel
                    if (liveChannelItem != null && authState != null && okHttpClient != null) {
                        val liveChannel = remember(liveChannelItem.id) {
                            LiveChannel(
                                id = liveChannelItem.id, name = liveChannelItem.title, number = 0,
                                groupName = "", category = "",
                                logoUrl = liveChannelItem.logoUrl,
                                logoInitials = liveChannelItem.logoInitials,
                                logoBg = liveChannelItem.logoBg, logoFg = liveChannelItem.logoFg,
                                libraryId = "", isActive = true,
                                healthStatus = "ok",
                            )
                        }
                        ChannelPreviewPlayer(
                            channel      = liveChannel,
                            authState    = authState,
                            okHttpClient = okHttpClient,
                            modifier     = Modifier.fillMaxSize(),
                            fallback     = { LiveChannelHeroFallback(liveChannelItem) },
                        )
                    }
                    // El trailer YouTube ya NO se monta aquí — lo dibuja el
                    // TrailerHostOverlay en el root (detrás del Surface
                    // transparente). Aquí solo activamos el claim (más arriba)
                    // y bajamos el alpha del backdrop cuando se revela para
                    // este item.

                    // ── Layer 1: Gradient overlays ──────────────────────
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.55f)
                            .background(
                                Brush.horizontalGradient(
                                    0f to BgBase.copy(alpha = 0.92f),
                                    0.55f to BgBase.copy(alpha = 0.70f),
                                    1f to Color.Transparent,
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(0.58f)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.20f to BgBase.copy(alpha = 0.50f),
                                    0.50f to BgBase.copy(alpha = 0.88f),
                                    1f to BgBase,
                                ),
                            ),
                    )

                    // ── Layer 2: Content ────────────────────────────────
                    // El menú lateral lo pinta TvShell por encima de todo;
                    // el contenido reserva SIDEBAR_WIDTH con padding-start
                    // para no quedar tapado en estado colapsado (el backdrop
                    // de la capa 0 sí llega hasta el borde).
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = SIDEBAR_WIDTH),
                    ) {
                        // Altura disponible para el Column hijo. Usamos
                        // BoxWithConstraints porque necesitamos saber el
                        // alto en Dp para calcular el target del hero
                        // (alto total menos un rail = un rail asoma siempre
                        // como peek), y rails con altura fija evita
                        // cards aplastados durante la animación.
                        val available  = maxHeight
                        // Sin modo "hero a pantalla completa": el foco vive
                        // siempre en los rails y el hero mide siempre esto.
                        val heroHeight = available - RailHeight - NEXT_RAIL_PEEK
                        // El último rail NO sube hasta el borde del hero
                        // (quedaba en medio con negro debajo): el scroll se
                        // topa con el final de la columna, así que se queda
                        // pegado abajo y asoma por encima el rail anterior.
                        // Solo un poco de aire para que el fundido inferior
                        // no tape los títulos de sus tarjetas.
                        val railsBottomPad = LAST_RAIL_BOTTOM_PAD

                        Column(modifier = Modifier.fillMaxSize()) {
                            // ── Hero info: el item enfocado ───────────
                            HeroInfo(
                                item = heroItem,
                                onPlay = { it?.let(actions::play) },
                                onDetails = { it?.let(actions::open) },
                                // Sin botones: Inicio arranca con el foco en el
                                // primer rail.
                                showControls = false,
                                requestInitialFocus = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(heroHeight),
                            )

                            // ── Rails — la columna ocupa lo restante,
                            // pero cada rail tiene altura
                            // FIJA (RailHeight). No usamos fraction del
                            // padre porque durante la animación del hero
                            // los items se redimensionaban y se veían
                            // aplastados / con cards cortadas.
                            // Bajo el rail con foco asoma el siguiente
                            // (NEXT_RAIL_PEEK): encabezado legible y el borde
                            // de sus tarjetas fundiéndose. En el último rail
                            // no hay nada debajo y el fundido no pinta nada.
                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            @OptIn(ExperimentalFoundationApi::class)
                            CompositionLocalProvider(
                                LocalBringIntoViewSpec provides SuppressVerticalBringIntoView,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .fadeCutRailOnTop(railsScroll) { currentPositions.tops }
                                        .verticalScroll(railsScroll),
                                ) {
                                    sections.forEachIndexed { index, section ->
                                    key(section.id) {
                                        val railRequester = railFocusRequesters
                                            .getOrPut(section.id) { FocusRequester() }
                                        Box(
                                            modifier = Modifier
                                                .height(railSlotHeight(section))
                                                .fillMaxWidth()
                                                // También con el foco en los botones de la
                                                // fila, no solo en sus tarjetas.
                                                .onFocusChanged { if (it.hasFocus) activeRailId = section.id }
                                                // Capa propia: al desplazar la columna el
                                                // rail solo se mueve, no se vuelve a dibujar.
                                                .graphicsLayer()
                                                .focusGroup()
                                                // Quitamos `focusRestorer()` exterior: tener dos
                                                // capas de focusRestorer (Box + LazyRow dentro)
                                                // causaba el "amago" — la outer asignaba foco
                                                // a Default tras la inner asignar al item-target
                                                // correcto. Resultado: parpadeo y pérdida.
                                                // Usamos `focusProperties.enter` para rutear el
                                                // foco entrante al railRequester de forma
                                                // declarativa (síncrono al layout, sin race).
                                                .focusProperties {
                                                    enter = { railRequester }
                                                    // Encima del primer rail no hay nada
                                                    // (el hero no tiene botones): ↑ no
                                                    // debe escaparse al menú lateral.
                                                    if (index == 0 && section.choices.isEmpty()) {
                                                        up = FocusRequester.Cancel
                                                    }
                                                },
                                            contentAlignment = Alignment.TopStart,
                                        ) {
                                            HomeSectionRail(
                                                section              = section,
                                                events               = SectionEvents(
                                                    actions       = actions,
                                                    onCardFocused = { item ->
                                                        viewModel.onCardFocused(item)
                                                        perRailFocused[section.id] = item.id
                                                    },
                                                    onLongSelect  = { item ->
                                                        if (ui.data.continueSources.canRemove(item)) {
                                                            pendingRemoval = section.id to item
                                                        }
                                                    },
                                                    onChoose      = { list -> viewModel.chooseList(section.id, list) },
                                                ),
                                                initialFocusedItemId = scrollSnapshot.focusedItemIdByRail[section.id],
                                                requester            = railRequester,
                                                first                = index == 0,
                                            )
                                        }
                                    }
                                    }
                                    // Aire bajo el último rail (ver railsBottomPad).
                                    Spacer(Modifier.height(railsBottomPad))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(RAILS_BOTTOM_FADE)
                                    .background(
                                        Brush.verticalGradient(0f to Color.Transparent, 1f to BgBase),
                                    ),
                            )
                            }
                        }
                    }
                }
            }
        }
        // Encima de todo (zIndex): "¿Quitar de Seguir viendo?".
        pendingRemoval?.let { (railId, item) ->
            RemoveFromContinueOverlay(
                title     = item.title,
                onConfirm = {
                    viewModel.removeFromContinueWatching(item)
                    pendingRemoval = null
                    refocusRail = railId
                },
                onDismiss = {
                    pendingRemoval = null
                    refocusRail = railId
                },
            )
        }
    }
}

@Composable
private fun CenteredSpinner() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}
