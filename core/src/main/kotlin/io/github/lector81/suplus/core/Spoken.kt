package io.github.lector81.suplus.core

/** Rodzaje kanalow, dla ktorych mozna wlaczyc powiadomienia jednym przyciskiem. */
enum class NoticeType(val title: String) {
    GATE("Bramy i drzwi"), OPENING("Okna i czujniki otwarcia"), MOTION("Ruch"), FLOOD("Zalanie"), VALVE("Zawory"), LIGHT("Światła"), POWER("Włączniki"), SENSOR("Pozostałe czujniki")
}

fun noticeType(func: Int): NoticeType? = when {
    !canNotify(func) -> null
    func == 1000 -> NoticeType.FLOOD
    func == 1010 -> NoticeType.MOTION
    else -> when (kindOf(func)) {
        Kind.GATE, Kind.LOCK -> NoticeType.GATE
        Kind.VALVE -> NoticeType.VALVE
        Kind.SWITCH -> if (isPower(func)) NoticeType.POWER else NoticeType.LIGHT
        else -> if (canWarn(func) || func == 120) NoticeType.OPENING else NoticeType.SENSOR
    }
}

/** Tekst dla glosu: skroty i znaki zamienione na slowa. */
fun spoken(text: String): String = text
    .replace(Regex("(?<![\\d,.])-(?=\\d)"), "minus ")
    .replace(Regex("\\s*°\\s*C?"), " stopni ")
    .replace(Regex("(?<=\\d) kWh\\b"), " kilowatogodzin").replace(Regex("(?<=\\d) kW\\b"), " kilowatów").replace(Regex("(?<=\\d) W\\b"), " watów")
    .replace(Regex("(?<=\\d) min\\b\\.?"), " minut").replace(Regex("(?<=\\d) V\\b"), " woltów")
    .replace(Regex("\\s*%"), " procent").replace(Regex("\\s[–-]\\s"), ", ").replace(Regex("[„”\"]"), "")
    .replace(Regex("\\s+([.,!?])"), "$1").replace(Regex("\\s+"), " ").trim()

/** Nowe powiadomienia do przeczytania: najwazniejsze w calosci, o reszcie tylko liczba. */
fun readAloud(new: List<Notice>, alarmsOnly: Boolean): String {
    val list = if (alarmsOnly) new.filter { it.alarm } else new
    val top = list.lastOrNull { it.alarm } ?: list.lastOrNull() ?: return ""
    val more = if (list.size > 1) " ${newNotices(list.size)}." else ""
    return spoken("${top.title}. ${top.text}$more")
}

/** "Dwa nowe powiadomienia": liczebnik slownie, bo glos czyta sama cyfre w zlym rodzaju. */
fun newNotices(n: Int): String = when {
    n == 1 -> "Jedno nowe powiadomienie"
    n in 2..4 -> "${listOf("Dwa", "Trzy", "Cztery")[n - 2]} nowe powiadomienia"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n nowe powiadomienia"
    else -> "$n nowych powiadomień"
}

/** "Offline: Ogród i Podjazd." Przy wiekszej liczbie sama liczba; puste = wszystkie sa dostepne. */
fun offlineNames(list: List<ChannelView>): String = offlineList(list.filter { !it.online }.map { it.name })

fun offlineList(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> "Offline: ${names[0]}."
    2, 3 -> "Offline: ${names.dropLast(1).joinToString(", ")} i ${names.last()}."
    else -> "Offline: ${names.size} ${if (names.size % 10 in 2..4 && names.size % 100 !in 12..14) "kanały" else "kanałów"}."
}

/** Co powiedziec po wyslaniu polecenia. Mowi, co panel robi, a nie ze urzadzenie juz to zrobilo. */
fun answerTo(commands: List<VoiceCommand>, channels: List<ChannelView>, scenes: List<Scene> = emptyList(), groups: List<GroupView> = emptyList()): String {
    val first = commands.firstOrNull() ?: return ""
    if (first.subject == P.SUBJECT_SCENE) return spoken("${if (first.op == Op.STOP) "Przerywam" else "Uruchamiam"} scenę: ${scenes.firstOrNull { it.id == first.id }?.name ?: return ""}.")
    if (first.subject == P.SUBJECT_GROUP) {
        val g = groups.firstOrNull { it.id == first.id } ?: return ""
        val does = when (first.op) {
            Op.A -> if (g.kind == Kind.SWITCH || g.kind == Kind.HVAC) "Włączam grupę" else "Otwieram grupę"
            Op.B -> if (g.kind == Kind.SWITCH || g.kind == Kind.HVAC) "Wyłączam grupę" else "Zamykam grupę"
            Op.STOP -> "Zatrzymuję grupę"
            else -> "Wysyłam impuls do grupy"
        }
        if (g.members.isNotEmpty() && g.members.all { already(it, first.op, first.param) != null }) {
            val switch = g.kind == Kind.SWITCH || g.kind == Kind.HVAC
            return spoken("Grupa ${g.name}: już ${if (first.op == Op.A) (if (switch) "włączona" else "otwarta") else if (switch) "wyłączona" else "zamknięta"}.")
        }
        return spoken("$does: ${g.name}. ${offlineNames(g.members)}")
    }
    val done = alreadyText(commands, channels)
    val views = commands.mapNotNull { c -> channels.firstOrNull { it.id == c.id && already(it, c.op, c.param) == null } }
    if (views.isEmpty()) return spoken(done)
    val v = views.firstOrNull() ?: return ""
    val shutter = v.kind == Kind.SHUTTER
    val switch = v.kind == Kind.SWITCH || v.kind == Kind.HVAC
    val verb = when (first.op) {
        Op.A -> if (switch) "Włączam" else "Otwieram"
        Op.B -> if (switch) "Wyłączam" else "Zamykam"
        Op.STOP -> "Zatrzymuję"
        Op.SET, Op.TEMP -> "Ustawiam"
        Op.HOLD -> "Wysyłam impuls"
        else -> "Wysyłam polecenie"
    }
    val names = if (views.size <= 3) views.joinToString(", ") { it.name } else "${views.take(2).joinToString(", ") { it.name }} i kolejne, razem ${views.size}"
    val same = commands.all { it.op == first.op && it.param == first.param }
    val to = when {
        !same -> ""
        first.op == Op.TEMP -> ", " + fmt("%.1f°", first.param / 10.0).replace(",0°", "°")
        first.op == Op.SET && shutter -> ", zamknięcie ${first.param}%"
        first.op == Op.SET -> ", ${first.param}%"
        else -> ""
    }
    return spoken("$verb: $names$to. $done".trim())
}
