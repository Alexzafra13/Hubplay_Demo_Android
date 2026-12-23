package com.alex.hubplay.ui.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.DeviceCodeStatus
import com.alex.hubplay.ui.components.QrCode

// ─────────────────────────────────────────────────────────────────────────────
// Stage 2 — Pairing (QR + manual code)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun PairingForm(ui: LoginUiState, viewModel: LoginViewModel, isWide: Boolean) {
    val start = ui.pairingStart ?: return

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier            = Modifier.fillMaxWidth(),
    ) {
        // ── Title ──────────────────────────────────────────────────────
        Text(
            text       = stringResource(R.string.login_pairing_title),
            style      = MaterialTheme.typography.headlineMedium,
            color      = MaterialTheme.colorScheme.onBackground,
            textAlign  = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))

        // ── Step 1: open this URL ─────────────────────────────────────
        UrlInstruction(verifyUrl = start.verifyUrl)
        Spacer(Modifier.height(16.dp))

        // ── Step 2: code (hero) + QR (alternative) ────────────────────
        // The user code is the practical path on a TV remote — phones
        // usually fail to scan a QR cleanly across the living room — so
        // it gets the visual weight; the QR demotes to a secondary
        // "or scan with your phone" shortcut with a divider in between.
        if (isWide) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                BigCodeBlock(userCode = start.userCode, modifier = Modifier.weight(CODE_WEIGHT))
                OrDivider(orientation = OrOrientation.Vertical, height = 200.dp)
                CompactQrBlock(payload = start.verifyUrlComplete, modifier = Modifier.weight(1f))
            }
        } else {
            BigCodeBlock(userCode = start.userCode, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(22.dp))
            OrDivider(orientation = OrOrientation.Horizontal)
            Spacer(Modifier.height(22.dp))
            CompactQrBlock(payload = start.verifyUrlComplete, modifier = Modifier.fillMaxWidth())
        }

        // ── Poll status — sits with the code, not floating ─────────────
        Spacer(Modifier.height(16.dp))
        PollStatusRow(ui.pollStatus)
        Spacer(Modifier.height(4.dp))

        TextButton(onClick = viewModel::onCancelPairing) {
            Text(stringResource(R.string.login_pairing_change_url))
        }
    }
}

@Composable
private fun UrlInstruction(verifyUrl: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text       = stringResource(R.string.login_pairing_step_url),
            style      = MaterialTheme.typography.bodyMedium,
            color      = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign  = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            color    = MaterialTheme.colorScheme.surface,
            shape    = RoundedCornerShape(999.dp),
            tonalElevation = 2.dp,
        ) {
            Text(
                text       = verifyUrl,
                style      = MaterialTheme.typography.titleSmall,
                color      = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                modifier   = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun BigCodeBlock(userCode: String, modifier: Modifier = Modifier) {
    Column(
        modifier            = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text       = stringResource(R.string.login_pairing_step_code),
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            color    = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
            shape    = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
            border   = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
            ),
        ) {
            Text(
                text          = formatUserCode(userCode),
                style         = MaterialTheme.typography.displayLarge,
                color         = MaterialTheme.colorScheme.primary,
                fontWeight    = FontWeight.Bold,
                fontFamily    = FontFamily.Monospace,
                letterSpacing = 4.sp,
                textAlign     = TextAlign.Center,
                maxLines      = 1,
                modifier      = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
            )
        }
    }
}

@Composable
private fun CompactQrBlock(payload: String, modifier: Modifier = Modifier) {
    Column(
        modifier            = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text       = stringResource(R.string.login_pairing_qr_secondary),
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))
        QrCode(
            payload = payload,
            size    = 200.dp,
            fgColor = Color.Black,
            bgColor = Color.White,
        )
    }
}

private enum class OrOrientation { Horizontal, Vertical }

@Composable
private fun OrDivider(
    orientation: OrOrientation,
    height:      androidx.compose.ui.unit.Dp = 1.dp,
) {
    val label = stringResource(R.string.login_pairing_or)
    val lineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    when (orientation) {
        OrOrientation.Horizontal -> Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier              = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.weight(1f).height(1.dp).background(lineColor))
            Text(
                text       = label.uppercase(),
                style      = MaterialTheme.typography.labelSmall,
                color      = labelColor,
                fontWeight = FontWeight.SemiBold,
                modifier   = Modifier.padding(horizontal = 14.dp),
            )
            Box(modifier = Modifier.weight(1f).height(1.dp).background(lineColor))
        }
        OrOrientation.Vertical -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier            = Modifier.height(height),
        ) {
            Box(modifier = Modifier.weight(1f).width(1.dp).background(lineColor))
            Text(
                text       = label.uppercase(),
                style      = MaterialTheme.typography.labelSmall,
                color      = labelColor,
                fontWeight = FontWeight.SemiBold,
                modifier   = Modifier.padding(vertical = 10.dp),
            )
            Box(modifier = Modifier.weight(1f).width(1.dp).background(lineColor))
        }
    }
}

/**
 * The backend hands us "ABCD-EFGH" already. If for any reason we get
 * a canonical 8-char form ("ABCDEFGH"), insert the dash so the user
 * sees the same visual grouping every time.
 */
private fun formatUserCode(raw: String): String {
    if (raw.contains("-")) return raw
    return if (raw.length == 2 * CODE_GROUP) "${raw.take(CODE_GROUP)}-${raw.drop(CODE_GROUP)}" else raw
}

private const val CODE_GROUP = 4

/** El código manda sobre el QR cuando van en fila. */
private const val CODE_WEIGHT = 1.4f

@Composable
private fun PollStatusRow(status: DeviceCodeStatus?) {
    val message = when (status) {
        is DeviceCodeStatus.Pending,
        null                         -> stringResource(R.string.login_pairing_waiting)
        is DeviceCodeStatus.Approved -> stringResource(R.string.login_pairing_approved)
        is DeviceCodeStatus.Expired  -> stringResource(R.string.login_pairing_expired)
        is DeviceCodeStatus.Failed   -> status.message
    }
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier              = Modifier.fillMaxWidth(),
    ) {
        if (status is DeviceCodeStatus.Pending || status == null) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier    = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(text = message, style = MaterialTheme.typography.bodyMedium)
    }
}
