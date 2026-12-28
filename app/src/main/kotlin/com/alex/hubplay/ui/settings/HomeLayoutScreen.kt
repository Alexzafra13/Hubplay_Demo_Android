package com.alex.hubplay.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.HomeRailType
import com.alex.hubplay.data.OPTIONAL_HOME_RAILS
import com.alex.hubplay.data.homeRailTitle
import com.alex.hubplay.ui.components.TvButton

/**
 * Ajustes → Inicio: qué filas salen. Arriba las principales (se guardan en el
 * servidor); debajo las opcionales, apagadas por defecto (se guardan en esta
 * tele, por perfil). El orden de Inicio es fijo. Las que esta versión no sabe
 * pintar se listan igualmente con su nombre técnico.
 */
@Composable
fun HomeLayoutScreen(viewModel: HomeLayoutViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsState()
    SettingsSubscreen(stringResource(R.string.home_layout_title), stringResource(R.string.home_layout_help), onBack) {
        ui.error?.let { error ->
            SettingsNotice {
                Text(error, color = MaterialTheme.colorScheme.error)
                TvButton(label = stringResource(R.string.action_dismiss), onClick = viewModel::clearError)
            }
        }
        when {
            ui.sections.isNotEmpty() -> RailLists(ui, viewModel)
            ui.isLoading             -> SettingsNotice { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            else                     -> SettingsNotice {
                TvButton(label = stringResource(R.string.action_retry), onClick = viewModel::load)
            }
        }
    }
}

@Composable
private fun RailLists(ui: HomeLayoutUiState, viewModel: HomeLayoutViewModel) {
    GroupTitle(stringResource(R.string.home_layout_group_main))
    SettingsList(grabsFocus = true) { lens ->
        ui.mainSections.forEach { section ->
            key(section.id) {
                val title = HomeRailType.from(section.type)?.let { homeRailTitle(it, section.libraryName) } ?: section.type
                SwitchRow(lens, RowText(title), section.visible, onToggle = { viewModel.toggleVisible(section.id) }, row = section.id)
            }
        }
    }
    GroupTitle(stringResource(R.string.home_layout_group_optional), stringResource(R.string.home_layout_group_optional_help))
    SettingsList { lens ->
        OPTIONAL_HOME_RAILS.forEach { type ->
            SwitchRow(
                lens     = lens,
                text     = RowText(homeRailTitle(type, null)),
                checked  = type in ui.optionalEnabled,
                onToggle = { viewModel.toggleOptional(type) },
                row      = type,
            )
        }
    }
}

@Composable
private fun GroupTitle(title: String, help: String? = null) {
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
        help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = softColor(0f)) }
    }
}
