package com.alex.hubplay.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.alex.hubplay.data.HomeRailContent

/**
 * El foco dentro de los rails de Inicio. Va por id de rail y no por posición:
 * si Continuar viendo aparece arriba con la pantalla abierta, el foco sigue
 * en el rail en el que estaba.
 */
@Stable
internal class HomeRailsState(restored: HomeFocusSnapshot) {

    /** El rail con foco, o el último que lo tuvo. */
    var activeRailId: String? by mutableStateOf(restored.railId)
        private set

    /** ¿Está el foco en los rails? (no en el menú ni en un aviso). No se observa. */
    var hasFocus = false

    /** Los rails se están moviendo: el fondo espera a que paren. */
    var isMoving by mutableStateOf(false)

    private val itemIdByRail = mutableStateMapOf<String, String>().apply { putAll(restored.itemIdByRail) }
    private val requesters   = mutableMapOf<String, FocusRequester>()

    fun requester(railId: String): FocusRequester = requesters.getOrPut(railId) { FocusRequester() }

    fun lastItemId(railId: String): String? = itemIdByRail[railId]

    fun onItemFocused(railId: String, itemId: String) {
        activeRailId = railId
        itemIdByRail[railId] = itemId
    }

    /** El rail en el que hay que entrar: el último con foco o, si ya no está, el primero. */
    fun entry(rails: List<HomeRailContent>): FocusRequester? {
        val rail = rails.firstOrNull { it.config.id == activeRailId } ?: rails.firstOrNull()
        return rail?.let { requester(it.config.id) }
    }

    fun requestFocus(rails: List<HomeRailContent>) {
        // Falla si el rail aún no está colocado; el foco se queda donde esté.
        runCatching { entry(rails)?.requestFocus() }
    }

    fun snapshot() = HomeFocusSnapshot(activeRailId, itemIdByRail.toMap())
}
