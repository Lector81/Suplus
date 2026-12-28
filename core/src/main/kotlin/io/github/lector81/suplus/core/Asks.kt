package io.github.lector81.suplus.core

/** O co panel moze zapytac przed wykonaniem. touch, voice = ustawienie domyslne; touch = null: dotykiem to nie wystepuje. */
enum class Ask(val title: String, val hint: String, val touch: Boolean?, val voice: Boolean) {
    GATE("Bramy", "", true, true),
    LOCK("Furtki i drzwi", "", true, true),
    VALVE("Zawory", "", true, true),
    LIGHT("Światła", "Pyta przy włączaniu i wyłączaniu, nie przy zmianie jasności.", false, false),
    POWER("Włączniki", "Gniazdka, pompy i źródła ciepła.", false, false),
    SHUTTER("Rolety", "Także markizy i żaluzje. Zatrzymanie nigdy nie pyta.", false, false),
    HVAC("Termostaty", "", false, false),
    SHUTTERS("Wszystkie rolety naraz", "", true, true),
    MANY("Kilka kanałów naraz", "Np. „zgaś wszystkie światła”.", null, true),
    SCENE("Sceny", "Scena może otworzyć bramę albo drzwi, a panel nie wie, co w niej jest.", false, true),
    GROUP_RISKY("Grupy bram, drzwi i zaworów", "", true, true),
    GROUP("Pozostałe grupy", "", false, false),
}

/** Rodzaj pytania dla kanalu; null = kanalu nie da sie sterowac. Rolowana brama garazowa (950) to dla SUPLA roleta, a dla domu brama. */
fun askOf(func: Int): Ask? = when (kindOf(func)) {
    Kind.GATE -> Ask.GATE
    Kind.LOCK -> Ask.LOCK
    Kind.VALVE -> Ask.VALVE
    Kind.SWITCH -> if (isPower(func)) Ask.POWER else Ask.LIGHT
    Kind.SHUTTER -> if (func == 950) Ask.GATE else Ask.SHUTTER
    Kind.HVAC -> Ask.HVAC
    Kind.READONLY -> null
}

fun askOfGroup(func: Int): Ask? = when (askOf(func)) {
    null -> null
    Ask.GATE, Ask.LOCK, Ask.VALVE -> Ask.GROUP_RISKY
    else -> Ask.GROUP
}

/**
 * Ustawienia potwierdzen. touchFlip i voiceFlip = rodzaje ustawione inaczej niz domyslnie, dlatego nowy rodzaj w kolejnej wersji zaczyna od swojego domyslnego.
 * own = wyjatki: (P.SUBJECT_*, ID) -> pytaj zawsze albo nigdy, dotykiem i glosem.
 */
data class Asks(val touchFlip: Set<Ask> = emptySet(), val voiceFlip: Set<Ask> = emptySet(), val own: Map<Pair<Int, Int>, Boolean> = emptyMap()) {
    fun touch(t: Ask): Boolean = t.touch != null && t.touch != (t in touchFlip)
    fun voice(t: Ask): Boolean = t.voice != (t in voiceFlip)
    fun touch(subject: Int, id: Int, t: Ask): Boolean = own[subject to id] ?: touch(t)
    fun voice(subject: Int, id: Int, t: Ask): Boolean = own[subject to id] ?: voice(t)

    fun withTouch(t: Ask, on: Boolean) = copy(touchFlip = if (t.touch == null || on == t.touch) touchFlip - t else touchFlip + t)
    fun withVoice(t: Ask, on: Boolean) = copy(voiceFlip = if (on == t.voice) voiceFlip - t else voiceFlip + t)
    fun withOwn(subject: Int, id: Int, ask: Boolean?) = copy(own = if (ask == null) own - (subject to id) else own + (subject to id to ask))

    /** Wylacza wszystkie rodzaje; wyjatki zostaja. */
    fun allOff() = copy(touchFlip = Ask.entries.filter { it.touch == true }.toSet(), voiceFlip = Ask.entries.filter { it.voice }.toSet())

    fun save(): String = listOf(touchFlip.joinToString(",") { it.name }, voiceFlip.joinToString(",") { it.name }, own.entries.joinToString(",") { (k, v) -> "${k.first}:${k.second}:${if (v) 1 else 0}" }).joinToString(";")

    companion object {
        fun load(text: String): Asks {
            val p = text.split(';')
            fun types(i: Int) = p.getOrElse(i) { "" }.split(',').mapNotNull { n -> Ask.entries.firstOrNull { it.name == n } }.toSet()
            val own = p.getOrElse(2) { "" }.split(',').mapNotNull { row ->
                val n = row.split(':').map { it.toIntOrNull() ?: return@mapNotNull null }
                if (n.size == 3) (n[0] to n[1]) to (n[2] == 1) else null
            }.toMap()
            return Asks(types(0), types(1), own)
        }
    }
}

/** Co zrobic z grupa bram: kazda osobno, bo wspolny impuls ruszylby je w rozne strony. skipped = bez czujnika, uchylone i offline. */
class GatePlan(val open: List<ChannelView>, val closed: List<ChannelView>, val skipped: List<ChannelView>)

fun gatePlan(g: GroupView): GatePlan {
    val (live, dead) = g.members.partition { it.online && (it.gate == Gate.OPEN || it.gate == Gate.CLOSED) }
    return GatePlan(live.filter { it.gate == Gate.OPEN }, live.filter { it.gate == Gate.CLOSED }, dead)
}

/** Stan bramy w oknie grupy. */
fun gateText(v: ChannelView): String = when {
    !v.online -> "offline"
    v.gate == Gate.OPEN -> "otwarta"
    v.gate == Gate.CLOSED -> "zamknięta"
    v.gate == Gate.PARTIAL -> "uchylona"
    else -> "bez czujnika"
}
