package com.alex.hubplay.ui.livetv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShownChannelsTest {

    @Test
    fun `se piden las filas a la vista y las de al lado, nunca la lista entera`() {
        assertThat(guideRows(first = 0, last = 5, size = 4216)).isEqualTo(0..19)
        assertThat(guideRows(first = 3000, last = 3005, size = 4216)).isEqualTo(2980..3019)
        assertThat(guideRows(first = 4210, last = 4215, size = 4216)).isEqualTo(4200..4215)
    }

    @Test
    fun `bajar una fila no cambia lo que se pide`() {
        assertThat(guideRows(10, 15, 4216)).isEqualTo(guideRows(11, 16, 4216))
    }

    @Test
    fun `con pocos canales no se pasa del final`() {
        assertThat(guideRows(0, 2, 3)).isEqualTo(0..2)
    }
}
