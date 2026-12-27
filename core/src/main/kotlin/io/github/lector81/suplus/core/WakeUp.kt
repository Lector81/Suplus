package io.github.lector81.suplus.core

/** Czujniki, ktore moga rozjasnic ekran: ruch, otwarcie i inne dwustanowe. */
fun canWake(func: Int): Boolean = kindOf(func) == Kind.READONLY && canInvert(func)

/** Pilnuje, kiedy wybrany czujnik sie uaktywni. */
class WakeUp {
    private val last = HashMap<Int, Event>()

    /** Wybrany czujnik ruchu nadal go zglasza. Otwarte drzwi sie nie licza. */
    var moving = false
        private set

    /** true = ktorys z [chosen] wlasnie sie uaktywnil. Pierwszy znany stan i przerwa w lacznosci nie sa zmiana. */
    fun feed(list: List<SuplaChannel>, inverted: Set<Int>, chosen: Set<Int>): Boolean {
        last.keys.retainAll(chosen)
        var up = false
        moving = list.any { it.func == 1010 && it.id in chosen && eventOf(it, it.id in inverted) == Event.ON }
        for (c in list) {
            if (c.id !in chosen || !canWake(c.func)) continue
            val e = eventOf(c, c.id in inverted)
            if (e == Event.NONE) continue
            if (last.put(c.id, e) == Event.OFF && e == Event.ON) up = true
        }
        return up
    }
}
