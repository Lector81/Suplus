package io.github.lector81.suplus.core

/**
 * "już otwarta", gdy kanal jest juz w stanie, o ktory prosi polecenie; null = nie jest albo stanu nie znamy.
 * Samo polecenie i tak wysylamy (poza bramami, drzwiami i zaworami): pozycja rolety jest liczona z czasu i moze sie rozjechac.
 */
fun already(v: ChannelView, op: Op, param: Int = 0): String? {
    if (!v.online) return null
    val a = when (v.func) { 90, 115 -> "te"; 500, 510, 920 -> "ty"; else -> "ta" }
    val open = "już otwar$a"
    val closed = "już zamknię$a"
    return when (v.kind) {
        Kind.GATE, Kind.LOCK -> if (op == Op.A && v.gate == Gate.OPEN) open else if (op == Op.B && v.gate == Gate.CLOSED) closed else null
        Kind.SHUTTER -> when (op) {
            Op.A -> open.takeIf { v.event == Event.ON }
            Op.B -> closed.takeIf { v.event == Event.OFF }
            Op.SET -> "już na tej pozycji".takeIf { v.level == param }
            else -> null
        }
        // zawor domkniety czesciowo nadal mozna zamknac
        Kind.VALVE -> if (op == Op.A && v.event == Event.ON) open else if (op == Op.B && v.event == Event.OFF && '%' !in v.state) closed else null
        Kind.SWITCH -> when (op) {
            Op.A -> "już włączone".takeIf { v.on }
            Op.B -> "już wyłączone".takeIf { !v.on }
            Op.SET -> "już ustawione na $param%".takeIf { v.level == param }
            else -> null
        }
        Kind.HVAC -> when (op) {
            Op.A -> "już włączony".takeIf { v.event == Event.ON }
            Op.B -> "już wyłączony".takeIf { v.event == Event.OFF }
            Op.TEMP -> ("już ustawiony na " + fmt("%.1f°", param / 10.0).replace(",0°", "°")).takeIf { v.set.ok && !v.set.dual && v.set.lo == param }
            else -> null
        }
        Kind.READONLY -> null
    }
}

/** "wszystko już otwarte", gdy caly sklad grupy jest juz w zadanym stanie; null = przynajmniej jeden kanal sie zmieni. */
fun allAlready(list: List<ChannelView>, op: Op): String? {
    if (list.isEmpty() || list.any { already(it, op) == null }) return null
    val power = list.all { it.kind == Kind.SWITCH || it.kind == Kind.HVAC }
    return when (op) {
        Op.A -> if (power) "wszystko już włączone" else "wszystko już otwarte"
        Op.B -> if (power) "wszystko już wyłączone" else "wszystko już zamknięte"
        else -> null
    }
}

/** Brama w polowie drogi: to samo ostrzezenie po dotknieciu i po poleceniu glosowym. */
const val HALF_OPEN = "Częściowo otwarta. Brama może jeszcze jechać, a impuls ją wtedy zatrzyma. Gdy stoi, impuls ją otworzy albo zamknie."

/** Zdanie o kanalach, ktore juz sa w zadanym stanie, np. "Salon: już włączone." Przy wielu kanalach tylko wtedy, gdy dotyczy wszystkich. */
fun alreadyText(commands: List<VoiceCommand>, channels: List<ChannelView>): String {
    val list = commands.filter { it.subject == P.SUBJECT_CHANNEL }.mapNotNull { c -> channels.firstOrNull { it.id == c.id }?.let { it to c } }
    val done = list.mapNotNull { (v, c) -> already(v, c.op, c.param)?.let { v.name to it } }
    if (done.isEmpty()) return ""
    if (done.size <= 3) return done.joinToString(" ") { (name, what) -> "$name: $what." }
    if (done.size < list.size) return ""
    return when (list[0].second.op) {
        Op.A -> if (list[0].first.kind == Kind.SWITCH || list[0].first.kind == Kind.HVAC) "Wszystko już włączone." else "Wszystko już otwarte."
        Op.B -> if (list[0].first.kind == Kind.SWITCH || list[0].first.kind == Kind.HVAC) "Wszystko już wyłączone." else "Wszystko już zamknięte."
        else -> "Wszystko już ustawione."
    }
}
