package io.github.lector81.suplus.core

import java.nio.ByteBuffer
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MotionTest {
    private val noise = Random(1)
    private fun room(gain: Double = 1.0, person: IntRange = IntRange.EMPTY) = IntArray(Motion.COLS * Motion.ROWS) { i ->
        val base = if (i % Motion.COLS in person) 40 else 60 + i % 7 * 15
        (base * gain).toInt().coerceIn(0, 255) + noise.nextInt(3)
    }

    private fun ready(level: Int = 1) = Motion(level).also { m -> repeat(Motion.WARM + 5) { assertFalse(m.feed(room())) } }

    @Test
    fun czlowiek() {
        for (level in 0..2) {
            val m = ready(level)
            assertFalse(m.feed(room(person = 4..8)))                             // jedna klatka to za malo
            assertTrue(m.feed(room(person = 5..9)))
        }
    }

    @Test
    fun spokojIEkspozycja() {
        val m = ready(2)
        repeat(200) { assertFalse(m.feed(room())) }
        repeat(20) { assertFalse(m.feed(room(gain = 1.0 + it * 0.02))) }
        repeat(20) { assertFalse(m.feed(room(gain = 0.7))) }
    }

    @Test
    fun poczatekICzulosc() {
        val m = Motion(2)
        repeat(Motion.WARM) { assertFalse(m.feed(room(person = it..it + 3))) }  // ekspozycja dopiero sie ustala
        fun one(level: Int) = ready(level).let { x -> x.feed(room(person = 6..6)); x.feed(room(person = 6..6)) }
        assertTrue(one(2))
        assertFalse(one(0))
    }

    @Test
    fun polaObrazu() {
        val stride = 40
        val y = ByteBuffer.allocate(stride * 24)
        for (r in 0 until 24) for (c in 0 until stride) y.put(r * stride + c, (if (c >= 32) 255 else if (c >= 16) 200 else 10).toByte())   // za obrazem smieci
        val cells = Motion.cells(y, 32, 24, stride)
        assertEquals(setOf(10), cells.filterIndexed { i, _ -> i % 16 < 8 }.toSet())
        assertEquals(setOf(200), cells.filterIndexed { i, _ -> i % 16 >= 8 }.toSet())
    }
}
