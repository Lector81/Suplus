package io.github.lector81.suplus.core

/** Powiadomienie utworzone przez panel na podstawie stanu kanalow. at = czas w milisekundach. */
data class Notice(val at: Long, val channel: Int, val func: Int, val title: String, val text: String, val alarm: Boolean = false)

/** Progi powiadomien: stopnie dla termometrow, waty dla licznikow. */
data class Limit(val low: Int? = null, val high: Int? = null)

/** O czym powiadamiac. on = kanaly, ktorych zmiany stanu interesuja uzytkownika. */
class NoticeRules(val on: (SuplaChannel) -> Boolean, val battery: Boolean, val offline: Boolean, val limits: Map<Int, Limit> = emptyMap())

fun hasLimit(func: Int): Boolean = func == 40 || func == 45 || func == 310 || func == 315

/** Kanaly, przy ktorych mozna wlaczyc powiadomienia o zmianie stanu. */
fun canNotify(func: Int): Boolean = when (kindOf(func)) {
    Kind.GATE, Kind.LOCK, Kind.SWITCH, Kind.VALVE -> true
    Kind.READONLY -> canInvert(func)
    else -> false
}

/** Zalanie i zawory powiadamiaja od razu, pozostale rodzaje wlacza uzytkownik. */
val DEFAULT_NOTICES = setOf(NoticeType.FLOOD, NoticeType.VALVE)

/** Porownuje kolejne stany kanalow i zamienia zmiany na powiadomienia. Pamiec przetrwa ponowne uruchomienie, wiec nic sie nie powtarza. */
class Notices(saved: String = "") {
    private class Memo(var event: Event = Event.NONE, var valve: ValveAlert = ValveAlert.NONE, var low: Boolean = false, var side: Int = 0, var gone: Boolean = false) {
        var since = 0L                                       // brama: od kiedy jest w tym polozeniu
        var early = false                                    // srodkowy czujnik dziala zaraz po ruszeniu: zapamietana kolejnosc czujnikow tej bramy
        var gap = false                                      // byla przerwa w lacznosci, kolejnosc jest niepewna
        var lock: Boolean? = null                            // drzwi: ostatnio znany stan zamka
        var half = false                                     // stoi w polowie, jeszcze o tym nie mowilismy
    }

    private val memos = HashMap<Int, Memo>()
    private val offlineSince = HashMap<Int, Long>()
    private val lastMove = HashMap<Int, Long>()
    private var latest: List<SuplaChannel> = emptyList()

    init {
        for (row in saved.split(';')) {
            val p = row.split(',').mapNotNull { it.toIntOrNull() }
            if (p.size in 6..7) memos[p[0]] = Memo(Event.entries.getOrElse(p[1]) { Event.NONE }, ValveAlert.entries.getOrElse(p[2]) { ValveAlert.NONE }, p[3] == 1, p[4], p[5] == 1).apply { early = p.getOrNull(6) == 1 }
        }
    }

    fun save(): String = memos.entries.joinToString(";") { (id, m) -> "$id,${m.event.ordinal},${m.valve.ordinal},${if (m.low) 1 else 0},${m.side},${if (m.gone) 1 else 0},${if (m.early) 1 else 0}" }

    fun clear() {
        memos.clear()
        offlineSince.clear()
        latest = emptyList()
    }

