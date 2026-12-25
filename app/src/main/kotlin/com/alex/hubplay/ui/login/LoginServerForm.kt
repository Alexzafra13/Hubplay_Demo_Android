package com.alex.hubplay.ui.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.LanServer
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.components.rememberEditOnOk

// ─────────────────────────────────────────────────────────────────────────────
// Stage 1 — Server URL / LAN picker
//
// Three visual states layered into one composable:
//
//  1. LAN servers discovered → big tappable cards on top (primary path,
//     Steam Link style). The URL input collapses into "¿Otro servidor?"
//     so the typed path stays available without competing for attention.
//  2. Still searching, nothing found yet → URL input is primary, with a
//     small "Buscando en tu red…" indicator above.
//  3. Search finished with no hits (router blocks multicast, remote
//     server) → URL input is primary, no spinner.
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun ServerUrlForm(ui: LoginUiState, viewModel: LoginViewModel) {
    Text(
        text      = stringResource(R.string.login_title),
        style     = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text      = stringResource(R.string.login_subtitle),
        style     = MaterialTheme.typography.bodyMedium,
        color     = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(28.dp))

    val hasLanHits = ui.lanDiscovery.isNotEmpty()

    if (hasLanHits) {
        // LAN cards as the primary action — large, tappable, focusable.
        LanServerList(
            entries   = ui.lanDiscovery,
            searching = ui.lanSearching,
            onPick    = { url -> viewModel.pickServer(url) },
        )
        Spacer(Modifier.height(20.dp))
        // Subtle divider + the typed URL path as a secondary affordance.
        SecondaryUrlInput(ui, viewModel)
    } else {
        // No LAN hits → typed URL is the only path. We still want to
        // tell the user *something* about the search so they're not
        // guessing — either "we're looking" with the spinner, or
        // "we looked and found nothing, want to try again?" with a
        // retry. Either takes the same vertical real estate so the
        // form below doesn't jump when the state flips.
        if (ui.lanSearching) {
            LanSearchingPill()
        } else {
            LanNoResultsPill(onSearchAgain = viewModel::restartLanSearch)
        }
        Spacer(Modifier.height(14.dp))
        PrimaryUrlInput(ui, viewModel)
    }
}

@Composable
private fun LanServerList(
    entries:   List<LanServer>,
    searching: Boolean,
    onPick:    (String) -> Unit,
) {
    // Al salir la lista cambia el formulario y el foco se perdía.
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier              = Modifier.padding(bottom = 4.dp),
        ) {
            Icon(
                imageVector        = Icons.Outlined.Lan,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary,
                modifier           = Modifier.size(18.dp),
            )
            Text(
                text  = stringResource(R.string.login_lan_discovered),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            if (searching) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier    = Modifier.size(12.dp),
                    color       = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        entries.forEachIndexed { index, entry ->
            LanServerCard(entry, onPick, if (index == 0) Modifier.focusRequester(first) else Modifier)
        }
    }
}

