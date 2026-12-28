package com.alex.hubplay.ui.home.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.RailItem
import com.alex.hubplay.ui.theme.TextSecondary

private val RailContentPadding = 24.dp
private const val RAIL_SCROLL_MS = 260

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <T : Content> HomeRail(
    title:                String,
    items:                List<T>,
    onFocused:            (T) -> Unit,
    onClick:              (T) -> Unit,
    style:                CardStyle = CardStyle.Landscape,
    modifier:             Modifier  = Modifier,
    initialFocusedItemId: String?   = null,
    railFocusRequester:   FocusRequester? = null,
) {
    BaseRail(
        title = title,
        items = items,
        onFocused = onFocused,
        modifier = modifier,
        initialFocusedItemId = initialFocusedItemId,
        railFocusRequester = railFocusRequester,
    ) { item, onItemFocused, mod ->
        // MediaCard's lambdas widen to `Content` because the card itself is
        // not generic — we narrow back through wrapper lambdas so the
        // caller's `onClick: (T) -> Unit` (e.g. Continue-Watching gets
        // Content.Resumable) stays type-safe.
        MediaCard(
            item      = item,
            style     = style,
            slotWidth = railCardWidth(style),
            onFocused = { onItemFocused(item) },
            onClick   = { onClick(item) },
            modifier  = mod,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveNowRail(
    title:                String,
    items:                List<Content.LiveChannel>,
    onFocused:            (Content.LiveChannel) -> Unit,
    onClick:              (Content.LiveChannel) -> Unit,
    modifier:             Modifier = Modifier,
    initialFocusedItemId: String?  = null,
    railFocusRequester:   FocusRequester? = null,
) {
    BaseRail(
        title = title,
        items = items,
        onFocused = onFocused,
        modifier = modifier,
        initialFocusedItemId = initialFocusedItemId,
        railFocusRequester = railFocusRequester,
    ) { item, onItemFocused, mod ->
        LiveChannelCard(
            item      = item,
            onFocused = { onItemFocused(item) },
            onClick   = { onClick(item) },
            modifier  = mod,
        )
    }
}

/**
 * Extras opcionales de un rail: [badge] es una etiqueta discreta junto al
 * título (la fuente de una lista online) y [trailing], una tarjeta tras la
 * última ("Ver todo").
 */
@Immutable
class RailExtras(
    val badge:    String? = null,
    val trailing: (@Composable () -> Unit)? = null,
)

private val NoExtras = RailExtras()

// Ocho parámetros, todos con valor por defecto salvo los de siempre: partirlo
// solo movería la lista a otra clase.
@Suppress("LongParameterList")
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun <T : RailItem> BaseRail(
    title:                String?,
    items:                List<T>,
    onFocused:            (T) -> Unit,
    modifier:             Modifier = Modifier,
    initialFocusedItemId: String?  = null,
    railFocusRequester:   FocusRequester? = null,
    extras:               RailExtras = NoExtras,
    card: @Composable (item: T, onItemFocused: (T) -> Unit, modifier: Modifier) -> Unit,
) {
    // El LazyRow usa `id` como key y Compose ABORTA el proceso si se
    // repite ("Key … was already used"). El backend puede devolver el
    // mismo canal dos veces en "En directo ahora" (mismo canal en dos
    // listas M3U): crasheaba al volver a entrar en el rail. Dedupe aquí,
    // que es donde vive la key.
    @Suppress("NAME_SHADOWING")
    val items = remember(items) { items.distinctBy { it.id } }
    if (items.isEmpty()) return

    val restoreIndex = remember(initialFocusedItemId, items) {
        if (initialFocusedItemId != null) items.indexOfFirst { it.id == initialFocusedItemId } else -1
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = restoreIndex.coerceAtLeast(0),
    )
    var focusedIndex by remember { mutableIntStateOf(-1) }

    // Volver al rail = volver a su última tarjeta. Antes con `focusRestorer`,
    // que "fija" (pin) esa tarjeta en la LazyRow al salir el foco; si luego
    // desaparecía de los datos (SSE de otro dispositivo, "Quitar de
    // Continuar viendo") Compose 1.7 la liberaba dos veces y la app se
    // cerraba al salir de Inicio ("Release should only be called once").
    // Sin pin: un FocusRequester por tarjeta y `enter` apunta a la última
    // enfocada si sigue en el rail y está compuesta (el rail la desplaza al
    // principio al enfocarla, así que lo está); si no, la primera visible.
    var lastFocusedId by remember { mutableStateOf(initialFocusedItemId) }
    val cardRequesters = remember { mutableMapOf<String, FocusRequester>() }
    LaunchedEffect(items) {
        val ids = items.mapTo(HashSet()) { it.id }
        cardRequesters.keys.retainAll(ids)
    }

    // La tarjeta enfocada se queda anclada a la izquierda y el rail DESLIZA
    // hasta ella (antes saltaba de golpe con `scrollToItem`). Curva que sale
    // a toda velocidad y frena suave: si se mantiene pulsado, cada pulsación
    // cancela la anterior y arranca desde donde iba sin dar tirones.
    LaunchedEffect(focusedIndex) {
        if (focusedIndex < 0) return@LaunchedEffect
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusedIndex }
        if (target == null) {
            listState.scrollToItem(index = focusedIndex, scrollOffset = 0)
        } else if (target.offset != 0) {
            listState.animateScrollBy(
                value         = target.offset.toFloat(),
                animationSpec = tween(RAIL_SCROLL_MS, easing = LinearOutSlowInEasing),
            )
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) RailTitle(title = title, badge = extras.badge)

        // El desplazamiento lo lleva el efecto de arriba, no el foco de cada tarjeta.
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoView) {
            LazyRow(
                state                 = listState,
                contentPadding        = PaddingValues(horizontal = RailContentPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier              = Modifier.fillMaxWidth()
                    .let { m -> if (railFocusRequester != null) m.focusRequester(railFocusRequester) else m }
                    .focusProperties {
                        enter = {
                            val id = lastFocusedId
                            val composed = id != null &&
                                listState.layoutInfo.visibleItemsInfo.any { info -> info.key == id }
                            (if (composed) cardRequesters[id] else null) ?: FocusRequester.Default
                        }
                    }
                    .focusGroup(),
            ) {
                items(
                    count = items.size,
                    key   = { index -> items[index].id },
                ) { index ->
                    val item = items[index]
                    val requester = cardRequesters.getOrPut(item.id) { FocusRequester() }
                    card(
                        item,
                        { focusedItem ->
                            focusedIndex = index
                            lastFocusedId = focusedItem.id
                            onFocused(focusedItem)
                        },
                        Modifier.focusRequester(requester),
                    )
                }
                extras.trailing?.let { trailing -> item(key = TRAILING_KEY) { trailing() } }
            }
        }
    }
}

/** Para lo que ya se desplaza por su cuenta al mover el foco. */
@OptIn(ExperimentalFoundationApi::class)
internal val NoBringIntoView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

private const val TRAILING_KEY = "rail:trailing"

/** Título del rail; con [badge], una píldora apagada a su derecha. */
@Composable
private fun RailTitle(title: String, badge: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.padding(
            start = RailContentPadding,
            end = RailContentPadding,
            top = 12.dp,
            bottom = 10.dp,
        ),
    ) {
        Text(
            text       = title,
            style      = MaterialTheme.typography.titleLarge,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
            modifier   = Modifier.weight(1f, fill = false),
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                text       = badge,
                style      = MaterialTheme.typography.labelMedium,
                color      = TextSecondary,
                fontWeight = FontWeight.Medium,
                maxLines   = 1,
                modifier   = Modifier
                    .background(Color.White.copy(alpha = BADGE_BG_ALPHA), RoundedCornerShape(percent = PILL_PERCENT))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

private const val BADGE_BG_ALPHA = 0.10f
private const val PILL_PERCENT = 50
