@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.alex.hubplay.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import com.alex.hubplay.data.CollectionDetail
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.Person
import com.alex.hubplay.data.TRAILER_END_FADE_MS

// ═══════════════════════════════════════════════════════════════════════════
//  Ficha cinematográfica compartida por Detalle (película) y Series.
//
//  Capa 0: backdrop + tráiler FIJOS ([HeroBackdrop]). Encima, una columna
//  con scroll: hero de un viewport ([HeroPanel]: póster + Reproducir +
//  iconos | logo, meta, sinopsis con "Ver más", chip de estudio) y los
//  rails ([RailsSection]: reparto, saga, "más como esto") sobre un velo.
//
//  Reglas de foco y scroll:
//   - El foco que entra en el hero va a Reproducir (`enter`), y mientras
//     algo del hero tenga el foco la página está arriba (`animateScrollTo(0)`).
//   - El spec de bring-into-view por defecto de Android TV pivota cada
//     foco al 30 %: aquí lo visible no desplaza ([HeroBringIntoViewSpec]).
//   - ↑ desde el primer rail vuelve a Reproducir (tecla interceptada).
//   - Rails diferidos dos frames: foco inicial determinista y primer frame
//     más barato con el tráiler pintando debajo.
//
//  Vista previa: con el tráiler sonando, arriba del todo y 5 s sin tocar
//  el mando, todo se desvanece y la carátula viaja a la esquina inferior
//  izquierda (una capa con escala + desplazamiento). La primera tecla solo
//  despierta la ficha. Ver [rememberPreviewMode].
// ═══════════════════════════════════════════════════════════════════════════

/** Botón de acción del hero (Reproducir, Episodios…). */
@androidx.compose.runtime.Immutable
class HeroCta(
    val label:   String,
    val icon:    ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)

/** Reproducir + acción secundaria opcional bajo el póster. */
@androidx.compose.runtime.Immutable
class HeroCtas(
    val play:      HeroCta,
    val secondary: HeroCta? = null,
)

/** Etiqueta de sección junto a la marca ("SERIES") y la fila de metadatos. */
@androidx.compose.runtime.Immutable
class HeroHeader(
    val sectionLabel: String? = null,
    val meta:         @Composable () -> Unit,
)

/** Qué iconos rápidos se ofrecen además de favorito. */
@androidx.compose.runtime.Immutable
class HeroToggles(
    val showWatched:     Boolean,
    /** ⋮: imágenes, identificar… para quien tenga permiso. */
    val showMenu:        Boolean,
    /** Items de un amigo: sin favorito (no hay dónde guardarlo). */
    val showFavorite:    Boolean = true,
)

/** Acciones sobre el item. `onToggleWatched` a null oculta el icono de visto. */
@androidx.compose.runtime.Immutable
class HeroActions(
    val onBack:           () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onToggleWatched:  (() -> Unit)?,
    val onMenu:           () -> Unit,
)

/** Navegación a otras pantallas desde la ficha (chip, reparto, rails). */
@androidx.compose.runtime.Immutable
class HeroNav(
    val onOpenCollection: (String) -> Unit,
    val onOpenStudio:     (String) -> Unit,
    val onOpenPerson:     (String) -> Unit,
    val onOpenItem:       (String, MediaKind) -> Unit,
)

/** Rails bajo el hero. Los vacíos / nulos no se pintan. */
@androidx.compose.runtime.Immutable
class HeroRails(
    val people:     List<Person>     = emptyList(),
    val collection: CollectionDetail? = null,
    val related:    List<Content>    = emptyList(),
) {
    val isEmpty: Boolean get() = people.isEmpty() && collection == null && related.isEmpty()
}

/** Todo lo que la ficha necesita saber del item y de quién la aloja. */
@androidx.compose.runtime.Immutable
class HeroDetailConfig(
    val item:    Content,
    val header:  HeroHeader,
    val ctas:    HeroCtas,
    val toggles: HeroToggles,
    val actions: HeroActions,
    val nav:     HeroNav,
)

/**
 * Ficha completa: backdrop/tráiler fijos + hero + rails + vista previa.
 * [dialogOpen] desactiva la vista previa mientras hay un diálogo encima.
 */
