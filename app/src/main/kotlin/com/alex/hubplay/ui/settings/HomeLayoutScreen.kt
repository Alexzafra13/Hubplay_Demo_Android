package com.alex.hubplay.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.HeroIconButton
import com.alex.hubplay.ui.home.homeRowTitle
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.BgCard
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * Ajustes → Inicio: qué filas salen y en qué orden. OK sobre una fila la
 * muestra o la oculta; a su derecha, las flechas que la suben y la bajan.
 */
@Composable
fun HomeLayoutScreen(
    viewModel: HomeLayoutViewModel,
    onBack:    () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(ui.rows.isNotEmpty()) {
        if (ui.rows.isNotEmpty()) runCatching { firstRowFocus.requestFocus() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = BgBase) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackPill(onBack = onBack)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text       = stringResource(R.string.home_layout_title),
                        style      = MaterialTheme.typography.headlineSmall,
                        color      = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text  = stringResource(R.string.home_layout_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            ui.error?.let { err ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = viewModel::clearError) { Text(stringResource(R.string.action_dismiss)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            when {
                ui.isLoading && ui.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                ui.rows.isEmpty() -> TextButton(onClick = viewModel::load) {
                    Text(stringResource(R.string.action_retry))
                }
                // Son pocas: columna normal, y al mover una fila el foco va con ella.
                else -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier            = Modifier.widthIn(max = ROW_MAX_WIDTH).verticalScroll(rememberScrollState()),
                ) {
                    ui.rows.forEachIndexed { index, row ->
                        val title = homeRowTitle(row.id, ui.listOf(row))
                        // Guardada por la web y sin saber qué lista es: no hay nombre que poner.
                        if (title.isBlank()) return@forEachIndexed
                        key(row.id) {
                            HomeRowItem(
                                title    = title,
                                visible  = row.visible,
                                isEmpty  = ui.isEmpty(row),
                                index    = index,
                                onToggle = { viewModel.toggle(row.id) },
                                onMove   = { by -> viewModel.move(row.id, by) },
                                modifier = if (index == 0) Modifier.focusRequester(firstRowFocus) else Modifier,
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRowItem(
    title:    String,
    visible:  Boolean,
    isEmpty:  Boolean,
    index:    Int,
    onToggle: () -> Unit,
    onMove:   (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    val intoView = remember { BringIntoViewRequester() }
    // Al moverla no cambia el foco, así que nadie más la trae a la vista.
    LaunchedEffect(index) { if (hasFocus) intoView.bringIntoView() }
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier              = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(intoView)
            .onFocusChanged { hasFocus = it.hasFocus },
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier              = modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) BgCard else BgCard.copy(alpha = ROW_IDLE_ALPHA))
                .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                .onFocusChanged { focused = it.isFocused }
                .clickable(interactionSource = null, indication = null, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Icon(
                imageVector        = if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                contentDescription = stringResource(if (visible) R.string.home_layout_hide else R.string.home_layout_show),
                tint               = if (visible) TextPrimary else TextSecondary,
                modifier           = Modifier.size(20.dp),
            )
            Text(
                text       = title,
                color      = if (visible) TextPrimary else TextSecondary,
                fontSize   = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
                modifier   = Modifier.weight(1f),
            )
            val state = when {
                isEmpty -> R.string.home_layout_empty
                visible -> R.string.home_layout_shown
                else    -> R.string.home_layout_hidden
            }
            Text(text = stringResource(state), color = TextSecondary, fontSize = 12.sp)
        }
        // Siguen activas en los extremos: si se apagaran con el foco puesto, se perdería.
        HeroIconButton(
            icon               = Icons.Filled.ArrowUpward,
            contentDescription = stringResource(R.string.home_layout_move_up),
            onClick            = { onMove(-1) },
            size               = ACTION_SIZE,
        )
        HeroIconButton(
            icon               = Icons.Filled.ArrowDownward,
            contentDescription = stringResource(R.string.home_layout_move_down),
            onClick            = { onMove(1) },
            size               = ACTION_SIZE,
        )
    }
}

private val ROW_MAX_WIDTH = 760.dp
private val ACTION_SIZE = 36.dp
private const val ROW_IDLE_ALPHA = 0.55f
