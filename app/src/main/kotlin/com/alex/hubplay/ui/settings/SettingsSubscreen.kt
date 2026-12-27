package com.alex.hubplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alex.hubplay.ui.components.AuroraBackground
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.GlassPane
import com.alex.hubplay.ui.components.LensColumn
import com.alex.hubplay.ui.components.LiquidLens

/** Armazón de las subpantallas de Ajustes: flecha, título y una hoja de cristal. */
@Composable
internal fun SettingsSubscreen(title: String, help: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AuroraBackground {
        Column(
            modifier            = Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                BackPill(onBack = onBack)
                Column {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(help, style = MaterialTheme.typography.bodySmall, color = softColor(0f), modifier = Modifier.widthIn(max = 680.dp))
                }
            }
            GlassPane(Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp), content = content)
            }
        }
    }
}

/** Lista de una subpantalla; [grabsFocus] pone el mando en su primera fila al aparecer. */
@Composable
internal fun SettingsList(grabsFocus: Boolean = false, rows: @Composable ColumnScope.(LiquidLens) -> Unit) {
    val lens = remember { LiquidLens() }
    val list = remember { FocusRequester() }
    if (grabsFocus) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { list.requestFocus() }
        }
    }
    LensColumn(lens, Modifier.focusRequester(list)) { rows(lens) }
}

/** Lo que se enseña en lugar de la lista: cargando, un error o que no hay nada. */
@Composable
internal fun SettingsNotice(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content             = content,
        )
    }
}
