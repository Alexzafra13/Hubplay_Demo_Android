package com.alex.hubplay.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.components.AuroraBackground
import com.alex.hubplay.ui.components.GlassPane
import com.alex.hubplay.ui.components.LensColumn
import com.alex.hubplay.ui.components.LiquidLens
import com.alex.hubplay.ui.components.ShellContentEntry
import com.alex.hubplay.ui.components.TvButton
import com.alex.hubplay.ui.whoiswatching.avatarColorFor
import com.alex.hubplay.ui.whoiswatching.initialsOf

/** Ajustes: los apartados a la izquierda y, a la derecha, lo del que está señalado. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, actions: SettingsActions) {
    val ui by viewModel.ui.collectAsState()
    var showCrashLog by remember { mutableStateOf(false) }
    SettingsContent(
        ui      = ui,
        actions = actions,
        log     = CrashLogActions(onView = { showCrashLog = true }, onClear = viewModel::clearCrashLog),
    )
    if (showCrashLog) {
        CrashLogDialog(log = remember { viewModel.readCrashLog() }, onDismiss = { showCrashLog = false })
    }
}

@Composable
internal fun SettingsContent(ui: SettingsUiState, actions: SettingsActions, log: CrashLogActions) {
    var section by rememberSaveable { mutableStateOf(SettingsSection.Account) }
    // La fila que abrió otra pantalla: al volver recupera el foco.
    var openedRow by rememberSaveable { mutableStateOf<String?>(null) }
    val menu = remember { FocusRequester() }
    val detail = remember { FocusRequester() }
    var inDetail by remember { mutableStateOf(false) }

    BackHandler(enabled = inDetail) { menu.requestFocus() }
    ShellContentEntry { menu }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (openedRow == null) runCatching { menu.requestFocus() }
    }

    AuroraBackground {
        Row(
            modifier              = Modifier.fillMaxSize().padding(start = 32.dp, end = 40.dp, top = 36.dp, bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SectionMenu(selected = section, onSelect = { section = it }, entry = menu, detail = detail)
            GlassPane(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onFocusChanged { inDetail = it.hasFocus }
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Left -> menu.requestFocus()
                                FocusDirection.Up, FocusDirection.Down, FocusDirection.Right -> cancelFocusChange()
                                else -> Unit
                            }
                        }
                    }
                    .focusRequester(detail)
                    .focusGroup(),
            ) {
                val links = SettingsLinks(opened = openedRow, onOpened = { openedRow = it })
                SectionDetail(section) {
                    when (section) {
                        SettingsSection.Account  -> AccountSection(ui, actions)
                        SettingsSection.Home     -> HomeSection(actions, links)
                        SettingsSection.Security -> SecuritySection(actions, links)
                        SettingsSection.About    -> AboutSection(ui, log)
                    }
                }
            }
        }
    }
}

internal enum class SettingsSection(@StringRes val title: Int, @StringRes val summary: Int, val icon: ImageVector) {
    Account(R.string.settings_section_account, R.string.settings_section_account_help, Icons.Outlined.Person),
    Home(R.string.settings_section_home, R.string.settings_section_home_help, Icons.Outlined.Home),
    Security(R.string.settings_section_security, R.string.settings_section_security_help, Icons.Outlined.Shield),
    About(R.string.settings_section_about, R.string.settings_section_about_help, Icons.Outlined.Info),
}

@Composable
private fun SectionMenu(
    selected: SettingsSection,
    onSelect: (SettingsSection) -> Unit,
    entry:    FocusRequester,
    detail:   FocusRequester,
) {
    val lens = remember { LiquidLens() }
    LaunchedEffect(selected) { lens.point(selected) }
    Column(Modifier.width(MENU_WIDTH)) {
        Text(
            text       = stringResource(R.string.settings_title),
            style      = MaterialTheme.typography.displaySmall,
            color      = Color.White,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier.padding(start = 10.dp, bottom = 18.dp),
        )
        GlassPane {
            LensColumn(
                lens      = lens,
                keepsMark = true,
                modifier  = Modifier
                    .padding(10.dp)
                    .focusProperties {
                        onEnter = { entry.requestFocus() }
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Right                   -> detail.requestFocus()
                                FocusDirection.Up, FocusDirection.Down -> cancelFocusChange()
                                else                                   -> Unit
                            }
                        }
                    },
            ) {
                SettingsSection.entries.forEach { section ->
                    SettingRow(
                        lens     = lens,
                        text     = RowText(stringResource(section.title), icon = section.icon),
                        onClick  = { detail.requestFocus() },
                        row      = section,
                        modifier = Modifier
                            .then(if (section == selected) Modifier.focusRequester(entry) else Modifier)
                            .onFocusChanged { if (it.isFocused) onSelect(section) },
                    )
                }
            }
        }
    }
}

/** Título del apartado y sus filas; al cambiar de apartado entran con un empujón corto. */
@Composable
private fun SectionDetail(section: SettingsSection, rows: @Composable ColumnScope.() -> Unit) {
    val enter = remember(section) { Animatable(0f) }
    LaunchedEffect(section) { enter.animateTo(1f, tween(DETAIL_ENTER_MS)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = enter.value
                translationX = (1f - enter.value) * DETAIL_SLIDE.toPx()
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 24.dp),
    ) {
        Text(
            text       = stringResource(section.title),
            style      = MaterialTheme.typography.headlineSmall,
            color      = Color.White,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier.padding(horizontal = 18.dp),
        )
        Text(
            text     = stringResource(section.summary),
            style    = MaterialTheme.typography.bodyMedium,
            color    = softColor(0f),
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
        )
        rows()
    }
}

