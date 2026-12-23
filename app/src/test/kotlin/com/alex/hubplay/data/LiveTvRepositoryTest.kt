package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.BulkScheduleRequest
import com.alex.hubplay.data.api.dto.BulkScheduleResponse
import com.alex.hubplay.data.api.dto.ChannelDto
import com.alex.hubplay.data.api.dto.ChannelsResponse
import com.alex.hubplay.data.api.dto.EPGProgramDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

class LiveTvRepositoryTest {

    private val asked = mutableListOf<String>()
    private val api = fakeHubplayApi { name, args ->
        asked += name + args.filterIsInstance<Any>().filter { it is String || it is Boolean }
        ChannelsResponse(
            data = listOf(
                ChannelDto(id = "pluto-1", name = "NCIS", number = 1, libraryId = "pluto"),
                ChannelDto(id = "tdt-1", name = "La 1", number = 2, libraryId = "tdt"),
                ChannelDto(id = "tdt-2", name = "La 2", number = 3, libraryId = "tdt", isActive = false),
            ),
        )
    }
    private val repository = LiveTvRepository(api, HubTvRepository(FakeHubTvApi()) { SERVER }) { SERVER }

    @Test
    fun `los canales llegan en el orden del servidor, que mezcla las listas`() = runTest {
        assertThat(repository.fetchAllChannels().map { it.id }).containsExactly("pluto-1", "tdt-1").inOrder()
        assertThat(asked).containsExactly("listAllChannels[false]")
    }

    @Test
    fun `ordenar todas las listas pide tambien los ocultos y los caidos`() = runTest {
        assertThat(repository.fetchChannelsForPersonalisation(LiveTvRepository.ALL_LISTS)).hasSize(3)
        repository.fetchChannelsForPersonalisation("tdt")
        assertThat(asked).containsExactly("listAllChannels[true]", "listChannels[tdt, false, true]").inOrder()
    }

    @Test
    fun `la guia se pide con horas exactas y empieza antes de ahora`() = runTest {
        lateinit var request: BulkScheduleRequest
        val api = fakeHubplayApi { _, args ->
            request = args.first() as BulkScheduleRequest
            BulkScheduleResponse(
                data = mapOf(
                    "la1" to listOf(
                        EPGProgramDto(id = "b", title = "Cine", startTime = "2026-12-23T21:00:00Z", endTime = "2026-12-23T23:00:00Z"),
                        EPGProgramDto(id = "a", title = "Noticias", startTime = "2026-12-23T20:00:00Z", endTime = "2026-12-23T21:00:00Z"),
                    ),
                ),
            )
        }
        val hubTv = HubTvRepository(FakeHubTvApi(guide = mapOf("cine" to emptyList()))) { SERVER }
        val from = Instant.parse("2026-12-23T19:40:00Z")

        val guide = LiveTvRepository(api, hubTv) { SERVER }
            .fetchGuide(listOf("hubtv:cine", "la1"), from, from.plusSeconds(3600))

        assertThat(guide.getValue("la1").map { it.title }).containsExactly("Noticias", "Cine").inOrder()
        assertThat(guide.keys).containsExactly("hubtv:cine", "la1")
        assertThat(request.channels).containsExactly("la1")
        // Con "-1" el servidor entendia "dentro de una hora".
        assertThat(request.from).isEqualTo("2026-12-23T19:40:00Z")
        assertThat(request.to).isEqualTo("2026-12-23T20:40:00Z")
    }

    private companion object {
        const val SERVER = "https://hub.example"
    }
}
