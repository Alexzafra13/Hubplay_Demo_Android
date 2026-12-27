package com.alex.hubplay.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.LiquidLens
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.theme.Accent
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Ajustes → "Dispositivos conectados": dónde está abierta la cuenta (la
 * tele, el móvil, el navegador…). Sirve para echar a un aparato perdido
 * o prestado sin tener que ir a la web.
 */
@Composable
fun DevicesScreen(viewModel: DevicesViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsState()
    DevicesContent(ui, onRetry = viewModel::load, onRevoke = viewModel::revoke, onBack = onBack)
}

@Composable
internal fun DevicesContent(ui: DevicesUiState, onRetry: () -> Unit, onRevoke: (Device) -> Unit, onBack: () -> Unit) {
    SettingsSubscreen(stringResource(R.string.devices_screen_title), stringResource(R.string.devices_help), onBack) {
        when {
            ui.isLoading -> SettingsNotice { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            ui.error     -> SettingsNotice {
                Text(stringResource(R.string.devices_error), color = MaterialTheme.colorScheme.error)
                TvButton(label = stringResource(R.string.action_retry), onClick = onRetry)
            }
            else         -> SettingsList(grabsFocus = true) { lens ->
                ui.devices.forEach { device -> key(device.id) { DeviceRow(lens, device, onRevoke = { onRevoke(device) }) } }
            }
        }
    }
}

@Composable
private fun DeviceRow(lens: LiquidLens, device: Device, onRevoke: () -> Unit) {
    val formatter = remember {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())
    }
    val text = RowText(
        label  = device.name ?: stringResource(R.string.devices_unnamed),
        detail = listOfNotNull(
            stringResource(if (device.linked) R.string.devices_method_linked else R.string.devices_method_password),
            device.ip,
            device.lastActive?.let { stringResource(R.string.devices_last_active, formatter.format(it)) },
        ).joinToString(" · "),
        icon   = Icons.Outlined.Devices,
    )
    if (device.current) {
        SettingRow(lens, text, onClick = {}, row = device.id) { CurrentBadge() }
    } else {
        ConfirmRow(lens, text, onConfirm = onRevoke, row = device.id) { cover -> RowAction(R.string.devices_action_revoke, cover) }
    }
}

@Composable
private fun CurrentBadge() {
    Text(
        text       = stringResource(R.string.devices_current),
        style      = MaterialTheme.typography.labelMedium,
        color      = MaterialTheme.colorScheme.onPrimary,
        fontWeight = FontWeight.SemiBold,
        modifier   = Modifier.background(Accent, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}