@Composable
private fun LanServerCard(entry: LanServer, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        color          = MaterialTheme.colorScheme.surface,
        shape          = RoundedCornerShape(14.dp),
        tonalElevation = 3.dp,
        border         = BorderStroke(2.dp, if (focused) Color.White else Color.Transparent),
        modifier       = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = { onPick(entry.url) }),
    ) {
        Row(
            modifier              = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Round badge with the brand mark colour so a TV user sees a
            // clear hit target even at distance.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector        = Icons.Outlined.Lan,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.primary,
                    modifier           = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = entry.displayName,
                    style      = MaterialTheme.typography.bodyLarge,
                    color      = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = entry.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector        = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LanSearchingPill() {
    Surface(
        color    = MaterialTheme.colorScheme.surface,
        shape    = RoundedCornerShape(999.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier              = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier    = Modifier.size(14.dp),
                color       = MaterialTheme.colorScheme.primary,
            )
            Text(
                text  = stringResource(R.string.login_lan_searching),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Shown when the discovery window closed with zero hits. Same visual
 * frame as [LanSearchingPill] (so the form doesn't jump when the
 * timeout fires) but swaps the spinner for a "Buscar de nuevo" button.
 * Common when the user is on the emulator (no multicast) or on a guest
 * VLAN that blocks mDNS — neither hopeless, just needs a nudge.
 */
@Composable
private fun LanNoResultsPill(onSearchAgain: () -> Unit) {
    Surface(
        color    = MaterialTheme.colorScheme.surface,
        shape    = RoundedCornerShape(999.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier              = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector        = Icons.Outlined.Lan,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier           = Modifier.size(16.dp),
            )
            Text(
                text     = stringResource(R.string.login_lan_no_results),
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TvButton(label = stringResource(R.string.login_lan_search_again), onClick = onSearchAgain)
        }
    }
}

@Composable
private fun PrimaryUrlInput(ui: LoginUiState, viewModel: LoginViewModel) {
    val continueRequester = remember { FocusRequester() }
    UrlField(ui, viewModel, down = continueRequester, label = stringResource(R.string.login_server_label))
    Spacer(Modifier.height(20.dp))
    Button(
        onClick        = viewModel::onContinueClicked,
        enabled        = !ui.isStarting && ui.serverUrl.isNotBlank(),
        modifier       = Modifier.fillMaxWidth().height(52.dp).focusRequester(continueRequester),
        shape          = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        if (ui.isStarting) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier    = Modifier.size(20.dp),
                color       = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text(stringResource(R.string.login_continue))
        }
    }
}

/**
 * Compact variant of the URL input shown UNDER the LAN list. Same logic
 * but visually demoted — smaller heading, lighter button — so it reads
 * as "fallback for power users" not "the main thing you should do".
 */
@Composable
private fun SecondaryUrlInput(ui: LoginUiState, viewModel: LoginViewModel) {
    Text(
        text       = stringResource(R.string.login_other_server),
        style      = MaterialTheme.typography.labelLarge,
        color      = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(10.dp))
    val continueRequester = remember { FocusRequester() }
    UrlField(ui, viewModel, down = continueRequester)
    Spacer(Modifier.height(12.dp))
    TvButton(
        label    = stringResource(R.string.login_continue),
        onClick  = viewModel::onContinueClicked,
        enabled  = !ui.isStarting && ui.serverUrl.isNotBlank(),
        modifier = Modifier.fillMaxWidth().focusRequester(continueRequester),
    )
}

/** La dirección del servidor. Con el mando, ↓ lleva a "Continuar" y OK abre el teclado. */
@Composable
private fun UrlField(ui: LoginUiState, viewModel: LoginViewModel, down: FocusRequester, label: String? = null) {
    val edit = rememberEditOnOk()
    OutlinedTextField(
        value           = ui.serverUrl,
        onValueChange   = viewModel::onServerUrlChange,
        readOnly        = edit.readOnly,
        label           = label?.let { { Text(it) } },
        placeholder     = { Text(stringResource(R.string.login_server_hint)) },
        singleLine      = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            edit.done()
            if (ui.serverUrl.isNotBlank()) viewModel.onContinueClicked()
        }),
        modifier        = Modifier
            .fillMaxWidth()
            .focusProperties { this.down = down }
            .then(edit.modifier()),
        shape           = RoundedCornerShape(12.dp),
    )
}

/**
 * Full-screen "Conectando con HubPlay…" while the auto-skip path is
 * waiting for /auth/device/start to come back. Surfaces the server we
 * picked so the user sees the auto-decision explicitly — no naked
 * spinner, no mystery delay before the QR appears.
 */
@Composable
internal fun AutoConnectingOverlay(ui: LoginUiState) {
    val picked = ui.lanDiscovery.firstOrNull { it.url == ui.serverUrl }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier            = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector        = Icons.Outlined.Lan,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary,
                modifier           = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text       = stringResource(R.string.login_auto_connecting),
            style      = MaterialTheme.typography.titleMedium,
            color      = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            textAlign  = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text      = picked?.displayName ?: ui.serverUrl,
            style     = MaterialTheme.typography.bodyMedium,
            color     = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text  = ui.serverUrl,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier    = Modifier.size(22.dp),
            color       = MaterialTheme.colorScheme.primary,
        )
    }
}
