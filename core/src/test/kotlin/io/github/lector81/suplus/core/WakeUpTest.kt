package io.github.lector81.suplus.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeUpTest {
    private fun ch(id: Int, on: Int, func: Int = 1010, online: Boolean = true) = SuplaChannel(id, func, online, value = on.toLong())

    @Test
    fun ruch() {
        val w = WakeUp()
        fun feed(vararg c: SuplaChannel, chosen: Set<Int> = setOf(1), inverted: Set<Int> = emptySet()) = w.feed(c.toList(), inverted, chosen)
        assertFalse(feed(ch(1, 1)))                                              // stan po polaczeniu to nie ruch
        assertFalse(feed(ch(1, 0)))
        assertTrue(feed(ch(1, 1)))
        assertFalse(feed(ch(1, 1)))                                              // trwa: nie rozjasnia bez konca
        feed(ch(1, 0))
        assertFalse(feed(ch(1, 0, online = false)))
        assertTrue(feed(ch(1, 1)))
        feed(ch(1, 0), ch(2, 0))
        assertFalse(feed(ch(1, 0), ch(2, 1)))                                    // niewybrany
        assertFalse(feed(ch(1, 1), chosen = emptySet()))
        assertFalse(feed(ch(1, 1)))                                              // wybrany na nowo
    }

    @Test
    fun otwarcieIOdwrocony() {
        val w = WakeUp()
        val chosen = setOf(1, 2)
        assertFalse(w.feed(listOf(ch(1, 1, func = 100), ch(2, 1)), setOf(2), chosen))
        assertTrue(w.feed(listOf(ch(1, 0, func = 100), ch(2, 1)), setOf(2), chosen))   // drzwi otwarte
        assertTrue(w.feed(listOf(ch(1, 0, func = 100), ch(2, 0)), setOf(2), chosen))   // czujnik odwrocony
    }

    @Test
    fun ruchTrwa() {
        val w = WakeUp()
        fun moving(vararg c: SuplaChannel, chosen: Set<Int> = setOf(1)): Boolean { w.feed(c.toList(), emptySet(), chosen); return w.moving }
        assertTrue(moving(ch(1, 1)))
        assertFalse(moving(ch(1, 0)))
        assertFalse(moving(ch(1, 1, online = false)))
        assertFalse(moving(ch(1, 1), chosen = emptySet()))
        assertFalse(moving(ch(1, 0, func = 100)))                                // otwarte drzwi
    }

    @Test
    fun rodzaje() = assertEquals(listOf(100, 1000, 1010), listOf(20, 40, 100, 140, 310, 500, 1000, 1010).filter { canWake(it) })
}
