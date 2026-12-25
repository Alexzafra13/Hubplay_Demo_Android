package com.alex.hubplay.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.DeviceCodeStatus
import com.alex.hubplay.ui.components.ReportContentReady

/**
 * Login surface — two stages share one composable so the user's typed
 * URL is preserved if they cancel-and-retry pairing.
 *
 * Stage 1 — ServerUrl: URL input + a live list of LAN servers discovered
 *           via mDNS (NsdManager). Tap a discovered entry to fill the
 *           URL field with one tap.
 *
 * Stage 2 — Pairing: TWO equally-prominent options arranged side-by-side
 *           on wide layouts (TV, tablets, foldables) and stacked on
 *           phones — a QR encoding the `verification_uri_complete` (RFC
 *           8628 §3.3.1) for scanning from an already-paired device, and
 *           the manual user_code in big monospace for entry through the
 *           web's Settings → Devices panel. Both options reach the same
 *           server endpoint; the user picks whichever is closer to hand.
 */
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onAuthenticated: () -> Unit,
) {
    val ui by viewModel.uiState.collectAsState()
    ReportContentReady(ready = true)

    LaunchedEffect(ui.pollStatus) {
        if (ui.pollStatus is DeviceCodeStatus.Approved) onAuthenticated()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background,
    ) {
        // Subtle radial gradient to lift the background away from pure
        // black — same trick the web client uses on Login.tsx.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.background,
                        ),
                        radius = 1400f,
                    )
                ),
        ) {
            BoxWithConstraints(
                modifier         = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                val isWide = maxWidth >= 720.dp
                val contentMaxWidth = if (ui.stage == LoginStage.Pairing && isWide) 880.dp else 480.dp

                Column(
                    modifier = Modifier
                        .widthIn(max = contentMaxWidth)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // En el paso de emparejamiento el contenido (código + QR)
                    // ya llena un canvas TV de 540dp; el wordmark se retira
                    // para que nada quede cortado por arriba. El título
                    // "Empareja este dispositivo" hace de cabecera.
                    if (ui.stage != LoginStage.Pairing) {
                        Image(
                            painter            = painterResource(R.drawable.brand_wordmark),
                            contentDescription = stringResource(R.string.brand_hubplay),
                            modifier           = Modifier.height(64.dp),
                        )
                        Spacer(Modifier.height(32.dp))
                    }

                    when {
                        // Single LAN server got auto-picked → render the
                        // "Conectando…" overlay even while stage is still
                        // ServerUrl, so the user sees the auto-decision
                        // happen explicitly rather than a stage flicker.
                        ui.stage == LoginStage.ServerUrl && ui.autoConnected && ui.isStarting ->
                            AutoConnectingOverlay(ui)
                        ui.stage == LoginStage.ServerUrl ->
                            ServerUrlForm(ui, viewModel)
                        ui.stage == LoginStage.Pairing   ->
                            PairingForm(ui, viewModel, isWide)
                    }

                    ui.error?.let { error ->
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text      = error,
                            color     = MaterialTheme.colorScheme.error,
                            style     = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    // TOFU dialog used to live here; it's been hoisted to HubplayApp
    // root so cert rotation while paired (~every 90 days with LE) is
    // caught from any screen, not only Login. LoginViewModel still
    // listens to CertChallengeBus.accepted to auto-retry pickServer
    // after the user accepts — see LoginViewModel.init.
}