@Composable
private fun AccountSection(ui: SettingsUiState, actions: SettingsActions) {
    val lens = remember { LiquidLens() }
    val server = ui.serverUrl?.substringAfter("://")?.trimEnd('/') ?: stringResource(R.string.settings_value_unknown)
    ui.activeProfileName?.let { AccountHeader(name = it, server = server) }
    LensColumn(lens) {
        if (ui.activeProfileName != null) {
            LinkRow(
                lens     = lens,
                text     = RowText(
                    label  = stringResource(R.string.settings_action_change_profile),
                    detail = stringResource(R.string.settings_profile_help),
                    icon   = Icons.Outlined.SwitchAccount,
                ),
                onClick  = actions.onChangeProfile,
            )
        }
        ConfirmRow(
            lens      = lens,
            text      = RowText(
                label  = stringResource(R.string.settings_action_logout),
                detail = stringResource(R.string.settings_logout_help, server),
                icon   = Icons.AutoMirrored.Filled.Logout,
            ),
            onConfirm = actions.onLogOut,
        )
        ConfirmRow(
            lens      = lens,
            text      = RowText(
                label  = stringResource(R.string.settings_action_change_server),
                detail = stringResource(R.string.settings_change_server_help),
                icon   = Icons.Outlined.LinkOff,
            ),
            onConfirm = actions.onForgetServer,
        )
    }
}

