package io.github.lector81.suplus.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoksyTest {
    private fun c(vararg ids: Int) = ids.map { BoxItem(ItemKind.CHANNEL, it) }
    private fun List<HomeBox>.at(id: Int) = first { it.id == id }.let { listOf(it.x, it.y, it.w, it.h) }
    private fun check(all: List<HomeBox>) {
        for (a in all) { assertTrue(a.x >= 0 && a.y >= 0 && a.right <= 4 && a.w >= 1 && a.h >= Boxes.MIN_H, "$a"); assertTrue(all.none { it.hits(a) }, "$all") }
        assertTrue((0 until Boxes.rows(all)).all { y -> all.any { y in it.y until it.bottom } }, "pusty wiersz: $all")
    }

    private val start = listOf(
        HomeBox(1, "BRAMY", 0, 0, 2, 3, c(1, 2)), HomeBox(2, "TERMOSTATY", 2, 0, 2, 3, c(3, 4)),
        HomeBox(3, "ROLETY", 0, 3, 2, 5, c(5, 6)), HomeBox(4, "CZUJNIKI", 2, 3, 1, 5, c(9)), HomeBox(5, "ŚWIATŁO", 3, 3, 1, 5, c(14)),
    )

    @Test
    fun zamiana() {
        Boxes.put(start, start[4].copy(x = 2)).let { check(it); assertEquals(listOf(2, 3, 1, 5), it.at(5)); assertEquals(listOf(3, 3, 1, 5), it.at(4)) }
        Boxes.put(start, start[0].copy(y = 3)).let { check(it); assertEquals(listOf(0, 0, 2, 5), it.at(3)); assertEquals(listOf(0, 5, 2, 3), it.at(1)); assertEquals(listOf(2, 0, 2, 3), it.at(2)) }
        Boxes.put(start, start[2].copy(y = 1)).let { check(it); assertEquals(listOf(0, 0, 2, 5), it.at(3)); assertEquals(listOf(0, 5, 2, 3), it.at(1)) }
        Boxes.put(start, start[0].copy(x = 1)).let { check(it); assertEquals(listOf(2, 0, 2, 3), it.at(1)); assertEquals(listOf(0, 0, 2, 3), it.at(2)) }
    }

    @Test
    fun rozciaganieSpychaWDol() {
        Boxes.put(start, start[0].copy(w = 4)).let { check(it); assertEquals(listOf(0, 0, 4, 3), it.at(1)); assertEquals(3, it.at(2)[1]) }
        Boxes.put(start, start[0].copy(h = 1)).let { check(it); assertEquals(Boxes.MIN_H, it.at(1)[3]) }
        Boxes.put(start, start[0].copy(w = 9, x = -3)).let { check(it); assertEquals(listOf(0, 0, 4, 3), it.at(1)) }
    }

    @Test
    fun nowyIUsuniety() {
        val gap = Boxes.remove(start, 4)
        check(gap)
        Boxes.add(gap, 2, 6, "WIECZÓR|1\n").let { check(it); assertEquals(listOf(2, 3, 1, 3), it.at(6)); assertEquals("WIECZÓR 1", it.first { b -> b.id == 6 }.title); assertEquals(5, it.size) }
        Boxes.add(start, 1, 99, "NOWY").let { check(it); assertEquals(listOf(1, 8, 1, 3), it.at(6)) }
        Boxes.add(emptyList(), 3, 5, "A").let { check(it); assertEquals(listOf(3, 0, 1, 3), it.at(1)) }
        assertEquals(emptyList(), Boxes.remove(Boxes.add(emptyList(), 0, 0, "A"), 1))
    }

    @Test
    fun przypadkoweZmiany() {
        val r = Random(7)
        repeat(60) {
            var all = start
            repeat(80) {
                all = when (r.nextInt(5)) {
                    0 -> if (all.size < 12) Boxes.add(all, r.nextInt(4), r.nextInt(15), "x") else all
                    1 -> if (all.size > 2) Boxes.remove(all, all.random(r).id) else all
                    2 -> all.random(r).let { b -> Boxes.put(all, b.copy(w = r.nextInt(0, 6), h = r.nextInt(0, 9))) }
                    else -> all.random(r).let { b -> Boxes.put(all, b.copy(x = r.nextInt(-1, 5), y = r.nextInt(-1, 15))) }
                }
                check(all)
                assertEquals(all.map { it.id }.toSet().size, all.size)
            }
        }
    }

    @Test
    fun zapis() {
        val all = start + HomeBox(9, "", 0, 8, 4, 2, listOf(BoxItem(ItemKind.SCENE, 3), BoxItem(ItemKind.GROUP, 7)), big = true)
        assertEquals(all, Boxes.read(Boxes.write(all)))
        assertEquals(listOf(true, false, null), Boxes.read(Boxes.write(listOf(start[0].copy(big = true), start[1].copy(big = false), start[2]))).map { it.big })
        assertEquals(emptyList(), Boxes.read(""))
        assertEquals(emptyList(), Boxes.read("a|b\n1|2|3"))
        check(Boxes.read("1|0|0|2|3|A|c1,x9,c1\n2|1|1|2|3|B|\n2|0|0|1|2|C|"))
        assertEquals(c(1), Boxes.read("1|0|0|2|3|A|c1,x9,c1").single().items)
    }

    @Test
    fun pozycje() {
        val s = BoxItem(ItemKind.SCENE, 3)
        assertEquals(c(9) + s, Boxes.give(start, s, "czujniki").first { it.id == 4 }.items)
        Boxes.give(start, s, "SCENY").let { check(it); assertTrue(Boxes.has(it, s)); assertEquals(listOf(0, 8, 2, 3), it.at(6)); assertTrue(!Boxes.has(Boxes.take(it, s), s)) }
    }

    @Test
    fun domyslny() {
        val out = Boxes.pack(listOf(
            Boxes.Need(1, "BRAMY", .5f, 3, c(1)), Boxes.Need(2, "TERMOSTATY", .5f, 2, c(3)),
            Boxes.Need(3, "ROLETY", .5f, 5, c(5)), Boxes.Need(4, "CZUJNIKI", .25f, 4, c(9)), Boxes.Need(5, "ŚWIATŁO", .25f, 3, c(14)), Boxes.Need(6, "ZAWORY", .25f, 2, c(18)),
        ))
        check(out)
        assertEquals(start.map { it.copy(items = emptyList()) } + HomeBox(6, "ZAWORY", 0, 8, 4, 2), out.map { it.copy(items = emptyList()) })
        assertEquals(listOf(3, 3, 5, 4, 4), listOf(138, 150, 270, 170, 220).map { Boxes.rowsFor(it) })
    }

    @Test
    fun ikonyIKolejnosc() {
        val want = mapOf("Salon" to "couch", "Łazienka dół" to "bath", "Pokój dzieci" to "baby", "Garaż" to "warehouse", "Wejście i ogród" to "tree", "WC" to "toilet", "Barwy" to "location", "Kotłownia" to "fire", "Pokój" to "bed", "Piętro" to "stairs", "Cokolwiek" to "location", "Hol" to "door", "Dom" to "house", "Pokój dzienny" to "couch")
        for ((n, i) in want) assertEquals(i, roomIcon(n), n)
        assertEquals(listOf("c", "a", "b", "d"), sideOrdered(listOf("a", "b", "c", "d"), listOf("c", "a", "z", "b")) { it })
        assertEquals(listOf("a", "b"), sideOrdered(listOf("a", "b"), emptyList()) { it })
    }

    @Test
    fun rozmiaryKafelkow() {
        val (one, two) = c(1)[0] to c(2)[0]
        val all = listOf(HomeBox(1, "A", 0, 0, 2, 3, listOf(one, two), big = true))
        val sized = Boxes.size(Boxes.size(all, 1, one, TileSize.WIDE), 1, two, TileSize.SMALL)
        assertEquals(mapOf(one to TileSize.WIDE, two to TileSize.SMALL), sized[0].sizes)
        assertEquals(sized, Boxes.read(Boxes.write(sized)))
        assertEquals("1|0|0|2|3|A|c1,c2|d;c1s;c2m|", Boxes.write(sized))
        assertEquals(all, Boxes.read("1|0|0|2|3|A|c1,c2|d|"))                                         // zapis z 0.8.0
        assertEquals(mapOf(two to TileSize.SMALL), Boxes.take(sized, one)[0].sizes)
        assertEquals(mapOf(one to TileSize.WIDE), Boxes.items(sized, 1, listOf(one))[0].sizes)
        assertEquals(mapOf(one to TileSize.WIDE), Boxes.size(sized, 1, two, null)[0].sizes)
        assertEquals(mapOf(one to TileSize.BIG), Boxes.read("1|0|0|2|3|A|c1|;c1d;c9x;zz;|")[0].sizes)
    }

    @Test
    fun wierszeKafelkow() {
        // g = brama, B = duzy, W = szeroki, c = czujnik, cyfry = male
        fun rows(text: String, columns: Int) = tileRows(text.map { TileSpec(it, if (it == 'W') 2 else 1, it in "gBW", it.isDigit()) }, columns)
            .joinToString(" ") { r -> r.joinToString("|") { c -> c.items.joinToString("") + if (c.span > 1) "x${c.span}" else "" } }
        assertEquals("g|B|12 Wx2|B", rows("gB12WB", 3))
        assertEquals("1|2|3 4", rows("1234", 3))
        assertEquals("12|B|B", rows("12BB", 3))
        assertEquals("1|2|3 4|B", rows("1234B", 3))
        assertEquals("g|12|34 5", rows("g12345", 3))
        assertEquals("B|12 W", rows("B12W", 2).replace("x2", ""))
        assertEquals("W 1 2 g", rows("W12g", 1))
        assertEquals("c|1|2 g|c", rows("c12gc", 3))
        assertEquals("", rows("", 3))
        for (n in 1..6) for (t in listOf("gB12WB", "1234567B8W9g", "cc1Wc2B345", "WWW1")) {
            val r = tileRows(t.map { TileSpec(it, if (it == 'W') 2 else 1, it in "gBW", it.isDigit()) }, n)
            assertEquals(t, r.flatten().flatMap { it.items }.joinToString(""))                       // nic nie ginie, kolejnosc zostaje
            check(r.all { row -> row.sumOf { it.span } <= n })
        }
    }
}
