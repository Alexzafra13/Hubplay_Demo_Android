package com.alex.hubplay.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.HeroGlassButton
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.CARD_CAPTION_HEIGHT
import com.alex.hubplay.ui.home.components.HeroInfo
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.RAIL_CARD_HEIGHT
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary

/**
 * Explorar (Descubrir en la web): las películas y series de las fuentes
 * online del servidor, con el mismo lenguaje que Inicio: backdrop del
 * título enfocado a pantalla completa, su ficha breve arriba y las filas
 * debajo (la enfocada sube y asoma la siguiente). Aquí no está todo:
 * "Buscar", junto al título, mira en todos los catálogos.
 */
@Composable
fun ExploreScreen(viewModel: ExploreViewModel, actions: ExploreActions) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.refreshContinueWatching() }

    // El título enfocado: solo lo leen el backdrop y el hero (State, no
    // valor), así mover el foco no recompone las filas.
    val hero = remember { mutableStateOf<Content?>(null) }

    TvShell(
        selectedTab     = Tab.Explore,
        onNavigateToTab = actions.onTabSelected,
        onOpenSettings  = actions.onSettings,
        padContent      = false,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(BgBase)) {
            ExploreBackdrop(hero)

            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
                val heroHeight = (maxHeight - RailSlotHeight - NextRailPeek).coerceAtLeast(MinHeroHeight)
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxWidth().height(heroHeight)) {
                        ExploreHero(hero, modifier = Modifier.fillMaxSize())
                        ExploreTitle(onSearch = actions.onSearch)
                    }
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        when {
                            ui.isLoading          -> LoadingRails()
                            ui.error != null && ui.rails.isEmpty() -> ErrorState(ui.error!!, onRetry = viewModel::load)
                            ui.isEmpty            -> Note(stringResource(R.string.explore_empty))
                            else                  -> ExploreRows(
                                ui            = ui,
                                actions       = actions,
                                hero          = hero,
                                onListVisible = viewModel::ensureList,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─── Fondo y hero ───────────────────────────────────────────────────────────

@Composable
private fun ExploreBackdrop(hero: State<Content?>) {
    val item = hero.value
    HomeBackdrop(
        url      = item?.let { it.backdropUrl ?: it.posterUrl },
        alpha    = { 1f },
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(LEFT_SCRIM_FRACTION)
            .background(LeftScrim),
    )
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(BOTTOM_SCRIM_FRACTION)
                .background(BottomScrim),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TopBarHeight + 24.dp)
            .background(TopScrim),
    )
}

@Composable
private fun ExploreHero(hero: State<Content?>, modifier: Modifier = Modifier) {
    // Aquí la nota es la de IMDb.
    HeroInfo(item = hero.value, modifier = modifier, tmdbRating = false)
}

@Composable
private fun ExploreTitle(onSearch: () -> Unit) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier              = Modifier.height(TopBarHeight).padding(start = 24.dp),
    ) {
        Icon(Icons.Default.Explore, contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
        Text(
            text       = stringResource(R.string.explore_title),
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color      = TextPrimary,
        )
        Spacer(Modifier.width(2.dp))
        // Más bajo que los de una ficha: acompaña al título, no es la acción principal.
        HeroGlassButton(
            label    = stringResource(R.string.nav_tab_search),
            icon     = Icons.Outlined.Search,
            onClick  = onSearch,
            modifier = Modifier.height(40.dp),
        )
    }
}

// ─── Estados ────────────────────────────────────────────────────────────────

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun Note(text: String) {
    Centered {
        Text(
            text      = text,
            style     = MaterialTheme.typography.bodyLarge,
            color     = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier  = Modifier.padding(32.dp),
        )
    }
}

internal sealed interface ExploreRow {
    val key: String

    class Continue(val items: List<OnlineProgress>) : ExploreRow {
        override val key = "continue"
    }

    class Featured(val id: String, val items: List<OnlineTitle>) : ExploreRow {
        override val key = "rail:$id"
    }

    class Source(val list: OnlineList) : ExploreRow {
        override val key = "list:${list.key}"
    }
}

/** Encabezado + carátula + título: lo que mide un rail de carátulas de Inicio. */
internal val RailSlotHeight: Dp = 46.dp + RAIL_CARD_HEIGHT + CARD_CAPTION_HEIGHT + 7.dp
private val NextRailPeek = 74.dp

private val MinHeroHeight = 150.dp
private val TopBarHeight = 64.dp

// Los mismos fundidos que Inicio: legible a la izquierda, abajo y bajo la barra.
private val LeftScrim = Brush.horizontalGradient(
    0f to BgBase.copy(alpha = 0.94f),
    0.55f to BgBase.copy(alpha = 0.72f),
    1f to Color.Transparent,
)
private val BottomScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.20f to BgBase.copy(alpha = 0.55f),
    0.45f to BgBase.copy(alpha = 0.90f),
    1f to BgBase,
)
private val TopScrim = Brush.verticalGradient(0f to BgBase.copy(alpha = 0.75f), 1f to Color.Transparent)

private const val LEFT_SCRIM_FRACTION = 0.60f
private const val BOTTOM_SCRIM_FRACTION = 0.62f
