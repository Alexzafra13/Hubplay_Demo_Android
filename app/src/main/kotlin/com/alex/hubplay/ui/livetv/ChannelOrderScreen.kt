package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvRepository
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ConfirmTvButton
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.OnAccent
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * Channel reorder + hide screen.
 *
 * Layout: top bar (back + title) → optional library tab row → vertical
 * list of channels with action buttons per row. Each row exposes three
 * focusable actions: move up, move down, toggle hidden. D-pad ↑/↓
 * traverses rows; ←/→ traverses the action buttons inside a row.
 *
 * UX notes:
 *  - The "Move up" / "Move down" buttons are deliberately explicit (vs.
 *    a long-press / "OK enters move mode" affordance) because they're
 *    self-discoverable on first use, just as usable with a mouse, and
 *    a Compose-on-TV "modal move mode" needs more focus management
 *    than its UX value warrants for a settings screen.
 *  - Hidden channels stay visible here (greyed out + Visibility-off icon)
 *    so the user can unhide them. The main Live TV screen excludes them.
 *  - Each edit writes to [ChannelOrderStore]; [LiveTvViewModel] observes
 *    that flow and re-applies prefs to its in-memory channel list, so
 *    the user sees the new order/hidden state the moment they nav back.
 *    No explicit "save" button; back-press is the exit.
 */
@Composable
fun ChannelOrderScreen(
    viewModel: ChannelOrderViewModel,
    onBack:    () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()

    Surface(modifier = Modifier.fillMaxSize(), color = BgBase) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                title  = stringResource(R.string.channel_order_title),
                onBack = onBack,
                onReset = ui.selectedLibraryId?.let { id -> { viewModel.resetLibrary(id) } },
            )

            when {
                ui.isLoading && ui.libraries.isEmpty() -> CenteredSpinner()
                ui.error != null && ui.libraries.isEmpty() ->
                    ErrorState(message = ui.error!!, onRetry = viewModel::load)
                ui.libraries.isEmpty() ->
                    EmptyState(
                        title    = stringResource(R.string.livetv_empty_title),
                        subtitle = stringResource(R.string.livetv_empty_subtitle),
                    )
                else -> {
                    // Transient errors (failed PUTs after the initial load
                    // succeeded) surface as a dismissable banner above the
                    // list, so the user knows the last edit didn't stick
                    // even though earlier edits did.
                    if (ui.error != null && ui.libraries.isNotEmpty()) {
                        TransientErrorBanner(
                            message    = ui.error!!,
                            onDismiss  = viewModel::clearError,
                        )
                    }
                    Content(
                        ui              = ui,
                        onSelectLibrary = viewModel::selectLibrary,
                        onMoveUp        = { libId, index -> viewModel.moveUp(libId, index) },
                        onMoveDown      = { libId, index -> viewModel.moveDown(libId, index) },
                        onToggleHidden  = { libId, channelId -> viewModel.toggleHidden(libId, channelId) },
                        onAppendDigit   = { channelId, digit -> viewModel.appendMoveDigit(channelId, digit) },
                        onPopDigit      = viewModel::popMoveDigit,
                        onCommitMove    = viewModel::commitPendingMove,
                        onCancelMove    = viewModel::cancelPendingMove,
                    )
                }
            }
        }
    }
}

