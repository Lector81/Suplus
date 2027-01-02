package io.github.lector81.suplus.core

/** Miejsce kafelka na siatce w boksie: kolumna, rzad, szerokosc i wysokosc w polach. */
data class Spot(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1) {
    val right get() = x + w
    val bottom get() = y + h
    fun hits(o: Spot) = x < o.right && o.x < right && y < o.bottom && o.y < bottom
}

/** Kafelek do ulozenia: [spot] = miejsce wybrane przez uzytkownika albo brak, [w] = szerokosc, gdy miejsca brak, [rows] = ile rzedow zajmie przy danej szerokosci. */
class Want<T>(val item: T, val spot: Spot?, val w: Int = 1, val rows: (Int) -> Int)

/** Siatka kafelkow w boksie. Puste pola zostaja puste, a kafelki nigdy na siebie nie zachodza. */
object Spots {
    const val MAX_ROWS = 60
    /** Rzad i odstep: maly kafelek ma 50, duzy 50 + 10 + 50. */
    const val ROW = 50
    const val GAP = 10

    fun high(rows: Int) = if (rows <= 0) 0 else rows * (ROW + GAP) - GAP
    /** Ile rzedow potrzebuje kafelek o tej wysokosci. */
    fun rowsFor(high: Int) = ((high + GAP + ROW + GAP - 1) / (ROW + GAP)).coerceAtLeast(1)
    fun rows(all: Collection<Spot>) = all.maxOfOrNull { it.bottom } ?: 0

    private val order = compareBy<Spot>({ it.y }, { it.x })
    private fun <T> sorted(all: Map<T, Spot>) = all.entries.sortedWith { a, b -> order.compare(a.value, b.value) }

    /** Kafelki, ktore na siebie zachodza, schodza w dol. [first] zostaje na swoim miejscu. */
    private fun <T> settle(all: Map<T, Spot>, first: T? = null): Map<T, Spot> {
        val out = LinkedHashMap<T, Spot>()
        all[first]?.let { @Suppress("UNCHECKED_CAST") out.put(first as T, it) }
        for ((k, v) in sorted(all)) {
            if (k == first) continue
            var s = v
            while (true) s = s.copy(y = out.values.filter { it.hits(s) }.maxOfOrNull { it.bottom } ?: break)
            out[k] = s
        }
        return out
    }

    /** Pierwsze wolne miejsce od rzedu [from], czytajac od lewej. */
    private fun free(taken: Collection<Spot>, w: Int, h: Int, columns: Int, from: Int = 0): Spot {
        var y = from
        while (true) {
            for (x in 0..columns - w) Spot(x, y, w, h).let { s -> if (taken.none { it.hits(s) }) return s }
            y++
        }
    }

    /**
     * Uklad widoczny w boksie z [columns] kolumnami. Miejsca wybrane przez uzytkownika zostaja, a nowe kafelki staja na koncu.
     * W boksie za waskim na taki uklad kafelki ida po kolei; zapis sie nie zmienia, wiec po poszerzeniu uklad wraca.
     */
    fun <T> place(list: List<Want<T>>, columns: Int): Map<T, Spot> {
        val out = LinkedHashMap<T, Spot>()
        val known = list.filter { it.spot != null }
        fun add(x: Want<T>, w: Int, from: Int) = w.coerceIn(1, columns).let { out[x.item] = free(out.values, it, x.rows(it), columns, from) }
        if (known.all { it.spot!!.right <= columns }) out += settle(known.associate { k -> k.item to k.spot!!.let { it.copy(h = k.rows(it.w)) } })
        else for (k in known.sortedWith { a, b -> order.compare(a.spot!!, b.spot!!) }) add(k, k.spot!!.w, 0)
        val end = out.values.maxOfOrNull { it.y } ?: 0
        for (x in list) if (x.spot == null) add(x, x.w, end)
        return out
    }

    /** Stawia kafelek w polu [to]. Kafelek tej samej wielkosci zamienia sie miejscem, a inne schodza w dol. */
    fun <T> put(all: Map<T, Spot>, item: T, to: Spot, columns: Int): Map<T, Spot> {
        val old = all[item] ?: return all
        val w = to.w.coerceIn(1, columns)
        val s = to.copy(w = w, h = to.h.coerceAtLeast(1), x = to.x.coerceIn(0, columns - w), y = to.y.coerceIn(0, MAX_ROWS))
        if (s == old) return all
        val hit = all.filter { (k, v) -> k != item && v.hits(s) }.entries
        val one = hit.singleOrNull()
        if (one != null && s.w == old.w && s.h == old.h && one.value.w == s.w && one.value.h == s.h) return all + (item to one.value) + (one.key to old)
        return settle(all + (item to s), item)
    }

    /** Ruch strzalka: o jedno pole, a gdy stoi tam inny kafelek, od razu za niego albo przed niego. */
    fun <T> step(all: Map<T, Spot>, item: T, dx: Int, dy: Int, columns: Int): Map<T, Spot> {
        val old = all[item] ?: return all
        val s = old.copy(x = old.x + dx, y = old.y + dy)
        if (s.x < 0 || s.right > columns || s.y < 0) return all
        val hit = all.filter { (k, v) -> k != item && v.hits(s) }.entries.singleOrNull() ?: return put(all, item, s, columns)
        val o = hit.value
        if (dy != 0 && o.x == old.x && o.w == old.w) {
            val next = if (dy > 0) all + (hit.key to o.copy(y = old.y)) + (item to old.copy(y = old.y + o.h)) else all + (item to old.copy(y = o.y)) + (hit.key to o.copy(y = o.y + old.h))
            if (next.values.toList().let { l -> l.indices.none { i -> l.indices.any { it > i && l[i].hits(l[it]) } } }) return next
        }
        return put(all, item, s, columns)
    }
}
