package io.github.lector81.suplus.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoriaTest {
    private fun token(url: String) = "Abc123." + Base64.getEncoder().encodeToString(url.toByteArray())

    @Test
    fun dostepTylkoSzyfrowany() {
        assertEquals("https://svr5.supla.org", CloudToken.of(token("https://svr5.supla.org"), 300)?.url)
        assertEquals("https://moja.pl:8443", CloudToken.of(token("https://moja.pl:8443/"), 300)?.url)
        assertNull(CloudToken.of(token("http://svr5.supla.org"), 300))
        assertNull(CloudToken.of("bezadresu", 300))
        assertEquals(false, "Abc123" in CloudToken.of(token("https://a.pl"), 1).toString())
    }

    @Test
    fun odpowiedzSerwera() {
        val sent = ArrayList<ByteArray>()
        val s = SuplaSession(29) { sent += it }
        s.askToken()
        val t = token("https://svr5.supla.org").toByteArray() + 0
        fun answer(ok: Int, b: ByteArray) = s.receive(encodePacket(29, 1, P.OAUTH_RESULT, ByteBuffer.allocate(9 + b.size).order(ByteOrder.LITTLE_ENDIAN).put(ok.toByte()).putInt(600).putInt(b.size).put(b).array()))
        answer(1, t)
        answer(0, ByteArray(0))
        assertEquals(1, sent.size)                           // po odpowiedzi klient o nic wiecej nie prosi
        assertEquals("https://svr5.supla.org" to 600, s.tokens.removeFirst()!!.let { it.url to it.seconds })
        assertNull(s.tokens.removeFirst())
    }

    @Test
    fun zuzycieZOkresu() {
        val from = 1_000_000L
        assertEquals(Span(3.0), spanOf(from, Log(from + 300, 10.0), Log(from + 80_000, 13.0)))
        assertEquals(Span(3.0, from + 50_000), spanOf(from, Log(from + 50_000, 10.0), Log(from + 80_000, 13.0)))   // historia zaczyna sie pozniej
        assertEquals(Span(null), spanOf(from, Log(from + 300, 10.0), Log(from + 80_000, 2.0)))                      // licznik wyzerowany
        assertEquals(Span(null), spanOf(from, null, Log(from - 5, 2.0)))                                            // milczy od dawna
    }

    @Test
    fun kafelekZOkresem() {
        val c = listOf(SuplaChannel(1, 330, true, value = 12_500, units = Units("", "m³", null)), SuplaChannel(2, 130, true, meterId = 3), SuplaChannel(3, 310, true, value = 500L shl 8))
        val (water, socket, meter) = viewsOf(c, emptySet())
        assertEquals("0,250 m³" to "24 h", withPeriod(water, Period.DAY, Span(0.25)).let { it.state to it.span })
        assertEquals("--", withPeriod(water, Period.DAY, null).state)                                               // stan calkowity nie moze udawac zuzycia
        assertEquals("1,20 kWh / 7 dni", withPeriod(socket, Period.WEEK, Span(1.2)).counter)
        assertEquals(meter, withPeriod(meter, Period.TOTAL, null))
        assertEquals(3, socket.meterRef?.id)
    }

    @Test
    fun przekaznikJakoCzujnik() {
        val c = listOf(SuplaChannel(1, 130, true, value = 1), SuplaChannel(2, 130, true), SuplaChannel(3, 20, true))
        val v = viewsOf(c, setOf(2), emptyMap(), setOf(1, 2, 3))
        assertEquals(listOf(Kind.READONLY, Kind.READONLY, Kind.GATE), v.map { it.kind })                            // bramy nie da sie tak ukryc
        assertEquals(listOf("Aktywny", "Aktywny"), v.take(2).map { it.state })
        assertEquals(Tab.SENSORS to Section.SENSOR, tabOf(v[0]) to sectionOf(v[0], false))
    }
}
