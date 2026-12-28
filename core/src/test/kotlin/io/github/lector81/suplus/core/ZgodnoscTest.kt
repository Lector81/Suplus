package io.github.lector81.suplus.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Porownuje Suplus z wzorcami wygenerowanymi z kodu SupLans (narzedzia/wzorce.sh). */
class ZgodnoscTest {
    private val lines = javaClass.getResource("/wzorce.tsv")!!.readText().lines().filter { it.isNotEmpty() }.map { it.split('\t') }

    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun protokol() {
        val out = StringBuilder()
        val s = SuplaSession(29) { out.append(hex(it)) }
        val id = Identity(
            "svr5.supla.org", "jan@example.com", "tajne", ByteArray(16) { (it * 7 + 1).toByte() },
            ByteArray(16) { (255 - it * 3).toByte() }, "Panel łazienka", "SuplaTab 0.2.0",
        )
        var checked = 0
        var i = 0
        while (i < lines.size) {
            val l = lines[i++]
            when (l[0]) {
                "KLIENT" -> {
                    when (l[1]) {
                        "rejestracja" -> s.register(id)
                        "odpowiedz" -> Unit
                        "impuls" -> s.action(100, Action.OPEN_CLOSE)
                        "roleta" -> s.shutPartially(104, 37)
                        "jasnosc" -> s.setBrightness(105, 80, rgb = false, cct = false)
                        "jasnosc rgb" -> s.setBrightness(105, 80, rgb = true, cct = false)
                        "jasnosc cct" -> s.setBrightness(105, 80, rgb = false, cct = true)
                        "grzanie" -> s.setTemperature(102, 2150, null)
                        "chlodzenie" -> s.setTemperature(102, null, -50)
                        "zakres" -> s.setTemperature(102, 2000, 2500)
                        else -> error(l[1])
                    }
                    assertEquals(l[2], out.toString(), "wysłano: ${l[1]}")
                    out.clear()
                    checked++
                }

                "SERWER" -> {
                    val data = bytes(l[2])
                    data.toList().chunked(7).forEach { s.receive(it.toByteArray()) }       // kawalki jak z sieci
                    val st = lines[i++]
                    assertEquals("STAN", st[0])
                    assertEquals(if (st[1] == "2") SuplaSession.State.REGISTERED else null, s.state)
                    assertEquals(st[2].toInt(), s.resultCode)
                    assertEquals(st[3].toInt(), s.activityTimeout)
                    val want = ArrayList<String>()
                    while (lines[i][0] == "KANAL") want += lines[i++].drop(1).joinToString("|")
                    val got = s.channels.map { c ->
                        val v = (0..7).joinToString("") { "%02x".format(c.byte(it)) }
                        listOf(c.id, c.func, if (c.online) 1 else 0, if (c.hasSensor) 1 else 0, v, c.sub0, c.sub1, c.thermoId, c.parentId, c.caption).joinToString("|")
                    }
                    assertEquals(want, got, l[1])
                    checked++
                }
            }
        }
        assertTrue(checked >= 20, "sprawdzono $checked")
    }

    @Test
    fun opisyStanuIAkcje() {
        val rows = lines.filter { it[0] == "OPIS" }
        assertTrue(rows.size > 1000)
        for (r in rows) {
            var v = 0L
            bytes(r[4]).forEachIndexed { k, b -> v = v or ((b.toLong() and 255) shl (8 * k)) }
            val c = SuplaChannel(1, r[1].toInt(), r[2] == "1", r[3] == "1", v, r[5].toInt(), r[6].toInt())
            val inv = r[7] == "1"
            val m = r.joinToString(" ")
            assertEquals(r[8].toInt(), kindOf(c.func).ordinal, m)
            val (text, tone) = stateText(c, inv)
            if (!isGeneral(c.func)) {                        // SupLans nie pokazuje jeszcze kanalow ogolnego przeznaczenia
                assertEquals(r[9], text, m)
                assertEquals(r[10].toInt(), tone.ordinal, m)
                if (r[11] != "Kanał") assertEquals(r[11], funcName(c.func), m)       // Suplus zna wiecej nazw
            }
            assertEquals(r[12].toInt(), gateState(c, inv).ordinal, m)
            assertEquals(r[13] == "1", isOn(c), m)
            assertEquals(r[14].toInt(), level(c) ?: -1, m)
            assertEquals(r[15].toInt(), eventOf(c, inv).ordinal, m)
            near(r[16], temperature(c), m)
            near(r[17], humidity(c), m)
            val s = setpoint(c)
            val b = { x: Boolean -> if (x) 1 else 0 }
            assertEquals(r[18], listOf(b(s.ok), b(s.cool), b(s.dual), if (s.ok) s.lo else 0, if (s.ok) s.hi else 0).joinToString(","), m)
            assertEquals(r[19].toInt(), if (kindOf(c.func) == Kind.HVAC) hvacMode(c).ordinal else 0, m)
            assertEquals(r[20] == "1", canWarn(c.func), m)
            // Swiadoma roznica: po zalaniu i recznym zamknieciu Suplus nie otwiera zaworu
            if (valveBlock(valveAlert(c)).isEmpty()) assertContentEquals(r.drop(21), Op.entries.take(8).map { o -> decide(c, inv, o).let { "${it.action}|${it.why}" } }, m)
        }
    }

    private fun near(want: String, got: Double?, m: String) {
        if (want == "-") assertEquals(null, got, m) else assertTrue(got != null && abs(got - want.toDouble()) < 0.01, "$m: $got")
    }
}
