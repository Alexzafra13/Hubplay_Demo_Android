package com.alex.hubplay.ui.settings

import com.alex.hubplay.data.api.dto.HomeLayoutDto
import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutUiStateTest {

    @Test
    fun `solo lista los rails que la tele pinta, en su orden`() {
        val types = listOf("live_now", "online_rail", "trending", "latest_in_library", "next_up", "continue_watching")
        val ui = HomeLayoutUiState(sections = types.map { HomeSectionDto(id = it, type = it) })

        assertEquals(listOf("continue_watching", "latest_in_library", "live_now"), ui.mainSections.map { it.type })
    }

    @Test
    fun `al guardar, una lista online de la web conserva cual es`() {
        val adapter = Moshi.Builder().build().adapter(HomeLayoutDto::class.java)
        val fromServer = """{"version":1,"sections":[{"id":"o1","type":"online_rail","visible":true,"key":"trending"}]}"""

        assertEquals(fromServer, adapter.toJson(adapter.fromJson(fromServer)))
    }
}