@Composable
private fun Content(
    ui:              ChannelOrderUiState,
    onSelectLibrary: (String) -> Unit,
    onMoveUp:        (String, Int) -> Unit,
    onMoveDown:      (String, Int) -> Unit,
    onToggleHidden:  (String, String) -> Unit,
    onAppendDigit:   (String, Char) -> Unit,
    onPopDigit:      () -> Unit,
    onCommitMove:    () -> Unit,
    onCancelMove:    () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (ui.libraries.size > 1) {
            LibraryTabs(
                libraries       = ui.libraries.map {
                    val all = it.id == LiveTvRepository.ALL_LISTS
                    it.id to if (all) stringResource(R.string.channel_order_all_lists) else it.name.ifBlank { it.id }
                },
                selectedId      = ui.selectedLibraryId,
                onSelect        = onSelectLibrary,
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val libId    = ui.selectedLibraryId
            val channels = ui.displayChannels
            if (libId == null || channels.isEmpty()) {
                EmptyState(
                    title    = stringResource(R.string.channel_order_empty_title),
                    subtitle = stringResource(R.string.channel_order_empty_subtitle),
                )
            } else {
                // Se entra por el primer canal, no por la flecha de volver.
                val firstRow = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    runCatching { firstRow.requestFocus() }
                }
                LazyColumn(
                    modifier            = Modifier.fillMaxSize(),
                    contentPadding      = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "header_hint") {
                        Text(
                            text  = stringResource(R.string.channel_order_help),
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    itemsIndexed(channels, key = { _, ch -> ch.id }) { index, channel ->
                        ChannelOrderRow(
                            modifier       = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
                            channel        = channel,
                            position       = index + 1,
                            isFirst        = index == 0,
                            isLast         = index == channels.lastIndex,
                            pendingDigits  = ui.pendingMove?.takeIf { it.channelId == channel.id }?.digits,
                            actions        = ChannelRowActions(
                                onMoveUp       = { onMoveUp(libId, index) },
                                onMoveDown     = { onMoveDown(libId, index) },
                                onToggleHidden = { onToggleHidden(libId, channel.id) },
                                onAppendDigit  = { digit -> onAppendDigit(channel.id, digit) },
                                onPopDigit     = onPopDigit,
                                onCommitMove   = onCommitMove,
                                onCancelMove   = onCancelMove,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    title:   String,
    onBack:  () -> Unit,
    onReset: (() -> Unit)?,
) {
    Row(
        modifier              = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        BackPill(onBack = onBack)
        Spacer(Modifier.width(8.dp))
        Text(
            text       = title,
            style      = MaterialTheme.typography.headlineSmall,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
            modifier   = Modifier.weight(1f),
        )
        if (onReset != null) {
            ConfirmTvButton(stringResource(R.string.channel_order_reset), onConfirm = onReset, icon = Icons.Outlined.Refresh)
        }
    }
}

@Composable
private fun LibraryTabs(
    libraries:  List<Pair<String, String>>,
    selectedId: String?,
    onSelect:   (String) -> Unit,
) {
    // Horizontal scroll handles the rare case where the user has many
    // IPTV libraries; LazyRow would be overkill for a handful of chips.
    val scroll = rememberScrollState()
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        libraries.forEach { (id, name) ->
            LibraryChip(
                label    = name,
                selected = id == selectedId,
                onClick  = { onSelect(id) },
            )
        }
    }
}

@Composable
private fun LibraryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val bg = if (selected) Accent else Color.Transparent
    val fg = when {
        selected -> OnAccent
        focused  -> TextPrimary
        else     -> TextSecondary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .then(
                if (focused && !selected) Modifier.border(1.5.dp, Accent, RoundedCornerShape(20.dp))
                else Modifier,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interactionSource,
                indication        = null,
                onClick           = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text       = label,
            color      = fg,
            fontSize   = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/** Teclas sobre una fila: mover, ocultar y teclear la posición de destino. */
private class ChannelRowActions(
    val onMoveUp:       () -> Unit,
    val onMoveDown:     () -> Unit,
    val onToggleHidden: () -> Unit,
    val onAppendDigit:  (Char) -> Unit,
    val onPopDigit:     () -> Unit,
    val onCommitMove:   () -> Unit,
    val onCancelMove:   () -> Unit,
)

@Composable
private fun ChannelOrderRow(
    channel:       LiveChannel,
    position:      Int,
    isFirst:       Boolean,
    isLast:        Boolean,
    /** Números tecleados para esta fila, o null si no se está moviendo. */
    pendingDigits: String?,
    actions:       ChannelRowActions,
    modifier:      Modifier = Modifier,
) {
    val isMoveTarget = pendingDigits != null
    var rowFocused by remember { mutableStateOf(false) }
    // La búsqueda geométrica no entra en lo que hay DENTRO de lo enfocado: →
    // saltaba a "Restablecer" y con el mando no se llegaba a los botones.
    val row = remember { FocusRequester() }
    val firstButton = remember { FocusRequester() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            // En acento mientras se teclea la posición, como al marcar un
            // canal con los números del mando.
            .border(
                width = 2.dp,
                color = when {
                    isMoveTarget -> Accent
                    rowFocused   -> Color.White
                    else         -> Color.Transparent
                },
                shape = RoundedCornerShape(10.dp),
            )
            .onFocusChanged { state ->
                val nowFocused = state.isFocused || state.hasFocus
                // Salir a medias cancela: los números no deben quedarse en
                // una fila que ya se dejó.
                if (rowFocused && !nowFocused && isMoveTarget) actions.onCancelMove()
                rowFocused = nowFocused
            }
            .focusRequester(row)
            .focusProperties { right = firstButton }
            .focusable()
            .onPreviewKeyEvent { event -> onRowKey(event, isMoveTarget, actions) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text       = if (isMoveTarget) "→ $pendingDigits" else "$position",
            color      = if (isMoveTarget) Accent else TextSecondary,
            fontSize   = 13.sp,
            fontWeight = if (isMoveTarget) FontWeight.Bold else FontWeight.Medium,
            modifier   = Modifier.width(56.dp),
        )
        ChannelRowText(channel, Modifier.weight(1f))
        RowButtons(
            isHidden = channel.hidden,
            isFirst  = isFirst,
            isLast   = isLast,
            actions  = actions,
            focus    = RowFocus(row, firstButton),
        )
    }
}

/** Los números abren un movimiento; con uno abierto, OK lo confirma y Escape lo deja. */
private fun onRowKey(event: KeyEvent, isMoveTarget: Boolean, actions: ChannelRowActions): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val char = event.utf16CodePoint.toChar()
    if (char.isDigit()) {
        actions.onAppendDigit(char)
        return true
    }
    if (!isMoveTarget) return false
    when (event.key) {
        Key.Backspace -> actions.onPopDigit()
        Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> actions.onCommitMove()
        Key.Escape -> actions.onCancelMove()
        else -> return false
    }
    return true
}

@Composable
private fun ChannelRowText(channel: LiveChannel, modifier: Modifier) {
    val hiddenBadge = stringResource(R.string.channel_order_hidden_badge)
    val details = listOfNotNull(
        "LCN ${channel.number}".takeIf { channel.number > 0 },
        channel.groupName.takeIf { it.isNotBlank() },
        hiddenBadge.takeIf { channel.hidden },
    )
    Column(modifier) {
        Text(
            text       = channel.name,
            color      = if (channel.hidden) TextSecondary else TextPrimary,
            fontSize   = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
        if (details.isNotEmpty()) {
            Text(
                text     = details.joinToString(" · "),
                color    = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Por dónde se entra a los botones de una fila ([firstButton]) y a dónde se sale con ← ([row]). */
private class RowFocus(val row: FocusRequester, val firstButton: FocusRequester)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RowButtons(
    isHidden: Boolean,
    isFirst:  Boolean,
    isLast:   Boolean,
    actions:  ChannelRowActions,
    focus:    RowFocus,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ActionButton(
            icon               = Icons.Filled.ArrowUpward,
            contentDescription = stringResource(R.string.channel_order_move_up),
            enabled            = !isFirst,
            onClick            = actions.onMoveUp,
            modifier           = Modifier.focusRequester(focus.firstButton).focusProperties { left = focus.row },
        )
        ActionButton(
            icon               = Icons.Filled.ArrowDownward,
            contentDescription = stringResource(R.string.channel_order_move_down),
            enabled            = !isLast,
            onClick            = actions.onMoveDown,
        )
        ActionButton(
            icon               = if (isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            contentDescription = stringResource(if (isHidden) R.string.channel_order_show else R.string.channel_order_hide),
            enabled            = true,
            onClick            = actions.onToggleHidden,
            modifier           = Modifier.focusProperties { right = FocusRequester.Cancel },
        )
    }
}

@Composable
private fun ActionButton(
    icon:               androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled:            Boolean,
    onClick:            () -> Unit,
    modifier:           Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val tint = when {
        !enabled -> TextSecondary.copy(alpha = 0.35f)
        focused  -> OnAccent
        else     -> TextPrimary
    }
    val bg = when {
        !focused -> Color.Transparent
        enabled  -> Accent
        else     -> Color.White.copy(alpha = 0.12f)
    }
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            // Apagado sigue admitiendo el foco: al llegar arriba del todo con
            // ↑ el botón se apaga y, si lo soltara, el foco se iría al menú.
            .clickable(
                interactionSource = interactionSource,
                indication        = null,
                onClick           = { if (enabled) onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector        = icon,
            contentDescription = contentDescription,
            tint               = tint,
            modifier           = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun TransientErrorBanner(message: String, onDismiss: () -> Unit) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text     = message,
            color    = MaterialTheme.colorScheme.onErrorContainer,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TvButton(label = stringResource(R.string.action_close), onClick = onDismiss)
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String) {
    Column(
        modifier              = Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement   = Arrangement.Center,
        horizontalAlignment   = Alignment.CenterHorizontally,
    ) {
        Text(
            text       = title,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
            fontSize   = 18.sp,
            textAlign  = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text      = subtitle,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize  = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

