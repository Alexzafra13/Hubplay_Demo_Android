package com.alex.hubplay.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.Person
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.components.RailExtras
import com.alex.hubplay.ui.home.components.railCardWidth
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.BgElevated

// ─── Rails ──────────────────────────────────────────────────────────────────

/**
 * Reparto, saga y relacionados sobre un velo. Arriba, una franja con
 * degradado transparente → velo: al bajar, el backdrop (o el tráiler) que
 * sigue fijo detrás se funde en vez de cortarse. El tráiler NO se para al
 * bajar: se ve atenuado detrás de los rails.
 */
@Composable
internal fun RailsSection(
    rails:     HeroRails,
    currentId: String,
    nav:       HeroNav,
    playFocus: FocusRequester,
    minHeight: Dp,
    back:      RailReturn,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(RAILS_FADE_HEIGHT)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to BgBase.copy(alpha = RAILS_SCRIM_ALPHA))),
        )
        // Mínimo un viewport de rails: con un solo rail la página no podía
        // desplazarse hasta el pivote y el rail quedaba al 65 % de alto con
        // media ficha (botones, iconos, chip) asomando por arriba.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight - RAILS_FADE_HEIGHT)
                .background(BgBase.copy(alpha = RAILS_SCRIM_ALPHA)),
        ) {
            // Solo el PRIMER rail rutea ↑ a Reproducir. Se intercepta la tecla
            // en vez de `focusProperties { up }`: el LazyRow es un focus
            // group y la propiedad heredada no llegaba a las cards.
            val upToPlay = Modifier.onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    runCatching { playFocus.requestFocus() }.isSuccess
                } else {
                    false
                }
            }
            var first = true
            fun railModifier(): Modifier {
                if (!first) return Modifier
                first = false
                return upToPlay
            }
            if (rails.people.isNotEmpty()) {
                val slot = back.slot("cast")
                BaseRail(
                    title                = stringResource(R.string.detail_section_cast),
                    items                = rails.people,
                    onFocused            = {},
                    modifier             = railModifier().leftOpensMenu(),
                    initialFocusedItemId = slot.cardId,
                    railFocusRequester   = slot.focus,
                ) { person, onFocused, modifier ->
                    CastCard(
                        person    = person,
                        onFocused = { onFocused(person) },
                        onClick   = {
                            slot.leave(person.id)
                            nav.onOpenPerson(person.id)
                        },
                        modifier  = modifier,
                    )
                }
            }
            // Saga: sus otras películas + tarjeta final que abre la colección.
            rails.collection?.let { collection ->
                PosterRail(
                    title    = stringResource(R.string.detail_section_collection, collectionDisplayName(collection.name)),
                    items    = remember(collection, currentId) { collection.items.filter { it.id != currentId } },
                    slot     = back.slot("collection"),
                    nav      = nav,
                    modifier = railModifier(),
                    extras   = remember(collection.id) {
                        RailExtras(trailing = { OpenCollectionCard(onClick = { nav.onOpenCollection(collection.id) }) })
                    },
                )
            }
            if (rails.related.isNotEmpty()) {
                PosterRail(
                    title    = stringResource(R.string.detail_section_related),
                    items    = rails.related,
                    slot     = back.slot("related"),
                    nav      = nav,
                    modifier = railModifier(),
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/**
 * TMDb llama a las sagas "X - Colección" / "X Collection"; en el título del
 * rail ya decimos "Forma parte de la colección", así que se quita el sufijo.
 */
private fun collectionDisplayName(name: String): String =
    name.replace(COLLECTION_SUFFIX, "").trim().ifEmpty { name }

private val COLLECTION_SUFFIX = Regex("""\s*[-–:]?\s*(colecci[oó]n|collection)\s*$""", RegexOption.IGNORE_CASE)

/** Rail de pósters, el mismo de Inicio; abrir uno lleva a su ficha. */
@Composable
private fun PosterRail(
    title:    String,
    items:    List<Content>,
    slot:     RailReturn.Slot,
    nav:      HeroNav,
    modifier: Modifier = Modifier,
    extras:   RailExtras = RailExtras(),
) {
    BaseRail(
        title                = title,
        items                = items,
        onFocused            = {},
        modifier             = modifier.leftOpensMenu(),
        initialFocusedItemId = slot.cardId,
        railFocusRequester   = slot.focus,
        extras               = extras,
    ) { item, onFocused, cardModifier ->
        MediaCard(
            item      = item,
            style     = CardStyle.Portrait,
            slotWidth = railCardWidth(CardStyle.Portrait),
            onFocused = { onFocused(item) },
            onClick   = {
                slot.leave(item.id)
                nav.onOpenItem(item.id, item.kind)
            },
            modifier  = cardModifier,
        )
    }
}

/**
 * De qué tarjeta se salió hacia otra pantalla. Al volver, el foco va a ella y
 * no a Reproducir: antes la ficha subía arriba y se perdía el sitio.
 */
internal class RailReturn(private val opened: MutableState<String?>) {
    private val from = opened.value
    private val focus = FocusRequester()

    /** Se está volviendo: los rails tienen que estar desde el primer frame. */
    val pending: Boolean get() = from != null

    fun slot(rail: String) = Slot(rail, from?.takeIf { it.startsWith("$rail/") }?.substringAfter('/'))

    /** Devuelve el foco a la tarjeta; false si no había o ya no está. */
    suspend fun restore(): Boolean {
        if (from == null) return false
        opened.value = null
        withFrameNanos { }
        return runCatching { focus.requestFocus() }.isSuccess
    }

    inner class Slot(private val rail: String, val cardId: String?) {
        val focus: FocusRequester? get() = this@RailReturn.focus.takeIf { cardId != null }
        fun leave(id: String) { opened.value = "$rail/$id" }
    }
}

/** Última tarjeta del rail de saga: abre la pantalla de la colección. */
@Composable
private fun OpenCollectionCard(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier            = Modifier
            .width(railCardWidth(CardStyle.Portrait))
            .aspectRatio(POSTER_ASPECT_RATIO)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (focused) OPEN_CARD_ALPHA_FOCUSED else OPEN_CARD_ALPHA))
            .then(if (focused) Modifier.border(2.dp, Accent, RoundedCornerShape(10.dp)) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector        = Icons.Outlined.Collections,
            contentDescription = null,
            tint               = MaterialTheme.colorScheme.onBackground,
            modifier           = Modifier.size(36.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text      = stringResource(R.string.detail_collection_open),
            style     = MaterialTheme.typography.titleSmall,
            color     = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun rememberRailReturn(itemId: String): RailReturn {
    val opened = rememberSaveable(itemId) { mutableStateOf<String?>(null) }
    return remember(itemId) { RailReturn(opened) }
}

/** Avatar circular; abre la ficha de la persona. El foco se anima solo al dibujar. */
@Composable
private fun CastCard(person: Person, onFocused: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val progress = animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label         = "cast-focus",
    )
    Column(
        modifier            = modifier
            .width(96.dp)
            .graphicsLayer {
                val scale = 1f + (CAST_FOCUS_SCALE - 1f) * progress.value
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier         = Modifier
                .size(84.dp)
                .drawWithContent {
                    drawContent()
                    val stroke = 2.dp.toPx()
                    drawCircle(Accent, (size.minDimension - stroke) / 2, alpha = progress.value, style = Stroke(stroke))
                }
                .clip(CircleShape)
                .background(BgElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (person.imageUrl != null) {
                AsyncImage(
                    model              = person.imageUrl,
                    contentDescription = person.name,
                    contentScale       = ContentScale.Crop,
                    modifier           = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text  = person.name.take(1).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text       = person.name,
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
            textAlign  = TextAlign.Center,
        )
        val sub = person.character?.takeIf { it.isNotBlank() }
            ?: when (person.role?.lowercase()) {
                "director" -> stringResource(R.string.person_role_director)
                "writer"   -> stringResource(R.string.person_role_writer)
                "actor"    -> stringResource(R.string.person_role_actor)
                else       -> null
            }
        sub?.let {
            Text(
                text      = it,
                style     = MaterialTheme.typography.labelSmall,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines  = 1,
                overflow  = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Focus "pop" de un avatar del reparto — como MediaCard en TV. */
private const val CAST_FOCUS_SCALE = 1.08f

/** Relación de aspecto de póster (2:3). */
internal const val POSTER_ASPECT_RATIO = 2f / 3f

/** Fondo de la tarjeta "Ver colección" con y sin foco. */
private const val OPEN_CARD_ALPHA_FOCUSED = 0.9f
private const val OPEN_CARD_ALPHA = 0.5f

/** Franja de fundido backdrop → velo al bajar a los rails (con la sección pegada arriba, que quepan dos rails). */
private val RAILS_FADE_HEIGHT = 96.dp

/** Opacidad del velo de los rails sobre el tráiler / backdrop fijo. */
private const val RAILS_SCRIM_ALPHA = 0.72f
