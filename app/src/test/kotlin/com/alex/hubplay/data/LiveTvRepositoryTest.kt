package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.ChannelDto
import com.alex.hubplay.data.api.dto.ChannelsResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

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

    private companion object {
        const val SERVER = "https://hub.example"
    }
}
