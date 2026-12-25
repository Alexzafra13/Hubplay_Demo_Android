package com.alex.hubplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.ConfirmTvButton
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.theme.BgBase

/**
 * Settings / account info screen.
 *
 * Two sections today — Servidor (which HubPlay instance we're paired
 * with) and Acerca de (app build info). The "Cambiar servidor" action is
 * `onLogOut` underneath: clearing tokens forces the login flow which
 * re-asks for the URL. Future work splits this into "log out" (clear
 * tokens, keep URL) vs "switch server" (clear both) — the current
 * `clearBlocking` keeps the serverUrl, so the login screen starts with
 * the URL pre-filled, which matches what most users will want.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    actions:   SettingsActions,
) {
    val ui by viewModel.ui.collectAsState()
    var showCrashDialog by remember { mutableStateOf(false) }
    val lastButton = rememberSaveable { mutableStateOf<String?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = BgBase) {
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsHeader(stringResource(R.string.settings_title), actions.onBack)
            Box(
                modifier         = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                // verticalScroll: sin él, todo lo que quedaba bajo el pliegue
                // era inalcanzable con el mando: el foco no bajaba de la
                // última tarjeta visible.
                CompositionLocalProvider(LocalLastButton provides lastButton) {
                    Column(
                        modifier            = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        ServerSection(ui.serverUrl, actions)
                        ui.activeProfileName?.let { ProfileSection(it, actions) }
                        PersonalisationSections(actions)
                        TrustSection(actions)
                        DiagnosticsSection(onViewLogs = { showCrashDialog = true }, onClearLogs = viewModel::clearCrashLog)
                        AboutSection(ui)
                    }
                }
            }
        }
    }

    if (showCrashDialog) {
        CrashLogDialog(
            log       = viewModel.readCrashLog(),
            onDismiss = { showCrashDialog = false },
        )
    }
}

/** Flecha y título, común a Ajustes y sus subpantallas. */
@Composable
internal fun SettingsHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier              = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackPill(onBack = onBack)
        Text(
            text       = title,
            style      = MaterialTheme.typography.headlineSmall,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Dos salidas distintas: cerrar sesión conserva la dirección; olvidar el servidor, no. */
@Composable
private fun ServerSection(serverUrl: String?, actions: SettingsActions) {
    SectionCard(title = stringResource(R.string.settings_section_server), icon = Icons.Outlined.Dns) {
        InfoRow(
            label = stringResource(R.string.settings_label_url),
            value = serverUrl ?: stringResource(R.string.settings_value_unknown),
        )
        ActionRow {
            ConfirmTvButton(stringResource(R.string.settings_action_logout), actions.onLogOut, icon = Icons.AutoMirrored.Filled.Logout)
            ConfirmTvButton(stringResource(R.string.settings_action_change_server), actions.onForgetServer, icon = Icons.Outlined.LinkOff)
        }
    }
}

@Composable
private fun ProfileSection(name: String, actions: SettingsActions) {
    SectionCard(title = stringResource(R.string.settings_section_profile), icon = Icons.Outlined.SwitchAccount) {
        InfoRow(label = stringResource(R.string.settings_label_active_profile), value = name)
        HelpText(stringResource(R.string.settings_profile_help))
        ActionRow {
            SettingsButton(
                label   = stringResource(R.string.settings_action_change_profile),
                onClick = actions.onChangeProfile,
                icon    = Icons.Outlined.SwitchAccount,
            )
        }
    }
}

@Composable
private fun PersonalisationSections(actions: SettingsActions) {
    SectionCard(title = stringResource(R.string.settings_section_home), icon = Icons.Outlined.Home) {
        HelpText(stringResource(R.string.settings_home_help))
        ActionRow {
            SettingsButton(
                label   = stringResource(R.string.settings_action_home_layout),
                onClick = { actions.onOpen(SettingsTarget.HomeLayout) },
                icon    = Icons.Outlined.ViewAgenda,
            )
        }
    }
    SectionCard(title = stringResource(R.string.settings_section_personalization), icon = Icons.Outlined.Tune) {
        HelpText(stringResource(R.string.settings_personalization_help))
        ActionRow {
            SettingsButton(
                label   = stringResource(R.string.settings_action_reorder_channels),
                onClick = actions.onReorderChannels,
                icon    = Icons.Filled.SwapVert,
            )
        }
    }
}

@Composable
private fun TrustSection(actions: SettingsActions) {
    SectionCard(title = stringResource(R.string.settings_section_trusted), icon = Icons.Outlined.Shield) {
        HelpText(stringResource(R.string.settings_trusted_help))
        ActionRow {
            SettingsButton(
                label   = stringResource(R.string.settings_action_devices),
                onClick = { actions.onOpen(SettingsTarget.Devices) },
                icon    = Icons.Outlined.Devices,
            )
            SettingsButton(
                label   = stringResource(R.string.settings_action_trusted_servers),
                onClick = { actions.onOpen(SettingsTarget.TrustedServers) },
                icon    = Icons.Outlined.Shield,
            )
        }
    }
}

@Composable
private fun DiagnosticsSection(onViewLogs: () -> Unit, onClearLogs: () -> Unit) {
    SectionCard(title = stringResource(R.string.settings_section_diagnostics), icon = Icons.Outlined.BugReport) {
        HelpText(stringResource(R.string.settings_diagnostics_help))
        ActionRow {
            SettingsButton(stringResource(R.string.settings_action_view_logs), onViewLogs, icon = Icons.Outlined.BugReport)
            SettingsButton(stringResource(R.string.settings_action_clear_logs), onClearLogs, icon = Icons.Outlined.DeleteSweep)
        }
    }
}

@Composable
private fun AboutSection(ui: SettingsUiState) {
    SectionCard(title = stringResource(R.string.settings_section_about), icon = Icons.Outlined.Info) {
        InfoRow(label = stringResource(R.string.settings_label_version), value = ui.appVersion)
        InfoRow(label = stringResource(R.string.settings_label_build), value = ui.buildFlavor)
        InfoRow(label = stringResource(R.string.settings_label_package), value = stringResource(R.string.settings_package_value))
    }
}

/** El botón de Ajustes que tuvo el foco por última vez (su etiqueta). */
private val LocalLastButton = compositionLocalOf<MutableState<String?>> { mutableStateOf(null) }

/** Botón que abre otra pantalla: al volver de ella recupera el foco. */
@Composable
private fun SettingsButton(label: String, onClick: () -> Unit, icon: ImageVector) {
    val last = LocalLastButton.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (last.value == label) {
            withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    TvButton(
        label    = label,
        onClick  = onClick,
        modifier = Modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) last.value = label },
        icon     = icon,
    )
}

