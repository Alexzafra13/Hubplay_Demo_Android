package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class SavedThenFreshTest {

    private fun answers(value: String): () -> String = { value }
    private val fails: () -> String = { throw IOException("sin red") }

    @Test
    fun `saved first, then what the server says now`() = runTest {
        assertThat(savedThenFresh(answers("ayer"), answers("hoy")) { this() }.toList())
            .containsExactly("ayer", "hoy").inOrder()
    }

    @Test
    fun `nothing new is not repainted`() = runTest {
        assertThat(savedThenFresh(answers("igual"), answers("igual")) { this() }.toList()).containsExactly("igual")
    }

    @Test
    fun `without anything saved it is just the server`() = runTest {
        assertThat(savedThenFresh(fails, answers("hoy")) { this() }.toList()).containsExactly("hoy")
        assertThat(savedThenFresh(null, answers("hoy")) { this() }.toList()).containsExactly("hoy")
    }

    @Test
    fun `a dead server fails after giving what was saved`() = runTest {
        var error: Throwable? = null
        val seen = savedThenFresh(answers("ayer"), fails) { this() }.catch { error = it }.toList()
        assertThat(seen).containsExactly("ayer")
        assertThat(error).isInstanceOf(IOException::class.java)
    }
}
