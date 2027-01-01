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
        assertEquals("1,20 kWh / ten mies.", withPeriod(socket, Period.THIS_MONTH, Span(1.2)).counter)
        val zone = java.time.ZoneId.of("Europe/Warsaw")
        val at = { s: String -> java.time.LocalDateTime.parse(s).atZone(zone).toEpochSecond() }
        assertEquals(at("2027-01-01T00:00:00"), Period.THIS_MONTH.start(at("2027-01-31T23:59:00"), zone))
        assertEquals(at("2026-10-01T00:00:00"), Period.THIS_MONTH.start(at("2026-10-28T12:00:00"), zone))          // po zmianie czasu
        assertEquals(at("2027-01-01T00:00:00"), Period.THIS_MONTH.start(at("2027-01-01T00:00:00"), zone))
        assertEquals(at("2027-01-30T12:00:00"), Period.DAY.start(at("2027-01-31T12:00:00"), zone))
        assertEquals(3, socket.meterRef?.id)
    }

    @Test
    fun wykres() {
        val zone = java.time.ZoneId.of("Europe/Warsaw")
        val now = java.time.LocalDateTime.of(2026, 12, 21, 18, 42).atZone(zone).toEpochSecond()
        val day = chartEdges(Range.DAY, true, now, zone)
        assertEquals(listOf(25, 8, 31, 91, 13), Range.entries.map { chartEdges(it, true, now, zone).size })
        assertEquals(true, day[23] <= now && now < day[24] && day[23] % 3600 == 0L)
        assertEquals(listOf(145, 169, 181, 181, 366), Range.entries.map { p -> chartEdges(p, false, now, zone).also { assertEquals(true, now < it.last() && now >= it[it.size - 2]) }.size })
        // zmiana czasu: doba ma 25 godzin, ale nadal jest jednym slupkiem
        val autumn = java.time.LocalDateTime.of(2026, 10, 26, 12, 0).atZone(zone).toEpochSecond()
        assertEquals(25 * 3600L, chartEdges(Range.WEEK, true, autumn, zone).let { it[6] - it[5] })
        // zuzycie jak w aplikacji Supla: do godziny pozniejszego zapisu, a dluzsza przerwa rowno co 10 minut
        fun m(vararg x: Long) = x.map { it * 60 }
        fun u(vararg s: Pair<Long, Double>) = usePerSlot(s.map { Sample(it.first * 60, it.second) }, m(0, 60, 120, 180))
        assertEquals(listOf(1.0, 2.0, null), u(50L to 5.0, 59L to 6.0, 69L to 8.0))
        assertEquals(listOf(null, 3.0, null), u(55L to 5.0, 60L to 8.0))
        assertEquals(listOf(1.0, 3.0, null), u(40L to 5.0, 80L to 9.0))
        assertEquals(listOf(2.0, 2.0, null), u(35L to 5.0, 75L to 9.0))
        assertEquals(listOf(1.0, null, 2.0), u(10L to 5.0, 20L to 6.0, 100L to 0.0, 120L to 1.0, 130L to 2.0))
        // rok: z samych granic
        val marks = listOf(Sample(-5, 1.0), Sample(90, 4.0), Sample(90, 4.0), Sample(290, 2.0), Sample(390, 7.0))
        val e = listOf(0L, 100L, 200L, 300L, 400L)
        assertEquals(listOf(3.0, null, null, 5.0), usePerMark(marks, e) { it.value })
        // strzalka wstecz: pelne okresy z kalendarza
        val day0 = java.time.LocalDate.of(2026, 12, 29)
        assertEquals(listOf("wczoraj", "21–27.12.2026", "listopad 2026", "lip–wrz 2026", "2025"), Range.entries.map { rangeText(it, 1, day0) })
        assertEquals(listOf("nd 27.12.2026", "30.11–6.12.2026", "ostatnie 90 dni"), listOf(rangeText(Range.DAY, 2, day0), rangeText(Range.WEEK, 4, day0), rangeText(Range.QUARTER, 0, day0)))
        val noon = day0.atTime(12, 0).atZone(zone).toEpochSecond()
        assertEquals(listOf(25, 8, 31, 93, 13), Range.entries.map { chartEdges(it, true, noon, zone, 1).size })
        for (r in Range.entries) for (bars in listOf(true, false)) chartDays(r, 1, day0).let { (a, b) ->
            val l = chartEdges(r, bars, noon, zone, 1)
            assertEquals(a.atStartOfDay(zone).toEpochSecond() to b.atStartOfDay(zone).toEpochSecond(), l.first() to l.last())
            assertEquals(l.sorted().distinct(), l)
        }
        // linia: pojedynczy brak nie przerywa, dluzszy tak
        assertEquals(listOf(1.0, 2.0, 3.0, null), avgPerSlot(listOf(Sample(10, 1.0), Sample(250, 2.0), Sample(260, 4.0)), e) { it.value })
        assertEquals(listOf(1.0, null, null, 4.0), avgPerSlot(listOf(Sample(10, 1.0), Sample(350, 4.0)), e) { it.value })
        assertEquals(listOf(0.0, 0.5, 1.0, 1.5, 2.0), chartTicks(0.3, 1.9, true))
        assertEquals(listOf(-2.0, -1.0, 0.0, 1.0), chartTicks(-1.8, 0.7, true))                     // energia oddana
        assertEquals("18 19 20 21 22", chartTicks(18.2, 21.6, false).joinToString(" ") { tickText(it, 1.0) })
        assertEquals(listOf("0,5", "0,25", "-10"), listOf(tickText(0.5, 0.5), tickText(0.25, 0.25), tickText(-10.0, 5.0)))
        for ((a, b) in listOf(0.0 to 0.0, -3.0 to -3.0, 0.0 to 123456.0)) assertEquals(true, chartTicks(a, b, a == 0.0).let { it.size in 2..7 && it.first() <= a && it.last() >= b })
        val l = java.time.LocalDateTime.of(2026, 12, 21, 18, 42)
        assertEquals(listOf("dziś 18:00–19:00", "wczoraj 19:00–20:00"), listOf(23, 0).map { slotText(day[it], day[it + 1], Range.DAY, true, l, zone) })
        val c = viewsOf(listOf(SuplaChannel(1, 420, true, thermoId = 2), SuplaChannel(2, 45, true), SuplaChannel(3, 130, true, meterId = 4), SuplaChannel(4, 310, true), SuplaChannel(5, 140, true), SuplaChannel(6, 350, true)), emptySet())
        assertEquals(listOf(2, 2, 4, 4, null, null), c.map { it.chart?.id })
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
