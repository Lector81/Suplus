package io.github.lector81.suplus.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Uspione czujniki, ostatnie odczyty, baterie, liczniki i kanaly ogolnego przeznaczenia. */
class CzujnikiTest {
    private val sent = ArrayList<Packet>()
    private val out = PacketReader()
    private val s = SuplaSession(29, { 1_000_000L }) { b -> out.feed(b) { sent += it } }

    private fun data(n: Int, f: ByteBuffer.() -> Unit) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).apply(f).array()
    private fun get(call: Int, d: ByteArray) = s.receive(encodePacket(29, 1, call, d))
    private fun ByteBuffer.field(t: String, size: Int) { val b = t.toByteArray(); put(b); position(position() + size - b.size) }

    /** Paczka E z jednym kanalem. */
    private fun channel(id: Int, func: Int, online: Int, value: Long, room: Int = 0, type: Int = 0) = get(P.CHANNEL_PACK_E, data(8 + 70) {
        putInt(1); putInt(0)
        put(1); putInt(id); putInt(5); putInt(room); putInt(type); putInt(func); position(position() + 12 + 4 + 8 + 1)
        put(online.toByte()); putLong(value); putLong(0); put(0); putInt(2); put('K'.code.toByte()); put(0)
    })

    private fun state(id: Int, fields: Int, level: Int = 0, powered: Int = 0, low: Int = 0) = get(P.STATE_PACK, data(58) {
        putInt(1); putInt(0)
        putInt(12); putInt(id); putInt(fields)
        put(8 + 26, level.toByte()); put(8 + 27, powered.toByte()); put(8 + 40, low.toByte())
    })

    private val one get() = viewsOf(s.channels, emptySet()).single()

    @Test
    fun zaworNaPrzekazniku() {
        channel(7, 500, 1, 1, type = 2900)
        assertEquals("Otwarty" to Event.ON, one.state to one.event)                          // przekaznik wlaczony = woda plynie
        assertEquals(Action.CLOSE, decide(s.channels.single(), false, Op.HOLD).action)
        get(P.VALUE_UPDATE_B, data(23) { put(1); putInt(7); put(1); putLong(0x0100) })        // wylaczony; drugi bajt to nie zalanie
        assertEquals("Zamknięty" to ValveAlert.NONE, one.state to one.valve)
        assertEquals(Action.OPEN, decide(s.channels.single(), false, Op.HOLD).action)
        channel(7, 500, 1, 0x0101, type = 7000)
        assertEquals("Zamknięty" to ValveAlert.FLOOD, one.state to one.valve)                // prawdziwy zawor bez zmian
    }

    @Test
    fun przypisaneKanaly() {
        for ((id, func, value) in listOf(Triple(4, 420, 0x0200L), Triple(1, 420, 0x0200L), Triple(2, 960, 1L), Triple(3, 230, 1L), Triple(5, 500, 0L), Triple(6, 1000, 1L))) channel(id, func, 1, value)
        fun relations(vararg r: Triple<Int, Int, Int>) = get(P.RELATION_PACK, data(8 + 11 * r.size) {
            putInt(r.size); putInt(0)
            for ((i, x) in r.withIndex()) { put(((if (i == 0) 2 else 0) or (if (i == r.size - 1) 1 else 0)).toByte()); putInt(x.first); putInt(x.second); putShort(x.third.toShort()) }
        })
        relations(Triple(2, 1, 22), Triple(3, 1, 0), Triple(4, 1, 20), Triple(6, 5, 0), Triple(3, 1, 0))
        fun views() = viewsOf(s.channels, emptySet())
        val v = views().associateBy { it.id }
        assertEquals(listOf(PartRole.PUMP to "Pracuje", PartRole.SENSOR to "Zamknięte"), v.getValue(1).parts.map { it.role to it.state })
        assertEquals(listOf(true, false), v.getValue(1).parts.map { it.active })
        assertEquals(true, v.getValue(5).parts.single().let { it.flood && it.active })
        assertEquals(false to "K", v.getValue(4).child to v.getValue(4).master)                 // podrzedny zostaje osobnym kafelkiem
        assertEquals(listOf(1, 4), channelsFor(Tab.CLIMATE, views(), emptyList(), emptySet()).map { it.id })   // zaraz za glownym
        channel(2, 960, 0, 0)
        assertEquals(listOf(false, false, "Offline"), views().first { it.id == 1 }.parts.first().let { listOf(it.online, it.active, it.state) })
        relations(Triple(4, 1, 20), Triple(1, 4, 20))                                           // bledne powiazanie w obie strony nikogo nie gubi
        assertEquals(6, views().size)
        assertTrue(views().all { it.parts.isEmpty() && !it.child })
    }

    @Test
    fun rodzajBramyZIkony() {
        fun gate(func: Int, icon: Int): GateLook? {
            get(P.CHANNEL_PACK_E, data(8 + 70) {
                putInt(1); putInt(0)
                put(1); putInt(1); putInt(5); putInt(0); putInt(0); putInt(func); putInt(icon); position(position() + 8 + 4 + 8 + 1)
                put(1); putLong(0); putLong(0); put(0); putInt(2); put('K'.code.toByte()); put(0)
            })
            return one.look
        }
        assertEquals(listOf(GateLook.SLIDING, GateLook.WING, GateLook.BARRIER, GateLook.GARAGE, GateLook.WICKET, null), listOf(gate(20, 0), gate(20, 1), gate(20, 2), gate(30, 1), gate(10, 0), gate(140, 1)))
    }

    @Test
    fun odrzuconyKanalWraca() {
        channel(1, 140, 1, 1)
        s.refuse(1)
        assertEquals(false, one.online)
        s.forgive(1)
        assertEquals(true to true, one.online to one.on)
        s.refuse(1)
        get(P.VALUE_UPDATE_B, data(23) { put(1); putInt(1); put(0); putLong(0) })              // prawdziwa wiadomosc: urzadzenie jest offline
        s.forgive(1)
        assertEquals(false, one.online)
    }

    @Test
    fun licznikiImpulsow() {
        fun v(func: Int, value: Long) = viewsOf(listOf(SuplaChannel(1, func, true, value = value)), emptySet()).single()
        assertEquals("3881,441 kWh" to Section.METER, v(315, 3_881_441).let { it.state to sectionOf(it, false) })
        assertEquals(Section.METER, sectionOf(v(310, 0), false))
        assertEquals("125", v(350, 125_000).state)
        assertEquals(listOf("45 s", "2 min 5 s", "3 h 20 min"), listOf(45_000L, 125_000L, 12_000_000L).map { v(360, it).state })
    }

    @Test
    fun procentGlowicy() {
        fun percent(on: Int) = viewsOf(listOf(SuplaChannel(1, 420, true, value = on.toLong() or (2L shl 8) or (5L shl 48))), emptySet()).single().opening
        assertEquals(listOf(null, null, null, 15, 100), listOf(0, 1, 2, 17, 102).map(::percent))
    }

    @Test
    fun czujnikPrzyTermostaciePowiadamia() {
        fun list(open: Boolean, parent: Int) = listOf(SuplaChannel(1, parent, true, caption = "Salon"), SuplaChannel(2, 230, true, value = if (open) 0 else 1, caption = "Okno", parentId = 1))
        val rules = NoticeRules({ it.id == 2 }, battery = false, offline = false)
        fun texts(parent: Int) = Notices().let { n -> n.feed(list(false, parent), emptySet(), rules, 1); n.feed(list(true, parent), emptySet(), rules, 2).map { it.text } }
        assertEquals(listOf("Otwarte."), texts(420))
        assertEquals(emptyList(), texts(20))                                                   // przy bramie powiadamia brama
        assertEquals(true to "Salon", viewsOf(list(true, 420), emptySet())[1].let { it.watchable to it.owner })
        assertEquals(false, viewsOf(list(true, 20), emptySet())[1].watchable)
    }

    @Test
    fun wyzwalaczAkcjiJestUkryty() {
        channel(1, 700, 1, 0)
        channel(2, 60, 1, 0)
        val all = viewsOf(s.channels, emptySet())
        for (tab in Tab.entries) assertTrue(channelsFor(tab, all, emptyList(), emptySet()).none { it.id == 1 }, "$tab")
        assertEquals(listOf(2), channelsFor(Tab.SENSORS, all, emptyList(), emptySet()).map { it.id })
    }

    @Test
    fun licznikPrzypisanyDoGniazdka() {
        channel(1, 130, 1, 1)
        channel(2, 310, 1, 0)
        fun relation(type: Int, eol: Int = 3) = get(P.RELATION_PACK, data(8 + 11) { putInt(1); putInt(0); put(eol.toByte()); putInt(2); putInt(1); putShort(type.toShort()) })
        relation(3)
        val list = s.channels.map { if (it.id == 2) it.copy(meter = Meter(412.0, emptyList())) else it }
        val views = viewsOf(list, emptySet()).associateBy { it.id }
        assertEquals(false, views.getValue(2).child)
        assertEquals(listOf("0,00 kWh", "412,0 W"), counterTexts(views.getValue(1)))
        val own = readMeasures("POWER.COUNTER.NIEZNANY")
        assertEquals(listOf(Measure.POWER, Measure.COUNTER, Measure.VOLTS, Measure.AMPS), own)
        assertEquals(listOf("412,0 W", "0,00 kWh"), counterTexts(views.getValue(1).copy(measures = own!!)))
        assertNull(readMeasures("COUNTER.POWER"))
        assertEquals(listOf(Measure.AMPS, Measure.COUNTER, Measure.POWER, Measure.VOLTS), reorder(Measure.entries, listOf(Measure.AMPS, Measure.COUNTER)))
        assertEquals(listOf(2), channelsFor(Tab.METERS, views.values.toList(), emptyList(), emptySet()).map { it.id })
        assertNull(viewsOf(list.map { if (it.id == 2) it.copy(online = false) else it }, emptySet()).first { it.id == 1 }.meter)
        channel(1, 130, 1, 0)                                                                // nowa paczka kanalow nie gubi powiazania
        assertEquals(2, s.channels.first { it.id == 1 }.meterId)
        relation(0)
        assertEquals(0 to true, s.channels.first { it.id == 1 }.meterId to viewsOf(s.channels, emptySet()).first { it.id == 2 }.child)
    }

    @Test
    fun uspionyCzujnikJestOffline() {
        for ((state, online) in listOf(0 to false, 1 to true, 2 to false, 3 to false, 4 to true)) {
            channel(7, 230, state, 0)
            assertEquals(online, one.online, "stan $state")
            assertEquals(if (online) Event.ON else Event.NONE, one.event, "stan $state")      // uspione okno nie ostrzega
            assertEquals(if (online) "Otwarte" else "Offline", one.state)
        }
        channel(7, 230, 1, 1)
        get(P.VALUE_UPDATE_B, data(23) { put(1); putInt(7); put(3) }.copyOf(23))
        assertEquals("Offline", one.state)
    }

    @Test
    fun ostatniOdczyt() {
        val r = Readings()
        fun t(online: Boolean, v: Double) = SuplaChannel(1, 40, online, value = v.toRawBits())
        val window = SuplaChannel(2, 230, true, value = 1)
        r.feed(listOf(t(true, 21.4), window), 1000)
        r.feed(listOf(t(true, 21.4), window), 5000)
        assertEquals(setOf(1), r.all.keys)
        assertNull(viewsOf(listOf(t(true, 21.4)), emptySet(), r.all).single().old)
        r.feed(listOf(t(false, 0.0)), 9000)                                      // do tej chwili byl polaczony
        r.feed(listOf(t(false, 0.0)), 20000)
        val again = Readings(Readings.load(r.save()))                            // po ponownym uruchomieniu
        for (c in listOf(t(false, 0.0), t(true, -275.0))) {
            val v = viewsOf(listOf(c), emptySet(), again.all).single()
            assertNull(v.temp)
            assertEquals(Old(9000, "21,4 °C", 21.4, null), v.old)
        }
        again.feed(listOf(t(false, 0.0)), 30000)
        assertEquals(9000, again.all.getValue(1).at)
        r.feed(listOf(t(true, 19.0)), 40000)
        r.lost(50000)
        assertEquals(50000, r.all.getValue(1).at)
        assertEquals(emptyMap(), Readings.load("zle;1,2;a,b,c;"))
    }

    @Test
    fun kiedyBylOdczyt() {
        val now = LocalDateTime.of(2026, 12, 26, 9, 5)
        assertEquals("o 7:03", seenText(now.minusHours(2).minusMinutes(2), now))
        assertEquals("wczoraj 23:05", seenText(now.minusHours(10), now))
        assertEquals("24.12, 9:05", seenText(now.minusDays(2), now))
    }

    @Test
    fun bateria() {
        channel(7, 40, 1, 21.0.toRawBits())
        assertNull(one.battery)
        state(7, 0x4 or 0x8, level = 62, powered = 1)
        assertEquals(Battery(62, false), one.battery)
        assertEquals(P.GET_NEXT, sent.last().callId)
        state(7, 0x4 or 0x8, level = 100, powered = 0)                          // zasilanie z sieci
        assertNull(one.battery)
        state(7, 0x20000, low = 1)
        assertEquals(Battery(null, true), one.battery)
        state(7, 0x20000, low = 0)
        assertNull(one.battery)
        state(7, 0x1, level = 50)                                                // pole poziomu nieustawione
        assertNull(one.battery)
        state(7, 0x4, level = 200)
        assertNull(one.battery)
    }

    @Test
    fun bateriaCzujnikaNaKafelkuBramy() {
        val list = listOf(
            SuplaChannel(1, 20, true), SuplaChannel(2, 60, true, parentId = 1, battery = Battery(80, false)),
            SuplaChannel(3, 70, true, parentId = 1, battery = Battery(15, false)),
            SuplaChannel(4, 420, true, thermoId = 5), SuplaChannel(5, 40, true, parentId = 4, battery = Battery(40, false)),
        )
        val v = viewsOf(list, emptySet())
        assertEquals(listOf(15, 80, 15, 40, 40), v.map { it.battery?.level })
    }

    private fun config(func: Int, precision: Int, before: String, after: String, tightAfter: Int = 0, result: Int = 1) = get(P.CHANNEL_CONFIG, data(1 + 4 + 4 + 1 + 2 + 120) {
        put(result.toByte()); putInt(7); putInt(func); put(0); putShort(120)
        if (func == 530) put(1)
        putInt(5000); putInt(7000); putLong(9)
        put(precision.toByte()); field(before, 15); field(after, 15); put(0); put(tightAfter.toByte())
    })

    @Test
    fun kanalyOgolnegoPrzeznaczenia() {
        channel(7, 520, 1, 12.638.toRawBits())
        val ask = assertNotNull(sent.find { it.callId == P.GET_CHANNEL_CONFIG })
        assertEquals("070000000000000000", ask.data.joinToString("") { "%02x".format(it) })
        assertEquals("12,64", one.state)
        val n = sent.size
        config(520, 2, "", "V")
        assertEquals(n, sent.size)                                               // odpowiedz nie wymaga potwierdzenia
        assertEquals("12,64 V", one.state)
        config(520, 0, "PM2.5", "µg/m³", tightAfter = 1)
        assertEquals("PM2.5 13µg/m³", one.state)
        config(520, 3, "x", "x", result = 0)
        assertEquals("PM2.5 13µg/m³", one.state)
        channel(7, 520, 1, Double.NaN.toRawBits())
        assertEquals("", one.state)
        channel(7, 530, 1, (-0.001).toRawBits())
        config(530, 1, "", "szt.")
        assertEquals("0,0 szt.", one.state)
        assertEquals(Tab.METERS, tabOf(one))
    }

    @Test
    fun licznikWody() {
        channel(7, 330, 1, 123_456)
        assertEquals("123,456 m³", one.state)
        assertEquals(listOf(Section.METER, Section.SENSOR, Section.COUNTER), listOf(sectionOf(one, false), sectionOf(one, true), sectionOf(one, true, split = true)))
        channel(7, 315, 1, 5_000)
        assertEquals("5,000 kWh", one.state)
        get(P.EXTENDED_VALUE_PACK, data(12 + 9 + 40 + 9 + 3) {
            putInt(2); putInt(0); putInt(61)
            putInt(8); put(99); putInt(3); position(position() + 3)              // inny rodzaj danych: pominiety
            putInt(7); put(20); putInt(40); position(position() + 11); field("l", 9)
        })
        assertEquals("5,000 l", one.state)
        assertEquals(P.GET_NEXT, sent.last().callId)
        assertEquals("Licznik energii", funcName(one.func))
    }

    /** Licznik: measured_values, fazy jako V*100, A*1000, W*100000. */
    private fun meter(has: Int, volts: List<Int>, amps: List<Int>, watts: List<Int>, count: Int = 1) = get(P.EXTENDED_VALUE_PACK, data(12 + 9 + 206) {
        putInt(1); putInt(0); putInt(215)
        putInt(7); put(14); putInt(206)
        putInt(21 + 132, has); putInt(21 + 140, count)
        for (i in 0..2) { putLong(21 + 8 * i, 100_000L * (i + 1)); putLong(21 + 24 + 8 * i, 1_000L) }
        for (i in 0..2) {
            putShort(21 + 146 + 2 * i, volts[i].toShort()); putShort(21 + 152 + 2 * i, amps[i].toShort()); putInt(21 + 158 + 4 * i, watts[i])
        }
    })

    @Test
    fun licznikEnergii() {
        channel(7, 310, 1, 12_345L shl 8)
        assertNull(one.meter)
        meter(0x100, listOf(0, 0, 0), listOf(0, 0, 0), listOf(0, 0, 0), count = 0)
        assertNull(one.meter)
        meter(0xE, listOf(24_310, 0, 0), listOf(290, 0, 0), listOf(3_712_000, 0, 0))
        val m = assertNotNull(one.meter)
        assertEquals("37,1 W", powerText(m.power!!))
        assertEquals(listOf("243 V · 0,29 A"), m.phases.map { phaseText(it, false) })
        assertEquals("123,45 kWh", one.state)
        assertEquals(null to null, m.taken to m.given)
        meter(0x30E, listOf(24_310, 0, 0), listOf(290, 0, 0), listOf(-3_712_000, 0, 0))
        assertEquals("6,00 / 0,03", fmt("%.2f", one.meter!!.taken!!) + " / " + fmt("%.2f", one.meter!!.given!!))
        assertEquals(Section.METER, sectionOf(one, false))
        assertEquals(Section.SENSOR, sectionOf(one, true))
        meter(0xE, listOf(23_000, 23_100, 23_200), listOf(1000, 2000, 60_000), listOf(23_000_000, -46_200_000, 1_392_000_000))
        assertEquals("13,7 kW", powerText(one.meter!!.power!!))
        assertEquals(listOf("230 V · 1,00 A · 230 W", "231 V · 2,00 A · -462 W", "232 V · 60,00 A · 13,9 kW"), one.meter!!.phases.map { phaseText(it, true) })
        meter(0x101002, listOf(23_000, 0, 0), listOf(8000, 0, 0), listOf(1_840_000, 0, 0))    // duzy prad i moc w kW
        assertEquals("230 V · 80,00 A · 18,4 kW", phaseText(one.meter!!.phases.single(), true))
        meter(0x100E, listOf(23_000, 0, 0), listOf(3300, 0, 0), listOf(75_900_000, 0, 0))     // MEW-01: oba znaczniki pradu
        assertEquals("230 V · 3,30 A · 759 W", phaseText(one.meter!!.phases.single(), true))
        get(P.VALUE_UPDATE_B, data(23) { put(1); putInt(7); put(0) })
        assertNull(one.meter)
        assertEquals(listOf("0,0 W", "7,4 W", "1250,0 W", "-3,0 W"), listOf(0.0, 7.4, 1250.0, -3.0).map { powerText(it) })
        assertEquals(listOf("0 W", "7,4 W", "1250 W", "-3,0 W"), listOf(0.0, 7.4, 1250.0, -3.0).map { shortPower(it) })
    }

    @Test
    fun lokalizacje() {
        fun ByteBuffer.place(id: Int, name: String) { val b = name.toByteArray(); put(0); putInt(id); putInt(b.size + 1); put(b); put(0) }
        channel(7, 140, 1, 1, room = 21)
        assertEquals("Lokalizacja 21", one.room?.name)
        get(P.LOCATION_PACK, data(200) { putInt(2); putInt(0); place(21, "Łazienka"); place(22, "Pusta") })
        assertEquals(Room(21, "Łazienka"), one.room)
        assertEquals(P.GET_NEXT, sent.last().callId)
        get(P.LOCATION_UPDATE, data(40) { place(21, "Salon") })
        assertEquals("Salon", one.room?.name)
        val v = viewsOf(listOf(
            SuplaChannel(1, 140, true, locationId = 3, location = "Kuchnia"), SuplaChannel(2, 110, true, locationId = 2, location = "Hol"),
            SuplaChannel(3, 40, true, locationId = 3, location = "Kuchnia"), SuplaChannel(4, 40, true, locationId = 9, location = "Ukryta"), SuplaChannel(5, 40, true),
            SuplaChannel(6, 60, true, locationId = 8, location = "Czujnik bramy", parentId = 2),
        ), emptySet())
        assertEquals(listOf("Kuchnia", "Hol"), roomsOf(v, setOf(4)).map { it.name })
        assertEquals(listOf(1, 3), channelsIn(3, v, setOf(4)).map { it.id })
    }

    @Test
    fun zaworPoZalaniuPytaPrzedOtwarciem() {
        fun valve(closed: Int, flags: Int, func: Int = 500) = SuplaChannel(1, func, true, value = closed.toLong() or (flags.toLong() shl 8), caption = "Woda")
        for (op in listOf(Op.A, Op.HOLD)) {
            assertEquals(0, decide(valve(1, 1), false, op).action)
            assertEquals(0, decide(valve(1, 2), false, op).action)
            assertEquals(0, decide(valve(100, 1, 510), false, op).action)
            assertEquals(Action.OPEN, decide(valve(1, 0), false, op).action)
            assertEquals(Action.OPEN, decide(valve(1, 4), false, op).action)
        }
        // po potwierdzeniu ostrzezenia otwiera tylko jawne polecenie, nigdy przelaczenie
        for (f in 0..7) assertEquals(Action.OPEN, decide(valve(1, f), false, Op.A, sure = true).action)
        for (f in 1..3) assertEquals(0, decide(valve(1, f), false, Op.HOLD, sure = true).action)
        for (f in 0..7) assertEquals(Action.CLOSE, decide(valve(0, f), false, Op.HOLD).action)
        for (f in 0..7) assertEquals(Action.CLOSE, decide(valve(1, f), false, Op.B).action)
        assertEquals(listOf("Zalanie", "Zamknięty ręcznie", "Problem z silnikiem", ""), listOf(3, 2, 4, 0).map { valveAlert(valve(1, it)).text })
        assertEquals(ValveAlert.NONE, valveAlert(valve(0, 3)))
        fun say(t: String, v: SuplaChannel) = VoiceParser(viewsOf(listOf(v), emptySet())).parse(t)
        val flood = say("otwórz zawór woda", valve(1, 1)) as VoiceReply.Confirm
        assertTrue("zalania" in flood.question)
        assertEquals(listOf(VoiceCommand(Op.A, 1, 1)), flood.commands)
        assertTrue(say("otwórz zawór woda", valve(1, 0)) is VoiceReply.Confirm)
        assertTrue(say("zamknij zawór woda", valve(0, 1)) is VoiceReply.Confirm)
    }

    @Test
    fun kolorSwiatla() {
        val c = SuplaChannel(1, 205, true, value = 40L or (70L shl 8) or (0x33L shl 16) or (0x99L shl 24) or (0xFFL shl 32) or (25L shl 56))
        assertEquals(Light(40, 0xFF9933, 70, 25), lightOf(c))
        assertEquals(Light(null, 0xFF9933, 70, null), lightOf(c.copy(func = 190)))
        assertEquals(Light(40, null, null, null), lightOf(c.copy(func = 180)))
        assertNull(lightOf(c.copy(online = false)))
        assertEquals(Action.SET_RGBW, decide(c, false, Op.COLOR).action)
        assertEquals(0, decide(c.copy(func = 180), false, Op.COLOR).action)
        assertEquals(0, decide(c.copy(func = 200), false, Op.WHITE).action)
        fun last() = sent.last().data.drop(11).take(16).joinToString("") { "%02x".format(it) }
        val p = colorParam(0xFF9933, 70)
        s.setColor(1, p, p ushr 24, true)
        assertEquals("ff46" + "3399ff00" + "000000" + "ff" + "000000000000", last())
        s.setWarmth(1, 25)
        assertEquals("ffff" + "00000000" + "000000" + "19" + "000000000000", last())
    }

    @Test
    fun termostatCzekaAlboPracuje() {
        fun work(online: Boolean, mode: Int, flags: Int) = hvacWork(SuplaChannel(1, 420, online, value = (mode.toLong() shl 8) or (flags.toLong() shl 48)))
        assertEquals(HvacWork.WAITING, work(true, 2, 1))
        assertEquals(HvacWork.HEATING, work(true, 2, 1 or 4))
        assertEquals(HvacWork.COOLING, work(true, 3, 2 or 8))
        assertEquals(HvacWork.OFF, work(true, 1, 1))
        assertEquals(HvacWork.OFFLINE, work(false, 2, 4))
        assertTrue(HvacWork.entries.size == 5)
    }

    @Test
    fun scenyIGrupy() {
        fun ByteBuffer.name(t: String, short: Boolean) { val b = t.toByteArray(); if (short) putShort((b.size + 1).toShort()) else putInt(b.size + 1); put(b); put(0) }
        get(P.SCENE_PACK, data(100) { putInt(2); putInt(0); for ((id, n) in listOf(5 to "Dobranoc", 6 to "Wyjście")) { put(0); putInt(id); putInt(1); putInt(0); putInt(0); name(n, true) } })
        assertEquals(listOf(Scene(5, "Dobranoc"), Scene(6, "Wyjście")), s.scenes)
        assertEquals(P.GET_NEXT, sent.last().callId)
        fun state(left: Int) = get(P.SCENE_STATE_PACK, data(60) { putInt(1); putInt(0); put(1); putInt(6); putInt(1000); putInt(left); putInt(9); name("Tablet", true) })
        state(12_000)
        assertEquals(Scene(6, "Wyjście", 1_012_000), s.scenes[1])
        state(0)
        assertEquals(0, s.scenes[1].until)
        s.action(6, Action.EXECUTE, subject = P.SUBJECT_SCENE)
        assertEquals(listOf(Action.EXECUTE, 6, 3), le(sent.last().data).let { listOf(it.int, it.int, it.get().toInt()) })

        get(P.GROUP_PACK_B, data(80) { putInt(1); putInt(0); put(1); putInt(11); putInt(1); putInt(140); putInt(0); putInt(0); putInt(0); name("Parter", false) })
        get(P.GROUP_PACK, data(80) { putInt(1); putInt(0); put(1); putInt(12); putInt(1); putInt(110); putInt(0); putInt(0); name("Rolety", false) })
        get(P.GROUP_RELATION_PACK, data(35) { putInt(3); putInt(0); for ((g, c) in listOf(11 to 1, 11 to 2, 12 to 3)) { put(0); putInt(g); putInt(c) } })
        assertEquals(listOf(Group(11, 140, "Parter", setOf(1, 2)), Group(12, 110, "Rolety", setOf(3))), s.groups)
    }

    @Test
    fun stanIPoleceniaGrup() {
        val raw = listOf(
            SuplaChannel(1, 140, true, value = 1), SuplaChannel(2, 140, true), SuplaChannel(3, 140, false),
            SuplaChannel(4, 110, true, value = 100), SuplaChannel(5, 110, true, value = 50), SuplaChannel(6, 500, true, value = 1L or (1L shl 8)), SuplaChannel(7, 500, true),
        )
        val by = viewsOf(raw, emptySet()).associateBy { it.id }
        fun v(func: Int, vararg m: Int) = groupView(Group(1, func, "G", m.toSet()), by)
        assertEquals("Włączone 1 z 2", v(140, 1, 2, 3).state)
        assertEquals("Wyłączone", v(140, 2).state)
        assertEquals("offline", v(140, 3).state)
        assertTrue(!v(140, 3).online && v(140).online && v(140, 1, 3).online)
        assertEquals("Średnio 75%", v(110, 4, 5).state)
        assertEquals("Zamknięte", v(110, 4).state)
        assertEquals("Otwarte 1 z 2", v(500, 6, 7).state)
        assertEquals(ValveAlert.FLOOD, v(500, 6, 7).valve)
        assertEquals(0, decideGroup(500, Op.A, flooded = true).action)
        assertEquals(Action.OPEN, decideGroup(500, Op.A, flooded = true, sure = true).action)
        assertEquals(Action.CLOSE, decideGroup(500, Op.B, flooded = true).action)
        assertEquals(listOf(Action.OPEN_CLOSE, 0, 0), listOf(Op.HOLD, Op.A, Op.B).map { decideGroup(20, it).action })
        assertEquals(listOf(0, Action.TURN_ON, Action.TURN_OFF), listOf(Op.HOLD, Op.A, Op.B).map { decideGroup(140, it).action })
        assertEquals(listOf(Action.PROGRAM_MODE, Action.MANUAL_MODE), listOf(Op.PROGRAM, Op.MANUAL).map { decideGroup(420, it).action })
        assertEquals(0, decideGroup(40, Op.A).action)
    }
}