@Composable
fun HeroDetailScaffold(
    config:           HeroDetailConfig,
    rails:            HeroRails,
    trailerResumeSec: Long = 0L,
    dialogOpen:       Boolean = false,
) {
    val item = config.item
    val trailerHost = LocalTrailerHost.current
    val trailerRevealed = trailerHost.revealed.value && trailerHost.current.value?.itemId == item.id
    val scrollState = rememberScrollState()
    var infoOpen by remember(item.id) { mutableStateOf(false) }
    val preview = rememberPreviewMode(
        eligible = trailerRevealed && scrollState.value == 0 && !dialogOpen && !infoOpen,
    )
    // En vista previa también se va el menú lateral de TvShell: el tráiler
    // queda limpio, solo con la carátula. Vuelve con la primera tecla.
    HideShellSidebar(hidden = preview.active)
    val previewProgress by animateFloatAsState(
        targetValue   = if (preview.active) 1f else 0f,
        // Si es el tráiler el que acaba, la ficha vuelve al paso del fondo.
        animationSpec = tween(if (trailerHost.fadeOutOnHide.value) TRAILER_END_FADE_MS else PREVIEW_ANIM_MS),
        label         = "hero-preview",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize().onPreviewKeyEvent(preview.onKey)) {
        val heroHeight = maxHeight
        val playFocus  = remember { FocusRequester() }
        val back       = rememberRailReturn(item.id)
        LaunchedEffect(item.id) { if (!back.restore()) runCatching { playFocus.requestFocus() } }

        // Al cerrar el menú o Identificar el foco vuelve a ⋮. Sin
        // esto la ficha se quedaba sin foco y la primera tecla se perdía.
        val focus = remember { HeroFocus(play = playFocus, menu = FocusRequester(), more = FocusRequester()) }
        val entry = remember { HeroEntry(playFocus) }
        ReturnFocusOnClose(open = dialogOpen, onClosed = { entry.returnTo(focus.menu) })

        var railsReady by remember(item.id) { mutableStateOf(back.pending) }
        LaunchedEffect(item.id) {
            withFrameNanos { }
            withFrameNanos { }
            railsReady = true
        }

        var heroHasFocus by remember { mutableStateOf(false) }
        LaunchedEffect(heroHasFocus) {
            if (heroHasFocus && scrollState.value != 0) {
                scrollState.animateScrollTo(0, tween(HERO_SCROLL_MS))
            }
        }

        HeroBackdrop(item = item, trailerResumeSec = trailerResumeSec, previewProgress = { previewProgress })

        val railsTopPx = with(LocalDensity.current) { heroHeight.roundToPx() }
        val bringIntoViewSpec = remember(scrollState, railsTopPx) {
            HeroBringIntoViewSpec(scrollState, railsTopPx)
        }
        // Al entrar el foco en los rails, la sección se pega arriba de un
        // salto corto: reparto arriba y el siguiente rail debajo, sin restos
        // del hero. Simétrico a `heroHasFocus` → 0.
        var railsHaveFocus by remember { mutableStateOf(false) }
        LaunchedEffect(railsHaveFocus) {
            if (railsHaveFocus && scrollState.value < railsTopPx) {
                scrollState.animateScrollTo(railsTopPx, tween(HERO_SCROLL_MS))
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            Column(modifier = Modifier.padding(start = SIDEBAR_WIDTH).verticalScroll(scrollState)) {
                Box(
                    modifier = Modifier
                        .height(heroHeight)
                        .focusProperties { enter = { entry.target } }
                        .onFocusChanged { heroHasFocus = it.hasFocus },
                ) {
                    HeroPanel(
                        config          = config,
                        focus           = focus,
                        previewProgress = { previewProgress },
                        expanded        = infoOpen,
                        onExpand        = { infoOpen = it },
                    )
                }
                if (railsReady && !rails.isEmpty) {
                    Box(modifier = Modifier.onFocusChanged { railsHaveFocus = it.hasFocus }) {
                        RailsSection(
                            rails     = rails,
                            currentId = item.id,
                            nav       = config.nav,
                            playFocus = playFocus,
                            minHeight = heroHeight,
                            back      = back,
                        )
                    }
                }
            }
        }
        ReturnFocusOnClose(open = infoOpen, onClosed = { entry.returnTo(focus.more) })
    }
}

/** Por dónde entra el foco a los botones: por [play] o, al cerrar un panel, por el que lo abrió. */
private class HeroEntry(private val play: FocusRequester) {
    var target = play
        private set

    fun returnTo(button: FocusRequester) {
        target = button
        runCatching { button.requestFocus() }
        target = play
    }
}

/** Cuando [open] pasa a false, [onClosed] devuelve el foco al botón que lo abrió. */
@Composable
private fun ReturnFocusOnClose(open: Boolean, onClosed: () -> Unit) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open && wasOpen) {
            withFrameNanos { }
            onClosed()
        }
        wasOpen = open
    }
}

/**
 * Bring-into-view de la ficha:
 *  - 0 si el hijo ya está entero en pantalla (moverse por el hero o por
 *    un rail visible no desplaza);
 *  - si el hijo está en la zona de rails y cabe en el primer viewport de
 *    rails, la sección se pega ARRIBA (`railsTop`): al bajar del hero se
 *    ve el reparto arriba y el siguiente rail debajo, sin restos del hero
 *    (el pivote del 30 % dejaba media ficha asomando);
 *  - si no cabe (rails más profundos), pivote al 30 % del alto como en TV.
 * El desplazamiento es un tween corto: el usuario quiere llegar "ya".
 */
private class HeroBringIntoViewSpec(
    private val scroll:   ScrollState,
    private val railsTop: Int,
) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(HERO_SCROLL_MS)

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        val topInContent = scroll.value + offset
        // Hijo del hero: el scroll a 0 lo hace la ficha (`heroHasFocus`).
        if (topInContent < railsTop) return 0f
        val visible = offset >= 0f && offset + size <= containerSize
        if (visible || size >= containerSize) return 0f
        val fitsPinned = topInContent + size - railsTop <= containerSize
        return when {
            // Viniendo del hero, el scroll hasta los rails lo hace la ficha
            // (`railsHaveFocus`): la animación de bring-into-view avanzaba
            // a 14 px por frame y se cortaba a medias (medido en la Mi TV).
            fitsPinned && scroll.value < railsTop -> 0f
            fitsPinned                            -> railsTop - scroll.value.toFloat()
            else                                  -> offset - containerSize * RAIL_PIVOT_FRACTION
        }
    }
}

/** Desplazamiento hero ↔ rails: corto, casi un salto. */
private const val HERO_SCROLL_MS = 220

/** Al traer un rail a la vista, su borde superior queda a este alto del viewport. */
private const val RAIL_PIVOT_FRACTION = 0.3f

/** Vista previa: duración de la animación. */
private const val PREVIEW_ANIM_MS = 600
