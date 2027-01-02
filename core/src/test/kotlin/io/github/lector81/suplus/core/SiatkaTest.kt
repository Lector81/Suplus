package io.github.lector81.suplus.core

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.random.Random

class SiatkaTest {
    private fun want(k: String, s: Spot? = null, w: Int = 1, h: Int = 1) = Want(k, s, w) { h }
    private fun clean(m: Map<String, Spot>, columns: Int) = m.values.toList().let { l -> l.all { it.x >= 0 && it.y >= 0 && it.right <= columns } && l.indices.none { i -> l.indices.any { it > i && l[i].hits(l[it]) } } }

    @Test fun maleStajaJedenPodDrugim() {
        val m = Spots.place(listOf(want("brama", h = 2), want("a"), want("b"), want("c")), 3)
        assertEquals(mapOf("brama" to Spot(0, 0, 1, 2), "a" to Spot(1, 0), "b" to Spot(2, 0), "c" to Spot(1, 1)), m)
    }

    @Test fun pusteMiejscaZostajaANoweStajeNaKoncu() {
        val m = Spots.place(listOf(want("a", Spot(2, 0)), want("b", Spot(0, 4)), want("nowy")), 3)
        assertEquals(mapOf("a" to Spot(2, 0), "b" to Spot(0, 4), "nowy" to Spot(1, 4)), m)
    }

    @Test fun waskiBoksUkladaPoKolei() {
        val list = listOf(want("c", Spot(1, 3)), want("a", Spot(0, 0, 2), h = 1), want("b", Spot(2, 0)))
        assertEquals(mapOf("a" to Spot(0, 0), "b" to Spot(0, 1), "c" to Spot(0, 2)), Spots.place(list, 1))
        assertEquals(Spot(1, 3), Spots.place(list, 4)["c"])      // szerszy: uklad bez zmian
    }

    @Test fun zamianaIOdsuwanie() {
        val m = mapOf("a" to Spot(0, 0), "b" to Spot(1, 0), "duzy" to Spot(0, 1, 1, 2))
        assertEquals(mapOf("a" to Spot(1, 0), "b" to Spot(0, 0), "duzy" to Spot(0, 1, 1, 2)), Spots.put(m, "a", Spot(1, 0), 3))
        assertEquals(mapOf("duzy" to Spot(1, 0, 1, 2), "a" to Spot(0, 0), "b" to Spot(1, 2)), Spots.put(m, "duzy", Spot(1, 0, 1, 2), 3))
        assertEquals(Spot(2, 5), Spots.put(m, "a", Spot(7, 5), 3)["a"])
    }

    @Test fun strzalkaPrzechodziNadWysokim() {
        val m = mapOf("a" to Spot(0, 0), "duzy" to Spot(0, 1, 1, 2))
        assertEquals(mapOf("a" to Spot(0, 2), "duzy" to Spot(0, 0, 1, 2)), Spots.step(m, "a", 0, 1, 2))
        assertEquals(m, Spots.step(Spots.step(m, "a", 0, 1, 2), "a", 0, -1, 2))
        assertEquals(m, Spots.step(m, "a", -1, 0, 2))
    }

    @Test fun nigdyNieZachodzaNaSiebie() {
        val r = Random(7)
        repeat(300) {
            val columns = r.nextInt(1, 5)
            var m = Spots.place((0 until 9).map { want("k$it", w = r.nextInt(1, 4), h = r.nextInt(1, 5)) }, columns)
            assertTrue(clean(m, columns))
            repeat(20) {
                val k = "k${r.nextInt(9)}"
                m = if (r.nextBoolean()) Spots.step(m, k, r.nextInt(-1, 2), r.nextInt(-1, 2), columns) else Spots.put(m, k, Spot(r.nextInt(-1, 5), r.nextInt(-1, 9), r.nextInt(1, 5), r.nextInt(1, 4)), columns)
                assertTrue(clean(m, columns) && m.size == 9, "$m")
            }
        }
    }

    @Test fun zapis() {
        val a = BoxItem(ItemKind.CHANNEL, 12)
        val b = BoxItem(ItemKind.OWN, 1)
        val box = HomeBox(1, "BOKS", 0, 0, 3, 4, listOf(a, b), big = true, sizes = mapOf(a to TileSize.WIDE), spots = mapOf(a to Spot(1, 2, 2, 2), b to Spot(0, 0)))
        val text = Boxes.write(listOf(box))
        assertEquals(listOf(box), Boxes.read(text))
        // Suplus 0.8.2 czyta z tego pola tylko wpisy zakonczone litera rozmiaru
        assertEquals(listOf("c12s"), text.split('|')[7].split(';').drop(1).filter { it.last() in "mds" })
        assertEquals(emptyMap<BoxItem, Spot>(), Boxes.read("1|0|0|3|4|BOKS|c12|;c12@3.0.2.1;c12@x").single().spots)
        assertEquals(emptyMap<BoxItem, Spot>(), Boxes.take(listOf(box), a).single().spots - b)
        assertEquals(TileSize.WIDE, box.sizeAt(a))
        assertEquals(TileSize.SMALL, box.sizeAt(b))
    }

    @Test fun rzedy() {
        assertEquals(listOf(1, 2, 2, 3, 4, 5), listOf(50, 92, 110, 136, 180, 276).map { Spots.rowsFor(it) })
        assertEquals(170, Spots.high(3))
    }
}
