package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IdleControllerTest {

    private fun TestScope.controller() = IdleController(backgroundScope, now = { currentTime })

    private fun TestScope.minutes(count: Int) = advanceTimeBy(count * 60_000L + 1)

    @Test
    fun `sleeps after three minutes and wakes on any key`() = runTest {
        val idle = controller()

        minutes(2)
        assertThat(idle.state.value.isIdle).isFalse()
        minutes(1)
        assertThat(idle.state.value.isIdle).isTrue()

        idle.onInteraction()
        assertThat(idle.state.value.isIdle).isFalse()
    }

    @Test
    fun `with a channel preview it waits ten minutes`() = runTest {
        val idle = controller()
        idle.setPreviewing(true)

        minutes(9)
        assertThat(idle.state.value.isIdle).isFalse()
        minutes(1)
        assertThat(idle.state.value.isIdle).isTrue()

        // La vista previa se corta: sigue dormido hasta que se pulse algo.
        idle.setPreviewing(false)
        minutes(5)
        assertThat(idle.state.value.isIdle).isTrue()
    }

    @Test
    fun `never sleeps while suspended`() = runTest {
        val idle = controller()
        idle.setSuspended(true)

        minutes(60)

        assertThat(idle.state.value.isIdle).isFalse()
    }
}
