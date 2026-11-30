package com.alex.hubplay.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * Rails opcionales de Inicio que cada perfil ha activado (A continuación,
 * Tendencias, Porque viste…, Recomendados, Colecciones, Canales favoritos).
 *
 * Se guardan en la tele, por servidor y perfil: el layout del servidor
 * (`/me/home/layout`) no conoce estos rails. Por defecto no hay ninguno
 * activado y Inicio queda en Continuar viendo, lo último de cada
 * biblioteca y los canales en directo.
 */
class HomeRailsStore(
    private val context: Context,
    private val auth:    StateFlow<AuthState>,
) {

    private val Context.dataStore by preferencesDataStore(name = DATASTORE_NAME)

    /** Activados para el perfil activo; cambia al cambiar de perfil. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val enabled: Flow<Set<HomeRailType>> = auth
        .map { profileKey(it) }
        .distinctUntilChanged()
        .flatMapLatest { key ->
            context.dataStore.data.map { prefs -> parse(prefs[stringSetPreferencesKey(key)]) }
        }
        .distinctUntilChanged()

    suspend fun setEnabled(type: HomeRailType, enabled: Boolean) {
        val key = stringSetPreferencesKey(profileKey(auth.value))
        context.dataStore.edit { prefs ->
            val current = prefs[key].orEmpty()
            prefs[key] = if (enabled) current + type.name else current - type.name
        }
    }

    private fun parse(names: Set<String>?): Set<HomeRailType> =
        names.orEmpty().mapNotNullTo(mutableSetOf()) { name ->
            HomeRailType.entries.firstOrNull { it.name == name }
        }

    private companion object {
        const val DATASTORE_NAME = "hubplay_home_rails"

        fun profileKey(state: AuthState): String =
            "${state.serverUrl?.trimEnd('/').orEmpty()}|${state.activeProfileId ?: "main"}"
    }
}
