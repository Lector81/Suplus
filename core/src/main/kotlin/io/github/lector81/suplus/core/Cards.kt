package io.github.lector81.suplus.core

/**
 * Karta w ukladzie "Wlasne". Klucz mowi, skad jest: nazwa zakladki ("LIGHTS"), lokalizacja ("r5") albo ekran dodany przez uzytkownika ("w3").
 * icon = nazwa z bazy ikon, pusta = domyslna dla tej karty.
 */
data class OwnCard(val key: String, val name: String, val icon: String = "") {
    val tab: Tab get() = when {
        number('r') != null -> Tab.ROOM
        number('w') != null -> Tab.OWN
        else -> Tab.entries.firstOrNull { it.name == key } ?: Tab.OWN
    }
    val room: Int get() = number('r') ?: number('w') ?: 0
    private fun number(c: Char) = key.takeIf { it.startsWith(c) }?.drop(1)?.toIntOrNull()
}

object Cards {
    fun clip(name: String) = Boxes.clip(name).take(30)
    fun nextKey(all: List<OwnCard>) = "w${(all.filter { it.tab == Tab.OWN }.maxOfOrNull { it.room } ?: 0) + 1}"

    fun write(all: List<OwnCard>): String = all.joinToString("\n") { "${it.key}|${clip(it.name)}|${it.icon}" }
    fun read(text: String): List<OwnCard> = text.split('\n').mapNotNull { row ->
        val p = row.split('|')
        val card = OwnCard(p[0], p.getOrElse(1) { "" }, p.getOrElse(2) { "" })
        card.takeIf { p.size == 3 && Regex("[rw]\\d{1,9}|[A-Z]{3,12}").matches(p[0]) && (p[0][0] in "rw" || card.tab != Tab.OWN && card.tab != Tab.HOME && card.tab != Tab.PANEL && card.tab != Tab.REST) }
    }.distinctBy { it.key }
}

/** Rodzaj urzadzen, ktorymi mozna sterowac calym boksem naraz; null = w boksie jest cos innego albo za malo kanalow. */
enum class Many(val on: String, val off: String) { GATES("Otwórz", "Zamknij"), SHUTTERS("Otwórz", "Zamknij"), LIGHTS("Włącz", "Wyłącz"), POWER("Włącz", "Wyłącz"), VALVES("Otwórz", "Zamknij") }

fun manyOf(list: List<ChannelView>): Many? {
    if (list.size < 2) return null
    return list.map { v ->
        when (v.kind) {
            Kind.GATE -> Many.GATES
            Kind.SHUTTER -> Many.SHUTTERS
            Kind.SWITCH -> if (isPower(v.func)) Many.POWER else Many.LIGHTS
            Kind.VALVE -> Many.VALVES
            else -> null                                     // furtki, drzwi, termostaty i czujniki
        }
    }.distinct().singleOrNull()
}

/** Bramy, ktore polecenie ma ruszyc: tylko te, o ktorych czujnik mowi, ze sa w przeciwnym polozeniu. Reszta moglaby pojechac w zla strone. */
fun gatesToMove(list: List<ChannelView>, open: Boolean): List<ChannelView> = list.filter { it.online && it.gate == if (open) Gate.CLOSED else Gate.OPEN }
