package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.HubTvChannelDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Los canales de HubPlay TV con la forma de los IPTV. */
class HubTvRepositoryTest {

    private val from = Instant.parse("2026-12-22T20:00:00Z")

    @Test
    fun `channels come out as live channels numbered 0-n`() = runTest {
        val api = FakeHubTvApi(channels = listOf(HubTvChannelDto(id = "a", name = "HubPlay Cine", number = 1)))

        val channel = HubTvRepository(api) { SERVER }.channels().single()

        assertThat(channel.id).isEqualTo("hubtv:a")
        assertThat(channel.isHubTv).isTrue()
        assertThat(channel.numberLabel).isEqualTo("0-1")
    }

    @Test
    fun `a server without HubPlay TV just has no such channels`() = runTest {
        assertThat(HubTvRepository(FakeHubTvApi(channels = null)) { SERVER }.channels()).isEmpty()
    }

    @Test
    fun `guide names the gap after what follows, and a failing channel does not sink the rest`() = runTest {
        val api = FakeHubTvApi(
            guide = mapOf(
                "a" to listOf(
                    gap("2026-12-22T21:40:00+01:00", "2026-12-22T22:00:00+01:00"),
                    movie("m1", "2026-12-22T22:00:00+01:00", "2026-12-23T00:00:00+01:00"),
                ),
            ),
        )

        val schedule = HubTvRepository(api) { SERVER }.schedule(listOf("hubtv:a", "hubtv:b"), from, from.plusSeconds(3600))

        val (hole, film) = schedule.getValue("hubtv:a")
        assertThat(hole.title).isEqualTo("Continuidad")
        assertThat(hole.description).isEqualTo("Película m1")
        // La hora del servidor llega con su desfase.
        assertThat(film.startTime).isEqualTo(Instant.parse("2026-12-22T21:00:00Z"))
        assertThat(film.iconUrl).isEqualTo("$SERVER/api/v1/images/p-m1?w=400")
        assertThat(film.backdropUrl).isEqualTo("$SERVER/api/v1/images/b-m1?w=1280")
        assertThat(schedule.getValue("hubtv:b")).isEmpty()
    }

    @Test
    fun `only YouTube premieres, and none if the server fails`() = runTest {
        val api = FakeHubTvApi(premieres = listOf(premiere("Uno"), premiere("Dos", site = "Vimeo")))

        val film = HubTvRepository(api) { SERVER }.premieres("hubtv:a", "es").single()

        assertThat(film.trailerKey).isEqualTo("key-Uno")
        assertThat(film.releaseDate).isEqualTo(LocalDate.of(2026, 12, 25))
        assertThat(HubTvRepository(FakeHubTvApi(premieres = null)) { SERVER }.premieres("hubtv:a", "es")).isEmpty()
    }

    private companion object {
        const val SERVER = "http://hub:8096"
    }
}
