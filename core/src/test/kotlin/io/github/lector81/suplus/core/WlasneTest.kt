package io.github.lector81.suplus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WlasneTest {
    private val hour = 3600_000L

    @Test fun ciszaBezKanalu() {
        val q = Quiet()
        q.flip(1000, hour)
        assertEquals(true, q.on(1000 + hour - 1))
        assertNull(q.tick(5000, hour, null))
        assertNull(q.tick(1000 + hour, hour, null))
        assertEquals(0L, q.until)
        q.flip(9 * hour, hour)
        q.flip(9 * hour + 5, hour)
        assertEquals(false, q.on(9 * hour + 6))
    }

    @Test fun kafelekPrzelaczaKanal() {
        val q = Quiet()
        assertNull(q.tick(1, hour, false))
        q.flip(1000, hour)
        assertEquals(true, q.tick(2000, hour, false))
        assertNull(q.tick(3000, hour, false))                // polecenie w drodze: nic nie konczy ciszy
        assertNull(q.tick(4000, hour, true))
        assertEquals(1000 + hour, q.until)                   // potwierdzenie nie zaczyna odliczania od nowa
        assertEquals(false, q.tick(1000 + hour, hour, true)) // czas minal: kanal tez ma zgasnac
        assertNull(q.tick(2000 + hour, hour, false))
        assertEquals(0L, q.until)
    }

    @Test fun kanalWlaczaIKonczyCisze() {
        val q = Quiet()
        assertNull(q.tick(1, hour, false))
        assertNull(q.tick(1000, hour, true))
        assertEquals(1000 + hour, q.until)
        assertNull(q.tick(2000, hour, null))                 // chwila bez lacznosci
        assertNull(q.tick(3000, hour, true))
        assertEquals(1000 + hour, q.until)
        assertNull(q.tick(4000, hour, false))
        assertEquals(0L, q.until)
    }

    @Test fun poStarcieDecydujeKanal() {
        val on = Quiet()
        assertNull(on.tick(1000, hour, true))
        assertEquals(1000 + hour, on.until)
        val still = Quiet(5000)
        assertNull(still.tick(1000, hour, true))
        assertEquals(5000L, still.until)
        val ended = Quiet(5000)
        assertNull(ended.tick(1000, hour, false))
        assertEquals(0L, ended.until)
        assertEquals(false, Quiet(500).tick(1000, hour, true))      // czas minal, gdy tablet byl wylaczony
    }

    @Test fun dotkniecieBezLacznosciDocieraPozniej() {
        val q = Quiet()
        assertNull(q.tick(1, hour, false))
        q.flip(1000, hour)
        assertNull(q.tick(2000, hour, null))
        assertEquals(true, q.tick(3000, hour, false))
        assertEquals(true, q.on(4000))
    }

    @Test fun szybkieWlaczenieIWylaczenie() {
        val q = Quiet()
        assertNull(q.tick(1, hour, false))
        q.flip(1000, hour)
        assertEquals(true, q.tick(1000, hour, false))
        q.flip(1500, hour)
        assertEquals(false, q.tick(2000, hour, false))       // kanal jeszcze nie zdazyl sie wlaczyc, a juz ma zgasnac
    }

    @Test fun nowyKanalDostajeTrwajacaCisze() {
        val q = Quiet()
        q.flip(1000, hour)
        assertNull(q.tick(1000, hour, null))
        q.relink(2000)
        assertEquals(true, q.tick(2000, hour, false))
    }

    @Test fun napisy() {
        assertEquals("5:12:40", leftText(18760_000))
        assertEquals("0:01", leftText(1))
        assertEquals("59:59", leftText(3599_000))
        assertEquals("8 godz.", lengthText(480))
        assertEquals("1 godz. 30 min", lengthText(90))
        assertEquals(15, QUIET_TIMES.first())
        assertEquals(720, QUIET_TIMES.last())
    }

    @Test fun kartyDoZapisuIZPowrotem() {
        val all = listOf(OwnCard("LIGHTS", "Światło"), OwnCard("r5", "Salon", "couch"), OwnCard("w2", "Noc", "moon"))
        assertEquals(all, Cards.read(Cards.write(all)))
        assertEquals("w3", Cards.nextKey(all))
        assertEquals(listOf(Tab.LIGHTS to 0, Tab.ROOM to 5, Tab.OWN to 2), all.map { it.tab to it.room })
        assertEquals(emptyList<OwnCard>(), Cards.read("PANEL|a|\nHOME|b|\nREST|c|\nx9|d|\nw1|za malo\nXYZ|e|"))
        assertEquals(emptyList<OwnCard>(), Cards.read(""))
    }

    @Test fun zapisBoksuZeSterowaniemGrupa() {
        val c = listOf(BoxItem(ItemKind.CHANNEL, 1), QUIET_ITEM)
        for (w in listOf(null, true, false)) for (m in listOf(null, true, false)) for (a in listOf(null, ManyAsk(Many.GATES, false), ManyAsk(Many.VALVES, true))) {
            val b = listOf(HomeBox(1, "A", 0, 0, 2, 3, c, window = w, many = m, manyAsk = a))
            assertEquals(b, Boxes.read(Boxes.write(b)))
        }
    }

    private fun view(id: Int, func: Int, online: Boolean = true, gate: Gate = Gate.UNKNOWN) =
        viewOf(SuplaChannel(id, func = func, online = online), false) { null }.copy(gate = gate)

    @Test fun boksJednegoRodzaju() {
        assertEquals(Many.SHUTTERS, manyOf(listOf(view(1, 110), view(2, 110))))
        assertEquals(Many.LIGHTS, manyOf(listOf(view(1, 140), view(2, 140))))
        assertEquals(Many.POWER, manyOf(listOf(view(1, 130), view(2, 130))))
        assertNull(manyOf(listOf(view(1, 130), view(2, 140))))
        assertNull(manyOf(listOf(view(1, 110))))
        assertNull(manyOf(listOf(view(1, 90), view(2, 90))))         // drzwi
        assertNull(manyOf(listOf(view(1, 40), view(2, 40))))
    }

    @Test fun bramyTylkoZPewnymPolozeniem() {
        val l = listOf(view(1, 20, gate = Gate.OPEN), view(2, 20, gate = Gate.CLOSED), view(3, 20), view(4, 20, gate = Gate.PARTIAL), view(5, 20, online = false, gate = Gate.OPEN))
        assertEquals(listOf(1), gatesToMove(l, open = false).map { it.id })
        assertEquals(listOf(2), gatesToMove(l, open = true).map { it.id })
    }
}
