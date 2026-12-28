package com.alex.hubplay.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.CertPinStore
import java.text.DateFormat
import java.util.Date

/**
 * Ajustes → "Servidores de confianza": los certificados que se aceptaron a
 * mano, con su huella para compararla con la del servidor. Olvidar uno hace
 * que la próxima conexión vuelva a preguntar.
 */
@Composable
fun TrustedServersScreen(viewModel: TrustedServersViewModel, onBack: () -> Unit) {
    val entries by viewModel.entries.collectAsState()
    TrustedServersContent(entries, onForget = viewModel::forget, onBack = onBack)
}

@Composable
internal fun TrustedServersContent(pins: List<CertPinStore.Pin>, onForget: (String) -> Unit, onBack: () -> Unit) {
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    SettingsSubscreen(
        title  = stringResource(R.string.trusted_screen_title),
        help   = stringResource(R.string.settings_trusted_help),
        onBack = onBack,
    ) {
        if (pins.isEmpty()) {
            SettingsNotice {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = softColor(0f), modifier = Modifier.size(36.dp))
                Text(stringResource(R.string.trusted_screen_empty), style = MaterialTheme.typography.bodyMedium, color = softColor(0f))
            }
        } else {
            SettingsList(grabsFocus = true) { lens ->
                pins.forEach { pin ->
                    key(pin.host) {
                        ConfirmRow(
                            lens      = lens,
                            text      = RowText(
                                label  = pin.host,
                                detail = stringResource(R.string.trusted_added_at, dates.format(Date(pin.addedAt))) +
                                    "\n" + pin.fingerprint,
                                icon   = Icons.Outlined.Shield,
                            ),
                            onConfirm = { onForget(pin.host) },
                        ) { cover -> RowAction(R.string.trusted_action_forget, cover) }
                    }
                }
            }
        }
    }
}
