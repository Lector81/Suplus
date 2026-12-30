package io.github.lector81.suplus.core

/** Czujniki furtki albo drzwi wybrane w panelu; 0 = nie wybrano. open = otwarcie skrzydla, lock = rygiel zamka. */
data class DoorSensors(val open: Int = 0, val lock: Int = 0)

/** Powiazanie, ktorego nie ma w SUPLA: czujnik zamka wybrany w panelu. */
internal const val LOCK_LINK = 100

/** Czujnik dwustanowy, ktory moze pilnowac drzwi. Brama i drzwi z wlasnym sterowaniem odpadaja. */
fun canGuardDoor(func: Int): Boolean = kindOf(func) == Kind.READONLY && canInvert(func) && func !in setOf(1000, 1010, 1030, 1040, 1050, 235, 236, 240, 80)

/** Czujniki do wyboru przy drzwiach [door]: najpierw przypisane do nich w SUPLA, bez tych, ktore naleza do czegos innego. */
fun doorSensors(door: ChannelView, all: List<ChannelView>): List<ChannelView> {
    val mine = door.parts.map { it.id }.toSet()
    return all.filter { it.id != door.id && canGuardDoor(it.func) && (!it.child || it.id in mine) }.sortedBy { it.id !in mine }
}

/**
 * Stan drzwi z czujnikow wybranych w panelu. Zmienia same kanaly, wiec tak samo widza go kafelek, glos, powiadomienia i ostrzezenia.
 * Bez wyboru czujnika otwarcia zostaje ten przypisany w SUPLA, chyba ze wskazano go jako czujnik zamka.
 */
fun withDoors(list: List<SuplaChannel>, doors: Map<Int, DoorSensors>, inverted: Set<Int>): List<SuplaChannel> {
    if (doors.isEmpty()) return list
    val byId = list.associateBy { it.id }
    fun closed(id: Int): Boolean? = byId[id]?.let { eventOf(it, it.id in inverted) }?.let { if (it == Event.NONE) null else it == Event.OFF }
    return list.map { c ->
        val d = doors[c.id]?.takeIf { kindOf(c.func) == Kind.LOCK && (it.open in byId || it.lock in byId) } ?: return@map c
        val open = d.open.takeIf { it in byId } ?: 0
        val lock = d.lock.takeIf { it in byId && it != open } ?: 0
        val links = c.links.filter { it.id != open && it.id != lock } + listOfNotNull(if (open == 0) null else Assigned(open, 0), if (lock == 0) null else Assigned(lock, LOCK_LINK))
        val out = c.copy(links = links, locked = if (lock == 0) null else closed(lock))
        if (open != 0) closed(open).let { s -> out.copy(hasSensor = s != null, sub0 = if (s == null || s == (c.id in inverted)) 0 else 1, sub1 = 0) }
        else if (lock != 0 && byId.getValue(lock).parentId == c.id) out.copy(hasSensor = false)
        else out
    }
}
