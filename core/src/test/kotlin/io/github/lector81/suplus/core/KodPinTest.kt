package io.github.lector81.suplus.core

import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class KodPinTest {
    @Test fun kod() {
        val a = Pins.make("0472")
        assertTrue(Pins.fits("0472", a))
        assertFalse(Pins.fits("0473", a) || Pins.fits("472", a) || Pins.fits("", a) || Pins.fits("0472", "") || Pins.fits("0472", "zz:aa"))
        assertNotEquals(a, Pins.make("0472"))
        assertFalse("0472" in a.substringAfter(':').take(4))
    }

    /** Atrapa serwera: [old] = najnowsza wersja protokolu, ktora zna; null w [code] = milczy. */
    private fun ask(code: Int?, old: Int = 0, password: String = "tajne", channel: Int = 77): Pair<Access, List<Packet>> {
        val srv = ServerSocket(0)
        val got = ArrayList<Packet>()
        thread(isDaemon = true) {
            while (!srv.isClosed) try {
                val c = srv.accept()
                val r = PacketReader()
                val buf = ByteArray(1000)
                while (true) {
                    val n = c.getInputStream().read(buf)
                    if (n < 0) break
                    r.feed(buf.copyOf(n)) { p ->
                        got += p
                        if (old in 1 until p.version) c.getOutputStream().write(encodePacket(old, 1, P.VERSION_ERROR, byteArrayOf(19, old.toByte())))
                        else if (code != null) c.getOutputStream().write(encodePacket(p.version, 1, P.GET_VALUE_RESULT, le(ByteArray(30)).apply { put(code.toByte()); putInt(channel) }.array()))
                    }
                }
            } catch (_: IOException) { }
        }
        val id = Identity("svr5.supla.org", "a@b.pl", "", ByteArray(16) { 1 }, ByteArray(16) { 2 }, "Test", "Suplus")
        val r = checkAccess({ val s = Socket("127.0.0.1", srv.localPort); object : Connection {
            override val input = s.getInputStream()
            override val output = s.getOutputStream()
            override fun close() = s.close()
        } }, id, 1234, password, channel, 700)
        srv.close()
        return r to got
    }

    @Test fun identyfikator() {
        val (ok, got) = ask(3)
        assertEquals(Access.OK, ok)
        val p = got.single()
        assertEquals(P.GET_VALUE_WITH_AUTH, p.callId)
        assertEquals(394, p.data.size)
        // TCS_ClientAuthorizationDetails, a na koncu numer kanalu
        assertEquals(listOf(1234, 77), listOf(le(p.data).getInt(0), le(p.data).getInt(390)))
        assertEquals("tajne", String(p.data, 4, 5))
        assertEquals(0, p.data[37])                                                  // pusty e-mail
        assertEquals(listOf<Byte>(2, 1), listOf(p.data[293], p.data[309]))           // klucz, potem GUID
        assertEquals("svr5", String(p.data, 325, 4))
        assertEquals(listOf(Access.OK, Access.BAD, Access.OTHER, Access.DISABLED, Access.NET), listOf(38, 5, 34, 9, 4).map { ask(it).first })
    }

    @Test fun starszySerwerICisza() {
        assertEquals(Access.OK to listOf(29, 23), ask(3, old = 23).let { (r, g) -> r to g.map { it.version } })
        assertEquals(Access.NET, ask(null).first)
        assertEquals(Access.BAD, ask(3, password = "").first)
        assertEquals(Access.NET, ask(3, channel = 0).first)
    }
}
