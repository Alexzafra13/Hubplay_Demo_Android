package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelGuideTest {

    private val asked = mutableListOf<List<String>>()
    private val loaded = mutableMapOf<String, List<EpgProgram>>()
    private var answer: suspend (List<String>) -> Map<String, List<EpgProgram>> = { ids ->
        ids.associateWith { listOf(program(it)) }
    }

    @Test
    fun `solo pide los canales que faltan, y los que no tienen guia vienen vacios`() = runTest {
        answer = { ids -> (ids - "sin").associateWith { listOf(program(it)) } }
        val guide = guide()

        guide.show(listOf("a", "sin", "a"))
        advanceUntilIdle()
        guide.show(listOf("sin", "b"))
        advanceUntilIdle()

        assertThat(asked).containsExactly(listOf("a", "sin"), listOf("b")).inOrder()
        assertThat(loaded.getValue("sin")).isEmpty()
        assertThat(loaded.getValue("a")).hasSize(1)
    }

    @Test
    fun `al pasar rapido no se acumulan peticiones y se acaba en lo que se ve`() = runTest {
        answer = { ids ->
            delay(500)
            ids.associateWith { emptyList() }
        }
        val guide = guide()

        repeat(50) { page ->
            guide.show(listOf("c$page"))
            advanceTimeBy(20)
        }
        advanceUntilIdle()

        assertThat(asked.size).isAtMost(4)
        assertThat(asked.last()).containsExactly("c49")
    }

    @Test
    fun `lo leido vale media hora`() = runTest {
        val guide = guide()
        guide.show(listOf("a"))
        advanceUntilIdle()

        advanceTimeBy(29 * MINUTE)
        guide.show(listOf("a"))
        advanceUntilIdle()
        assertThat(asked).hasSize(1)

        advanceTimeBy(2 * MINUTE)
        guide.show(listOf("a"))
        advanceUntilIdle()
        assertThat(asked).hasSize(2)
    }

    @Test
    fun `si falla no insiste sola, y al volver a pedirla si`() = runTest {
        answer = { error("caido") }
        val guide = guide()
        guide.show(listOf("a"))
        advanceUntilIdle()
        assertThat(asked).hasSize(1)
        assertThat(loaded).isEmpty()

        answer = { ids -> ids.associateWith { emptyList() } }
        guide.show(listOf("a"))
        advanceUntilIdle()
        assertThat(loaded.keys).containsExactly("a")
    }

    @Test
    fun `pide desde una hora antes de ahora`() = runTest {
        lateinit var window: Pair<Instant, Instant>
        ChannelGuide({ _, from, to -> emptyMap<String, List<EpgProgram>>().also { window = from to to } }, this, { START }) { }
            .show(listOf("a"))
        advanceUntilIdle()

        assertThat(window.first).isEqualTo(START.minusSeconds(3600))
        // La guia por horas ensena 6 h y lo leido vale media mas.
        assertThat(window.second).isAtLeast(START.plusSeconds(6 * 3600 + 1800))
    }

    private fun TestScope.guide() = ChannelGuide(
        fetch    = { ids, _, _ ->
            asked += ids
            answer(ids)
        },
        scope    = this,
        now      = { START.plusMillis(testScheduler.currentTime) },
        onLoaded = { loaded += it },
    )

    private fun program(id: String) = EpgProgram(
        id = id, title = id, description = "", category = "", startTime = START, endTime = START.plusSeconds(3600),
    )

    private companion object {
        const val MINUTE = 60_000L
        val START: Instant = Instant.parse("2026-12-23T20:00:00Z")
    }
}
