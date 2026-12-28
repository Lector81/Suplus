package io.github.lector81.suplus.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PowiadomieniaTest {
    private var now = 1_000_000L
    private fun rules(limits: Map<Int, Limit> = emptyMap(), offline: Boolean = false, on: (SuplaChannel) -> Boolean = { true }) = NoticeRules(on, true, offline, limits)
    private fun Notices.say(vararg c: SuplaChannel, r: NoticeRules = rules()) = feed(c.toList(), emptySet(), r, now).map { it.text }

    @Test
    fun zalanieIOtwarcie() {
        val n = Notices()
        fun flood(v: Long) = SuplaChannel(1, 1000, true, value = v, caption = "Pralnia")
        fun window(closed: Long) = SuplaChannel(2, 230, true, value = closed)
        assertEquals(listOf("Wykryto zalanie."), n.say(flood(1), window(0)))         // zalanie zglaszamy od razu, okno nie: to nie zmiana
        assertEquals(emptyList(), n.say(flood(1), window(0)))
        assertEquals(listOf("Zalanie ustąpiło."), n.say(flood(0), window(1)))
        assertEquals(listOf("Otwarte."), n.say(flood(0), window(0)))
        assertEquals(emptyList(), n.say(flood(0).copy(online = false), window(0)))
        assertEquals(listOf("Wykryto zalanie."), n.say(flood(1), window(0)))
        val again = Notices(n.save())                                              // po ponownym uruchomieniu nic sie nie powtarza
        assertEquals(emptyList(), again.say(flood(1), window(0)))
        assertEquals(true, Notices().feed(listOf(flood(1)), emptySet(), rules(), now).single().alarm)
        assertEquals(emptyList(), Notices().say(flood(1), r = rules { false }))
    }

    @Test
    fun ruchNieZasypuje() {
        val n = Notices()
        fun move(v: Long) = SuplaChannel(1, 1010, true, value = v)
        n.say(move(0))
        assertEquals(listOf("Wykryto ruch."), n.say(move(1)))
        now += 60_000
        n.say(move(0))
        assertEquals(emptyList(), n.say(move(1)))
        now += Notices.MOVE_GAP
        n.say(move(0))
        assertEquals(listOf("Wykryto ruch."), n.say(move(1)))
    }

    @Test
    fun zaworBramaISwiatlo() {
        val n = Notices()
        fun valve(closed: Long, flags: Long) = SuplaChannel(1, 500, true, value = closed or (flags shl 8))
        assertEquals(emptyList(), n.say(valve(0, 0)))
        assertEquals(listOf("Zawór zamknął się z powodu zalania."), n.say(valve(1, 1)))
        assertEquals(emptyList(), n.say(valve(1, 1)))
        assertEquals(listOf("Zawór otwarty."), n.say(valve(0, 0)))
        fun gate(c: Int, p: Int = 0) = SuplaChannel(2, 20, true, true, sub0 = c, sub1 = p)
        n.say(gate(1))
        assertEquals(listOf("Otwiera się."), n.say(gate(0, 1)))
        assertEquals(listOf("Otwarta."), n.say(gate(0)))
        assertEquals(listOf("Zamknięta."), n.say(gate(1)))
        n.say(SuplaChannel(3, 140, true))
        assertEquals(listOf("Włączone."), n.say(SuplaChannel(3, 140, true, value = 1)))
        n.say(SuplaChannel(4, 60, true, value = 1, parentId = 2))
        assertEquals(emptyList(), n.say(SuplaChannel(4, 60, true, parentId = 2)))   // czujnik bramy: mowi o niej brama
    }

    @Test
    fun bramaZDwomaCzujnikami() {
        val n = Notices()
        fun gate(c: Int, p: Int = 0, on: Boolean = true) = SuplaChannel(2, 30, on, true, sub0 = c, sub1 = p, caption = "Garaż")
        fun after(sec: Int, c: SuplaChannel): List<String> { now += sec * 1000L; return n.say(c) }
        n.say(gate(1))
        assertEquals(listOf("Otwiera się."), after(500, gate(0, 1)))
        assertEquals(emptyList(), after(5, gate(0, 1)))
        assertEquals(listOf("Otwarta."), after(15, gate(0)))
        assertEquals(listOf("Zamyka się."), after(300, gate(0, 1)))
        assertEquals(listOf("Zamknięta."), after(15, gate(1)))
        assertEquals(emptyList(), n.tick(rules(), now + Notices.HALF))
        after(100, gate(0, 1))                                                     // stanela w polowie: jedno przypomnienie
        assertEquals(emptyList(), n.tick(rules(), now + 60_000))
        assertEquals(listOf("Nadal częściowo otwarta."), n.tick(rules(), now + Notices.HALF).map { it.text })
        assertEquals(emptyList(), n.tick(rules(), now + 3 * Notices.HALF))
        assertEquals(listOf("Zamknięta."), after(300, gate(1)))
        // znana kolejnosc: szybkie zamykanie tez jest rozpoznane, takze po ponownym uruchomieniu
        after(100, gate(0, 1)); after(15, gate(0))
        assertEquals(listOf("Zamyka się."), after(5, gate(0, 1)))
        after(5, gate(0))
        assertEquals(listOf("Zamyka się."), Notices(n.save()).let { m -> m.say(gate(0)); now += 1000; m.say(gate(0, 1)) })
        assertEquals(emptyList(), Notices("2,1,0,0,0,0").say(gate(0)))              // zapis ze starszej wersji
        after(5, gate(1))
        // po przerwie w lacznosci kolejnosc jest niepewna, wiec nic nowego sie nie uczy
        val fresh = Notices()
        fresh.say(gate(1)); fresh.say(gate(1, on = false)); fresh.say(gate(0, 1)); fresh.say(gate(0))
        assertEquals(listOf("Częściowo otwarta."), fresh.say(gate(0, 1)))
        // czujnik srodkowy dziala dopiero w polowie drogi: otwieranie nie moze brzmiec jak zamykanie
        assertEquals(listOf("Otwarta."), after(100, gate(0)))
        assertEquals(listOf("Częściowo otwarta."), after(8, gate(0, 1)))
        assertEquals(listOf("Otwarta."), after(2, gate(0)))
        assertEquals(emptyList(), Notices(n.save()).say(gate(0)))
        assertEquals(emptyList(), after(5, gate(0, 1, on = false)) + after(5, gate(0)))
    }

    @Test
    fun progiBateriaIOffline() {
        val n = Notices()
        fun t(v: Double) = SuplaChannel(1, 40, true, value = v.toRawBits())
        val r = rules(mapOf(1 to Limit(low = 5, high = 30), 2 to Limit(high = 3000)))
        assertEquals(emptyList(), n.say(t(29.9), r = r))
        assertEquals(listOf("30,2°, powyżej ustawionego progu 30°."), n.say(t(30.2), r = r))
        assertEquals(emptyList(), n.say(t(29.8), r = r) + n.say(t(30.3), r = r))
        n.say(t(29.0), r = r)
        assertEquals(1, n.say(t(30.1), r = r).size)
        assertEquals(listOf("4,0°, poniżej ustawionego progu 5°."), n.say(t(4.0), r = r))
        fun m(w: Double) = SuplaChannel(2, 310, true, meter = Meter(w, emptyList()))
        assertEquals(listOf("3500 W, powyżej ustawionego progu 3000 W."), n.say(m(3500.0), r = r))
        assertEquals(emptyList(), n.say(m(9000.0), r = rules()))
        fun b(l: Int) = SuplaChannel(3, 40, true, battery = Battery(l, false))
        assertEquals(listOf("Słaba bateria: 14%."), n.say(b(14)))
        assertEquals(emptyList(), n.say(b(18)) + n.say(b(14)))
        val off = SuplaChannel(4, 140, false)
        val o = rules(offline = true)
        n.say(off, r = o)
        assertEquals(0, n.tick(o, now + 60_000).size)
        assertEquals(1, n.tick(o, now + Notices.GONE).size)
        assertEquals(0, n.tick(o, now + 2 * Notices.GONE).size)
        assertEquals(0, Notices().apply { say(off) }.tick(rules(), now + Notices.GONE).size)
    }

    @Test
    fun zapisHistorii() {
        val l = listOf(Notice(5, 1, 1000, "Pral\tnia", "Wykryto\nzalanie.", true), Notice(4, 2, 40, "Taras", "30,2°"))
        assertEquals(listOf(l[0].copy(title = "Pral nia", text = "Wykryto zalanie."), l[1]), Notices.read(Notices.write(l)))
        assertEquals(emptyList(), Notices.read("") + Notices.read("smieci\tx"))
    }
}
