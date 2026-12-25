package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.HomeLayoutDto
import com.alex.hubplay.data.api.dto.HomeLayoutResponse
import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.alex.hubplay.data.api.dto.PreferenceValueDto
import com.alex.hubplay.data.api.dto.PreferencesResponse
import com.squareup.moshi.Moshi

/** `/me/preferences` en memoria: [stored] es lo que tiene el servidor. */
internal class FakePreferences(
    val stored: MutableMap<String, String> = mutableMapOf(),
    /** La lista larga de filas de antes (`/me/home/layout`). */
    layout:     List<HomeSectionDto> = emptyList(),
) {
    var fails = false

    val repository = HomeRowsRepository(
        fakeHubplayApi { name, args ->
            if (fails) error("network")
            when (name) {
                "getMyPreferences" -> PreferencesResponse(stored.toMap())
                "getHomeLayout"    -> HomeLayoutResponse(HomeLayoutDto(version = 1, sections = layout))
                "setMyPreference"  -> {
                    stored[args[0] as String] = (args[1] as PreferenceValueDto).value
                    Unit
                }
                else               -> error("no esperado: $name")
            }
        },
        Moshi.Builder().build(),
    )

    companion object {
        /** Solo estas filas encendidas, en este orden. */
        fun only(vararg ids: String): FakePreferences {
            val rows = ids.map { it to true } + HomeRowId.ALL.filterNot { it in ids }.map { it to false }
            val json = rows.joinToString(",", "[", "]") { (id, visible) -> """{"id":"$id","visible":$visible}""" }
            return FakePreferences(mutableMapOf("home.rows" to json))
        }
    }
}
