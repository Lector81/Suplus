package io.github.lector81.suplus.core

import io.github.lector81.suplus.core.Charger.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChargerTest {
    private val c = Charger()
    private var now = 0L
    private fun tick(level: Int, plugged: Boolean, on: Boolean?, after: Int = 60) = c.tick(level, plugged, on, 40, 80, now.also { now += after * 1000L })

    @Test
    fun pelnyCykl() {
        assertEquals(Step.NONE, tick(60, true, true))
        assertEquals(Step.REST, tick(80, true, true))
        assertTrue(c.resting)
        assertEquals(Step.NONE, tick(80, false, false))
        for (i in 1..18) assertEquals(Step.NONE, tick(79, false, false), "$i")
        assertEquals(Step.REST, tick(75, false, false))                    // odnowienie po 20 min
        assertEquals(Step.NONE, tick(41, false, false))
        assertEquals(Step.ON, tick(40, false, false))
        assertEquals(Step.NONE, tick(40, true, true))
        assertEquals(false, c.resting)
        assertEquals(Step.NONE, tick(79, true, true))
        assertNull(c.takeAlert())
    }

    @Test
    fun poStarcieZWylaczonymGniazdkiemUstawiaCzas() = assertEquals(Step.REST, tick(60, false, false))

    @Test
    fun reczneWlaczenieLadujeDoGornegoProgu() {
        tick(80, true, true)
        tick(78, false, false)
        assertEquals(Step.NONE, tick(70, true, true))                      // ktos wlaczyl gniazdko: nie walcz z nim
        assertEquals(false, c.resting)
        assertEquals(Step.REST, tick(80, true, true))
    }

    @Test
    fun reczneWylaczenieNizejProguNieDziala() {
        tick(40, true, true)
        assertEquals(Step.ON, tick(39, false, false))
        tick(50, true, true)
        assertEquals(Step.REST, tick(50, false, false))                    // miedzy progami wolno wylaczyc recznie, ale prad wroci po czasie
    }

    @Test
    fun nieLadujeSie() {
        assertEquals(Step.NONE, tick(35, false, true))
        var cycles = 0
        repeat(40) { if (tick(35, false, true) == Step.CYCLE) cycles++ }
        assertEquals(3, cycles)
        assertNotNull(c.takeAlert())
        assertNull(c.takeAlert())
        tick(36, true, true)
        assertEquals("Ładowanie do 80%.", c.text)
    }

    @Test
    fun poPrzerwieWlaczaGdyGniazdkoNieWrocilo() {
        tick(60, false, true)
        while (tick(60, false, true) != Step.CYCLE) Unit
        assertEquals(Step.ON, tick(60, false, false))                      // miedzy progami, ale to my wylaczylismy
    }

    @Test
    fun zleGniazdko() {
        tick(85, true, true)
        repeat(3) { tick(85, true, false) }
        assertNull(c.takeAlert())
        repeat(2) { tick(86, true, false) }
        assertTrue(c.takeAlert()!!.contains("właściwe gniazdko"))
    }

    @Test
    fun brakLacznosci() {
        tick(80, true, true)
        assertEquals(Step.NONE, tick(16, false, null))
        assertNull(c.takeAlert())
        assertEquals(Step.NONE, tick(15, false, null))
        assertNotNull(c.takeAlert())
        tick(14, false, null)
        assertNull(c.takeAlert())
    }
}
