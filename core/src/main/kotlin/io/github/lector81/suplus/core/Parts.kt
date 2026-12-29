package io.github.lector81.suplus.core

/** Powiazanie z SUPLA Cloud: kanal [id] jest przypisany do innego; type jak w protokole. */
data class Assigned(val id: Int, val type: Int)

enum class PartRole { MAIN, AUX, PUMP, SOURCE, SENSOR }

/**
 * Kanal przypisany do innego, pokazywany na jego kafelku. active = pracuje, jest otwarty albo zglasza alarm; gdy [online] = false, stan jest nieznany.
 */
data class Part(
    val id: Int, val role: PartRole, val func: Int, val name: String, val label: String,
    val online: Boolean, val active: Boolean, val state: String, val temp: Double?, val battery: Battery?,
) {
    val flood: Boolean get() = func == 1000
}

private fun roleOf(type: Int): PartRole? = when (type) {
    P.RELATION_MAIN_THERMOMETER -> PartRole.MAIN
    in 5..8 -> PartRole.AUX
    P.RELATION_PUMP -> PartRole.PUMP
    P.RELATION_SOURCE -> PartRole.SOURCE
    0, 1, 2, LOCK_LINK -> PartRole.SENSOR
    else -> null
}

/** Krotki podpis na kafelek; pelna nazwa jest w okienku. */
private fun labelOf(type: Int, func: Int): String = when (type) {
    5 -> "Podłoga"
    6 -> "Woda"
    7 -> "Grzanie"
    8 -> "Chłodzenie"
    P.RELATION_PUMP -> "Pompa"
    P.RELATION_SOURCE -> "Źródło"
    LOCK_LINK -> "Zamek"
    else -> when (func) {
        50, 100 -> "Drzwi"
        60, 70 -> "Brama"
        120, 125, 230 -> "Okno"
        else -> "Czujnik"
    }
}

private fun partOf(v: ChannelView, type: Int): Part? {
    val role = roleOf(type) ?: return null
    val active = v.online && (if (role == PartRole.PUMP || role == PartRole.SOURCE) v.on else v.event == Event.ON)
    val state = if (!v.online) "Offline" else if (role == PartRole.PUMP || role == PartRole.SOURCE) (if (active) "Pracuje" else "Nie pracuje") else v.state
    return Part(v.id, role, v.func, v.name, labelOf(type, v.func), v.online, active, state, v.temp, v.battery)
}

/** Dolacza przypisane kanaly do glownych, a termostaty podrzedne ustawia zaraz za ich glownym. */
internal fun withParts(list: List<SuplaChannel>, views: List<ChannelView>): List<ChannelView> {
    if (list.all { it.links.isEmpty() && it.masterId == 0 }) return views
    val byId = views.associateBy { it.id }
    val all = list.zip(views).map { (c, v) ->
        if (c.links.isEmpty() && c.masterId == 0) v
        else v.copy(parts = c.links.mapNotNull { l -> byId[l.id]?.let { partOf(it, l.type) } }.sortedBy { it.role }, master = byId[c.masterId]?.name)
    }
    val slaves = list.zip(all).filter { (c, _) -> c.masterId in byId }.groupBy({ it.first.masterId }, { it.second })
    if (slaves.isEmpty()) return all
    val out = LinkedHashMap<Int, ChannelView>()
    fun put(v: ChannelView) {
        if (out.putIfAbsent(v.id, v) == null) slaves[v.id]?.forEach(::put)
    }
    for ((c, v) in list.zip(all)) if (c.masterId !in byId) put(v)
    all.forEach(::put)                                       // termostaty wskazujace na siebie nawzajem
    return out.values.toList()
}