@Composable
private fun HelpText(text: String) {
    Text(
        text  = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ActionRow(buttons: @Composable RowScope.() -> Unit) {
    Row(
        modifier              = Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content               = buttons,
    )
}

/** Salidas de la pantalla de Ajustes hacia la navegación. */
@androidx.compose.runtime.Immutable
class SettingsActions(
    val onBack:                () -> Unit,
    val onLogOut:              () -> Unit,
    val onForgetServer:        () -> Unit,
    val onChangeProfile:       () -> Unit = {},
    val onReorderChannels:     () -> Unit = {},
    /** Subpantallas de Ajustes (Inicio, servidores de confianza, dispositivos). */
    val onOpen:                (SettingsTarget) -> Unit = {},
)

/** Subpantallas a las que se llega desde Ajustes. */
enum class SettingsTarget { HomeLayout, TrustedServers, Devices }

@Composable
private fun CrashLogDialog(log: String, onDismiss: () -> Unit) {
    val text = log.ifBlank { stringResource(R.string.settings_crash_dialog_empty) }
    val scroll = rememberScrollState()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton    = {
            TvButton(label = stringResource(R.string.action_close), onClick = onDismiss)
        },
        title  = { Text(stringResource(R.string.settings_crash_dialog_title)) },
        text   = {
            // Stack traces are tall. Wrap in a vertical scroller so the
            // dialog itself stays bounded; horizontal overflow folds to
            // next line at the dialog's max width.
            Text(
                text       = text,
                style      = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier   = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(scroll),
            )
        },
    )
}

@Composable
private fun SectionCard(
    title:   String,
    icon:    ImageVector,
    content: @Composable () -> Unit,
) {
    Surface(
        color          = MaterialTheme.colorScheme.surface,
        shape          = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
        modifier       = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector        = icon,
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.primary,
                    modifier           = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text       = title,
                    style      = MaterialTheme.typography.titleMedium,
                    color      = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier              = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text  = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text       = value,
            style      = MaterialTheme.typography.bodyMedium,
            color      = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}
