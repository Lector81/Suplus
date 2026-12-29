package io.github.lector81.suplus.core

import org.junit.Test
import kotlin.test.assertEquals

/** Furtka i drzwi z dwoma czujnikami: otwarcia i zamka. */
class DrzwiTest {
    private fun list(open: Long, lock: Long, on: Boolean = true) = listOf(
        SuplaChannel(1, 90, true, hasSensor = true, sub0 = 1, caption = "Drzwi", links = listOf(Assigned(2, 0))),
        SuplaChannel(2, 100, on, value = open, parentId = 1, caption = "Skrzydło"),
        SuplaChannel(3, 100, true, value = lock, caption = "Rygiel", battery = Battery(12, true)),
        SuplaChannel(4, 230, true, parentId = 9), SuplaChannel(5, 1000, true),
    )
    private val both = mapOf(1 to DoorSensors(2, 3))
    private fun view(l: List<SuplaChannel>, d: Map<Int, DoorSensors> = both, inv: Set<Int> = emptySet()) = viewsOf(withDoors(l, d, inv), inv)[0]

    @Test
    fun stany() {
        assertEquals("Zamknięte na klucz" to true, view(list(1, 1)).let { it.state to it.locked })
        assertEquals("Zamknięte, zamek otwarty" to Event.OFF, view(list(1, 0)).let { it.state to it.event })
        assertEquals(listOf<Any>("Otwarte", Event.ON, Gate.OPEN), view(list(0, 0)).let { listOf(it.state, it.event, it.gate) })
        assertEquals(Gate.OPEN, view(list(0, 1)).gate)                                       // rygiel wysuniety przy otwartych drzwiach
        assertEquals("Zamknięte na klucz", view(list(1, 0), inv = setOf(1, 3)).state)         // odwrocony czujnik i odwrocone drzwi
        val away = view(list(1, 1, on = false))
        assertEquals(listOf<Any?>(Gate.UNKNOWN, "Zamek zamknięty", Event.NONE), listOf(away.gate, away.state, away.event))
        assertEquals(listOf("Drzwi" to false, "Zamek" to true), away.parts.map { it.label to it.online })
        assertEquals(12, view(list(1, 1)).battery?.level)
        assertEquals("Offline" to null, view(list(1, 1).map { if (it.id == 1) it.copy(online = false) else it }).let { it.state to it.locked })
    }

    @Test
    fun jedenCzujnik() {
        assertEquals("Zamknięte", view(list(1, 0), emptyMap()).state)
        assertEquals("Zamknięte, zamek otwarty", view(list(1, 0), mapOf(1 to DoorSensors(lock = 3))).state)           // otwarcie z SUPLA
        assertEquals("Zamek zamknięty", view(list(1, 0), mapOf(1 to DoorSensors(lock = 2))).state)                    // przypisany pilnuje zamka
        assertEquals("Otwarte" to true, view(list(1, 0), mapOf(1 to DoorSensors(3, 2))).let { it.state to it.locked })
        assertEquals("Zamknięte", view(list(1, 0), mapOf(1 to DoorSensors(77, 88))).state)                            // usuniete z konta
        val all = viewsOf(list(1, 1), emptySet())
        assertEquals(listOf(2, 3), doorSensors(all[0], all).map { it.id })
    }

    @Test
    fun powiadomienia() {
        val n = Notices()
        val rules = NoticeRules({ true }, battery = false, offline = false)
        var t = 0L
        fun feed(open: Long, lock: Long) = n.feed(withDoors(list(open, lock), both, emptySet()).take(1), emptySet(), rules, ++t).map { it.text }
        assertEquals(emptyList(), feed(1, 1))
        assertEquals(listOf("Zamknięte, zamek otwarty."), feed(1, 0))
        assertEquals(listOf("Otwarte."), feed(0, 0))
        assertEquals(listOf("Zamknięte, zamek otwarty."), feed(1, 0))
        assertEquals(listOf("Zamknięte na klucz."), feed(1, 1))
        assertEquals(emptyList(), feed(1, 1))
    }

    @Test
    fun glos() {
        val v = viewsOf(withDoors(list(1, 1), both, emptySet()), emptySet())
        assertEquals("Drzwi: zamknięte na klucz", (VoiceParser(v).parse("czy drzwi są zamknięte") as? VoiceReply.Answer)?.text)
    }
}