@Composable
private fun AccountHeader(name: String, server: String) {
    Row(
        modifier              = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(64.dp).background(avatarColorFor(name), CircleShape), contentAlignment = Alignment.Center) {
            Text(initialsOf(name), style = MaterialTheme.typography.titleLarge, color = Color.White)
        }
        Column {
            Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(server, style = MaterialTheme.typography.bodyMedium, color = softColor(0f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HomeSection(actions: SettingsActions, links: SettingsLinks) {
    val lens = remember { LiquidLens() }
    LensColumn(lens) {
        links.Row(
            lens    = lens,
            text    = RowText(
                label  = stringResource(R.string.settings_action_home_layout),
                detail = stringResource(R.string.settings_home_help),
                icon   = Icons.Outlined.ViewAgenda,
            ),
            onClick = { actions.onOpen(SettingsTarget.HomeLayout) },
        )
        links.Row(
            lens    = lens,
            text    = RowText(
                label  = stringResource(R.string.settings_action_reorder_channels),
                detail = stringResource(R.string.settings_channels_help),
                icon   = Icons.Filled.SwapVert,
            ),
            onClick = actions.onReorderChannels,
        )
    }
}

@Composable
private fun SecuritySection(actions: SettingsActions, links: SettingsLinks) {
    val lens = remember { LiquidLens() }
    LensColumn(lens) {
        links.Row(
            lens    = lens,
            text    = RowText(
                label  = stringResource(R.string.devices_screen_title),
                detail = stringResource(R.string.settings_devices_help),
                icon   = Icons.Outlined.Devices,
            ),
            onClick = { actions.onOpen(SettingsTarget.Devices) },
        )
        links.Row(
            lens    = lens,
            text    = RowText(
                label  = stringResource(R.string.trusted_screen_title),
                detail = stringResource(R.string.settings_trusted_short),
                icon   = Icons.Outlined.Shield,
            ),
            onClick = { actions.onOpen(SettingsTarget.TrustedServers) },
        )
    }
}

@Composable
private fun AboutSection(ui: SettingsUiState, log: CrashLogActions) {
    val lens = remember { LiquidLens() }
    Row(
        modifier              = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(painterResource(R.drawable.brand_wordmark), contentDescription = null, modifier = Modifier.height(40.dp))
        Spacer(Modifier.weight(1f))
        Text(
            text  = stringResource(R.string.settings_version, ui.appVersion),
            style = MaterialTheme.typography.bodyMedium,
            color = softColor(0f),
        )
    }
    LensColumn(lens) {
        LinkRow(
            lens    = lens,
            text    = RowText(
                label  = stringResource(R.string.settings_action_view_logs),
                detail = stringResource(R.string.settings_diagnostics_help),
                icon   = Icons.Outlined.BugReport,
            ),
            onClick = log.onView,
        )
        ConfirmRow(
            lens      = lens,
            text      = RowText(label = stringResource(R.string.settings_action_clear_logs), icon = Icons.Outlined.DeleteSweep),
            onConfirm = log.onClear,
        )
    }
}

/** Filas que llevan a otra pantalla y recuerdan cuál fue para volver a ella. */
@Immutable
private class SettingsLinks(private val opened: String?, val onOpened: (String?) -> Unit) {

    @Composable
    fun Row(lens: LiquidLens, text: RowText, onClick: () -> Unit) {
        val requester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            if (opened == text.label) {
                withFrameNanos { }
                runCatching { requester.requestFocus() }
                onOpened(null)
            }
        }
        LinkRow(
            lens     = lens,
            text     = text,
            onClick  = {
                onOpened(text.label)
                onClick()
            },
            modifier = Modifier.focusRequester(requester),
        )
    }
}

/** Lo que se lee en una fila de Ajustes. */
internal class RowText(val label: String, val detail: String? = null, val icon: ImageVector? = null)

/** Salidas de la pantalla de Ajustes hacia la navegación. */
@Immutable
class SettingsActions(
    val onLogOut:          () -> Unit,
    val onForgetServer:    () -> Unit,
    val onChangeProfile:   () -> Unit,
    val onReorderChannels: () -> Unit,
    /** Subpantallas de Ajustes (Inicio, servidores de confianza, dispositivos). */
    val onOpen:            (SettingsTarget) -> Unit,
)

internal class CrashLogActions(val onView: () -> Unit, val onClear: () -> Unit)

/** Subpantallas a las que se llega desde Ajustes. */
enum class SettingsTarget { HomeLayout, TrustedServers, Devices }

@Composable
private fun CrashLogDialog(log: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton    = { TvButton(label = stringResource(R.string.action_close), onClick = onDismiss) },
        title            = { Text(stringResource(R.string.settings_crash_dialog_title)) },
        text             = {
            Text(
                text       = log.ifBlank { stringResource(R.string.settings_crash_dialog_empty) },
                style      = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier   = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            )
        },
    )
}

private val MENU_WIDTH = 256.dp
private val DETAIL_SLIDE = 18.dp
private const val DETAIL_ENTER_MS = 220
