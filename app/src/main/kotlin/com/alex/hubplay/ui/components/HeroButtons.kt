@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.alex.hubplay.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.theme.AccentLight

/**
 * Botones en fila, estilo cristal: Reproducir/Reanudar (con barra de lo
 * visto), la acción secundaria (Desde el principio / Episodios) y el resto
 * solo con icono.
 */
@Composable
internal fun ActionsRow(config: HeroDetailConfig, focus: HeroFocus, modifier: Modifier = Modifier) {
    val progress = (config.item as? Content.Resumable)?.progressPct?.takeIf { it > 0f && it < 1f }
    // La fila puede pasar del ancho del texto (con "Episodios" no cabía y
    // el último icono se cortaba): a la derecha hay sitio de sobra.
    Row(
        modifier              = modifier.wrapContentWidth(Alignment.Start, unbounded = true),
        verticalAlignment     = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val play = config.ctas.play
        HeroGlassButton(
            label    = play.label,
            icon     = play.icon,
            primary  = true,
            enabled  = play.enabled,
            onClick  = play.onClick,
            progress = progress,
            modifier = Modifier.focusRequester(focus.play).widthIn(min = PLAY_MIN_WIDTH),
        )
        config.ctas.secondary?.let { cta ->
            HeroGlassButton(label = cta.label, icon = cta.icon, enabled = cta.enabled, onClick = cta.onClick)
        }
        QuickActions(config = config, identifyFocus = focus.identify)
    }
}

/**
 * "Ver más" / "Ver menos": despliega en el sitio la sinopsis entera y la
 * ficha técnica, o la pliega. Con foco, píldora blanca como el resto de
 * botones de la ficha.
 */
@Composable
internal fun MoreLink(expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier              = modifier
            .padding(top = 6.dp)
            .offset(x = (-10).dp)
            .clip(shape)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
    ) {
        val color = if (focused) MORE_FOCUSED_CONTENT else MaterialTheme.colorScheme.onBackground
        Text(
            text       = stringResource(if (expanded) R.string.detail_overview_less else R.string.detail_overview_more),
            style      = MaterialTheme.typography.labelLarge,
            color      = color,
            fontWeight = FontWeight.SemiBold,
        )
        Icon(
            imageVector        = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint               = color,
            modifier           = Modifier.size(18.dp),
        )
    }
}

/**
 * El resto, solo con icono: favorito, visto (si procede), el estudio (abre su
 * página) y, con permiso de metadatos en películas y series, el lápiz que abre
 * Identificar. Debajo, el nombre del que tiene el foco.
 */
@Composable
private fun QuickActions(config: HeroDetailConfig, identifyFocus: FocusRequester) {
    val actions = quickActions(config)
    var focusedId by remember { mutableStateOf<String?>(null) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            actions.forEach { action ->
                GlassButton(
                    onClick  = action.onClick,
                    modifier = Modifier
                        .then(if (action.id == IDENTIFY) Modifier.focusRequester(identifyFocus) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused) focusedId = action.id else if (focusedId == action.id) focusedId = null
                        },
                ) {
                    Icon(
                        imageVector        = action.icon,
                        contentDescription = action.label,
                        tint               = if (action.active) AccentLight else Color.White,
                        modifier           = Modifier.size(24.dp),
                    )
                }
            }
        }
        Box(Modifier.height(ACTION_LABEL_HEIGHT), contentAlignment = Alignment.BottomCenter) {
            Text(
                text     = actions.firstOrNull { it.id == focusedId }?.label.orEmpty(),
                style    = MaterialTheme.typography.labelMedium,
                color    = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun quickActions(config: HeroDetailConfig): List<GlassAction> {
    val item = config.item
    val canIdentify = item is Content.Movie || item is Content.Series
    return listOfNotNull(
        if (config.toggles.showFavorite) favoriteAction(item.favoriteFlag(), config.actions.onToggleFavorite) else null,
        config.actions.onToggleWatched?.takeIf { config.toggles.showWatched }?.let { toggle ->
            item.watchedFlag()?.let { watchedAction(it, toggle) }
        },
        studioAction(item, config.nav.onOpenStudio),
        GlassAction(
            id      = IDENTIFY,
            icon    = Icons.Outlined.Edit,
            label   = stringResource(R.string.detail_action_metadata),
            onClick = config.actions.onIdentify,
        ).takeIf { config.toggles.canEditMetadata && canIdentify },
    )
}

@Composable
private fun favoriteAction(favorite: Boolean, toggle: () -> Unit) = GlassAction(
    id      = "favorite",
    icon    = if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
    label   = stringResource(if (favorite) R.string.detail_action_favorite_remove else R.string.detail_action_favorite_add),
    active  = favorite,
    onClick = toggle,
)

@Composable
private fun watchedAction(watched: Boolean, toggle: () -> Unit) = GlassAction(
    id      = "watched",
    icon    = if (watched) Icons.Default.CheckCircle else Icons.Default.Check,
    label   = stringResource(if (watched) R.string.detail_action_mark_unwatched else R.string.detail_action_mark_watched),
    active  = watched,
    onClick = toggle,
)

@Composable
private fun studioAction(item: Content, onOpen: (String) -> Unit): GlassAction? {
    val name = (item as? Content.Movie)?.studioName ?: (item as? Content.Series)?.studioName
    val slug = (item as? Content.Movie)?.studioSlug ?: (item as? Content.Series)?.studioSlug
    if (name.isNullOrBlank() || slug.isNullOrBlank()) return null
    return GlassAction(
        id      = "studio",
        icon    = Icons.Outlined.Business,
        label   = stringResource(R.string.detail_studio_chip, name),
        onClick = { onOpen(slug) },
    )
}

/** Favorito del item (false en los tipos que no lo tienen). */
private fun Content.favoriteFlag(): Boolean = when (this) {
    is Content.Movie   -> isFavorite
    is Content.Series  -> isFavorite
    is Content.Episode -> isFavorite
    else               -> false
}

/** Visto del item; null = el tipo no lo tiene (no se ofrece el icono). */
private fun Content.watchedFlag(): Boolean? = when (this) {
    is Content.Movie   -> watched
    is Content.Series  -> watched
    is Content.Episode -> watched
    else               -> null
}

private val PLAY_MIN_WIDTH = 200.dp
private val ACTION_LABEL_HEIGHT = 26.dp
private const val IDENTIFY = "identify"

private val MORE_FOCUSED_CONTENT = Color(0xFF0B0F17)