    fun feed(list: List<SuplaChannel>, inverted: Set<Int>, rules: NoticeRules, now: Long): List<Notice> {
        latest = list
        val out = ArrayList<Notice>()
        val byId = list.associateBy { it.id }
        for (c in list) {
            if (c.func == 0) continue
            val m = memos.getOrPut(c.id) { Memo() }
            fun add(text: String, alarm: Boolean = false) { out += Notice(now, c.id, c.func, c.caption.ifBlank { funcName(c.func) }, text, alarm) }
            c.battery?.let { b ->
                val level = b.level
                val low = b.low || level != null && level <= if (m.low) 25 else 15    // histereza: poziom potrafi sie wahac
                if (low && !m.low && rules.battery) add(if (level != null) "Słaba bateria: $level%." else "Słaba bateria.")
                m.low = low
            }
            if (!c.online) {
                offlineSince.putIfAbsent(c.id, now)
                m.gap = true
                continue
            }
            offlineSince.remove(c.id)
            m.gone = false
            limit(c, m, rules.limits[c.id])?.let { add(it) }
            // czujnik przypisany do bramy jest czescia bramy; zalanie jest wazne zawsze
            if (c.parentId != 0 && c.func != 1000 && !watchable(c, byId[c.parentId]) || !canNotify(c.func)) continue
            val on = rules.on(c)
            val before = m.event
            // brama z dwoma czujnikami zglasza kazde polozenie, przy pozostalych liczy sie tylko otwarte i zamkniete
            val event = eventOf(c, c.id in inverted).let { if (it == Event.PARTIAL && kindOf(c.func) != Kind.GATE) Event.ON else it }
            if (event != Event.NONE) m.event = event
            val stood = now - m.since
            if (event != before) {
                m.since = now
                m.half = event == Event.PARTIAL && before != Event.NONE
                if (before == Event.OFF && !m.gap) m.early = event == Event.PARTIAL
            }
            m.gap = false
            if (kindOf(c.func) == Kind.VALVE) {
                val alert = valveAlert(c)
                val old = m.valve
                m.valve = alert
                if (!on) continue
                when (alert) {
                    old, ValveAlert.NONE -> if (before != Event.NONE && event != before) add(if (event == Event.ON) "Zawór otwarty." else "Zawór zamknięty.")
                    ValveAlert.FLOOD -> add("Zawór zamknął się z powodu zalania.", true)
                    ValveAlert.MANUAL -> add("Zawór zamknięto ręcznie.")
                    ValveAlert.MOTOR -> add("Problem z silnikiem zaworu.", true)
                }
                continue
            }
            if (kindOf(c.func) == Kind.LOCK) {
                val was = m.lock
                if (c.locked != null) m.lock = c.locked
                // przekrecenie zamka przy zamknietych drzwiach; o samych drzwiach mowi zmiana ponizej
                if (on && was != null && m.lock != was && event == before) add(stateText(c, c.id in inverted).first + ".")
            }
            if (!on || event == Event.NONE || event == before) continue
            if (c.func == 1000) {
                if (event == Event.ON) add("Wykryto zalanie.", true) else if (before == Event.ON) add("Zalanie ustąpiło.")
                continue
            }
            if (before == Event.NONE) continue                                  // pierwszy znany stan nie jest zmiana
            when (kindOf(c.func)) {
                Kind.READONLY -> if (event == Event.ON) {
                    if (c.func == 1010) {
                        // czujnik ruchu potrafi zglaszac sie co chwile
                        if (now - (lastMove[c.id] ?: Long.MIN_VALUE / 2) >= MOVE_GAP) add("Wykryto ruch.")
                        lastMove[c.id] = now
                    } else add(if (canWarn(c.func) || c.func == 120) "Otwarte." else "Czujnik został aktywowany.")
                }
                Kind.GATE -> add(
                    if (event != Event.PARTIAL) stateText(c, c.id in inverted).first + "."
                    else if (before == Event.OFF) "Otwiera się."
                    // przy nieznanej kolejnosci czujnik w polowie drogi moze zadzialac jeszcze podczas otwierania
                    else if (m.early || stood >= OPEN_FOR) "Zamyka się." else "Częściowo otwarta.".also { m.half = false },
                )
                else -> add(stateText(c, c.id in inverted).first + ".")
            }
        }
        return out
    }

    private fun limit(c: SuplaChannel, m: Memo, l: Limit?): String? {
        val value = temperature(c) ?: c.meter?.power
        if (l == null || value == null) {
            if (l == null) m.side = 0
            return null
        }
        val degrees = temperature(c) != null
        fun room(t: Int) = if (degrees) 0.5 else maxOf(20.0, t * 0.05)          // powrot dopiero wyraznie ponizej progu
        val side = when {
            l.high != null && value > l.high - (if (m.side == 1) room(l.high) else 0.0) -> 1
            l.low != null && value < l.low + (if (m.side == -1) room(l.low) else 0.0) -> -1
            else -> 0
        }
        if (side == m.side) return null
        m.side = side
        if (side == 0) return null
        val now = if (degrees) fmt("%.1f°", value) else shortPower(value)
        val at = if (degrees) "${if (side == 1) l.high else l.low}°" else "${if (side == 1) l.high else l.low} W"
        return "$now, ${if (side == 1) "powyżej" else "poniżej"} ustawionego progu $at."
    }

    /** Wolane co jakis czas: urzadzenia, ktore od dawna milcza, i bramy, ktore stanely w polowie. */
    fun tick(rules: NoticeRules, now: Long): List<Notice> {
        val half = latest.filter { c -> val m = memos[c.id]; c.online && m != null && m.half && now - m.since >= HALF && rules.on(c) }.map { c ->
            memos.getValue(c.id).half = false
            Notice(now, c.id, c.func, c.caption.ifBlank { funcName(c.func) }, "Nadal częściowo otwarta.")
        }
        if (!rules.offline) return half
        return half + latest.filter { c -> !c.online && c.func != 0 && offlineSince[c.id].let { it != null && now - it >= GONE } && memos[c.id]?.gone == false && (rules.on(c) || c.id in rules.limits) }.map { c ->
            memos.getValue(c.id).gone = true
            Notice(now, c.id, c.func, c.caption.ifBlank { funcName(c.func) }, "Urządzenie jest offline od 10 minut.")
        }
    }

    companion object {
        const val GONE = 10 * 60_000L
        const val HALF = 2 * 60_000L
        const val OPEN_FOR = 60_000L
        const val MOVE_GAP = 5 * 60_000L
        const val KEEP = 1000

        fun write(list: List<Notice>): String = list.joinToString("\n") { n ->
            fun clean(s: String) = s.replace(Regex("[\\t\\n\\r]"), " ")
            "${n.at}\t${n.channel}\t${n.func}\t${if (n.alarm) 1 else 0}\t${clean(n.title)}\t${clean(n.text)}"
        }

        fun read(text: String): List<Notice> = text.lines().mapNotNull { row ->
            val p = row.split('\t')
            val at = p[0].toLongOrNull()
            if (p.size != 6 || at == null) null else Notice(at, p[1].toIntOrNull() ?: 0, p[2].toIntOrNull() ?: 0, p[4], p[5], p[3] == "1")
        }
    }
}
