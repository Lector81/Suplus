package io.github.lector81.suplus.core

import org.junit.Test
import kotlin.test.assertEquals

class MikrofonTest {
    @Test
    fun sila() {
        assertEquals(-100.0, loudness(ShortArray(100), 100))
        assertEquals(-6.0, loudness(ShortArray(100) { if (it % 2 == 0) 16384 else -16384 }, 100), 0.1)
        assertEquals(-100.0, loudness(ShortArray(100), 0))
        val s = shortArrayOf(100, -20000, 20000)
        amplify(s, 3, 2)
        assertEquals(listOf<Short>(400, -32768, 32767), s.toList())
        amplify(s, 3, 0)
        assertEquals(400, s[0])
    }

    @Test
    fun podglad() {
        var m = Mic().next(-65.0)
        assertEquals(Hearing.SILENT, m.hearing)
        m = m.next(-45.0)
        assertEquals(Hearing.QUIET, m.hearing)
        m = m.next(-20.0)
        assertEquals(Hearing.GOOD, m.hearing)
        assertEquals(-23.0, m.next(-65.0).db)                                                 // opada powoli
        repeat(30) { m = m.next(-100.0) }
        assertEquals(Hearing.DEAD, m.hearing)
        assertEquals(Hearing.SILENT, m.next(-65.0).hearing)
        assertEquals(listOf(0f, 0.5f, 1f), listOf(-100.0, -40.0, 0.0).map { Mic.part(it) })
    }
}
