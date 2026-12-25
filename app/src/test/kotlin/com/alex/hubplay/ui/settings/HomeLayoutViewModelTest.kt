package com.alex.hubplay.ui.settings

import com.alex.hubplay.data.FakePreferences
import com.alex.hubplay.data.HomeRow
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.OnlineList
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Ajustes → Inicio: mostrar, ocultar y mover filas. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeLayoutViewModelTest {

    private val prefs = FakePreferences()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `hiding and moving a row is saved for the web too`() {
        val vm = HomeLayoutViewModel(prefs.repository) { emptyList() }

        vm.toggle(HomeRowId.LIVE)
        vm.move(HomeRowId.LIVE, 1)

        assertThat(vm.ui.value.rows.take(3))
            .containsExactly(HomeRow(HomeRowId.CONTINUE), HomeRow(HomeRowId.RECENT), HomeRow(HomeRowId.LIVE, false)).inOrder()
        assertThat(prefs.stored["home.rows"]).contains("""{"id":"recent","visible":true},{"id":"live","visible":false}""")
    }

    @Test
    fun `the first row cannot go up`() {
        val vm = HomeLayoutViewModel(prefs.repository) { emptyList() }

        vm.move(HomeRowId.CONTINUE, -1)

        assertThat(vm.ui.value.rows.first().id).isEqualTo(HomeRowId.CONTINUE)
        assertThat(prefs.stored).isEmpty()
    }

    @Test
    fun `if saving fails the rows go back to what the server has`() {
        val vm = HomeLayoutViewModel(prefs.repository) { emptyList() }
        val before = vm.ui.value.rows
        prefs.fails = true

        vm.toggle(HomeRowId.LIVE)

        assertThat(vm.ui.value.rows).isEqualTo(before)
        assertThat(vm.ui.value.error).isNotNull()
    }

    @Test
    fun `add-on lists are rows too, and what has nothing to show says so`() {
        val watchlist =
            OnlineList("trakt", "Trakt", "movie", "watchlist", "Mi lista", paged = true, defaultHidden = false)
        val vm = HomeLayoutViewModel(prefs.repository) { listOf(watchlist) }

        val ui = vm.ui.value
        assertThat(ui.rows.last()).isEqualTo(HomeRow("list:trakt/movie/watchlist", visible = false))
        assertThat(ui.listOf(ui.rows.last())).isEqualTo(watchlist)
        // Sin clave de TMDb no hay ni cine ni plataformas.
        assertThat(ui.rows.filter { ui.isEmpty(it) }.map { it.id }).containsExactly(HomeRowId.CINEMA, HomeRowId.PLATFORMS)
    }
}
