package io.github.lector81.suplus.core

import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PrzekazTest {
    @Test
    fun kod() {
        val c = ShareCode.make("192.168.1.77", 42)!!
        assertEquals("003 330 042", ShareCode.pretty(c))
        assertEquals("192.168.1.77" to 42, ShareCode.read("003 330 042", "192.168.1.20"))
        assertEquals("10.0.255.254" to 9999, ShareCode.read(ShareCode.make("10.0.255.254", 9999)!!, "10.0.3.4"))
        assertNull(ShareCode.read("999999999", "192.168.1.20"))
        assertNull(ShareCode.read("12345", "192.168.1.20"))
        assertNull(ShareCode.make("fe80::1", 1))
    }

    @Test
    fun przekazanie() {
        val end = LinkedBlockingQueue<Boolean>()
        val s = ShareServer("{\"układ\":\"żółty\"}", 0, 7) { end.add(it) }
        assertEquals("Kod się nie zgadza. Sprawdź go na drugim urządzeniu.", assertFailsWith<IOException> { fetchShared("127.0.0.1", 8, s.port) }.message)
        assertEquals("{\"układ\":\"żółty\"}", fetchShared("127.0.0.1", 7, s.port))
        assertEquals(true, end.poll(5, TimeUnit.SECONDS))
        assertFailsWith<IOException> { fetchShared("127.0.0.1", 7, s.port) }                                        // jeden odbiorca i koniec
    }

    @Test
    fun zgadywanie() {
        val end = LinkedBlockingQueue<Boolean>()
        val s = ShareServer("x", 0, 7) { end.add(it) }
        repeat(5) { assertFailsWith<IOException> { fetchShared("127.0.0.1", 100 + it, s.port) } }
        assertEquals(false, end.poll(5, TimeUnit.SECONDS))
        assertFailsWith<IOException> { fetchShared("127.0.0.1", 7, s.port) }
    }
}
