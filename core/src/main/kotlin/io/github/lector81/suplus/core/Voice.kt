package io.github.lector81.suplus.core

import java.text.Normalizer

/** subject = P.SUBJECT_*: kanal, grupa albo scena. */
data class VoiceCommand(val op: Op, val id: Int, val param: Int = 0, val subject: Int = P.SUBJECT_CHANNEL)

/** Co zrobic z wypowiedzianym poleceniem. */
sealed interface VoiceReply {
    /** Wykonaj od razu. note = o czym trzeba jeszcze powiedziec, np. ktore kanaly sa offline. */
    data class Run(val commands: List<VoiceCommand>, val note: String = "") : VoiceReply

    /** Zapytaj na ekranie: bramy, drzwi, zawory i polecenia dla kilku kanalow naraz. */
    data class Confirm(val question: String, val commands: List<VoiceCommand>) : VoiceReply

    /** Pasuje kilka kanalow - niech wybierze uzytkownik. */
    data class Choose(val options: List<Pair<String, VoiceReply>>) : VoiceReply

    /** Odpowiedz na pytanie o stan. */
    data class Answer(val text: String) : VoiceReply

    /** Nic nie wysylaj i powiedz dlaczego. */
    data class Unknown(val text: String) : VoiceReply
}

/**
 * Rozumienie polecen glosowych po polsku. Zasada: lepiej nie zrobic nic niz zrobic cos innego. Kazde slowo polecenia musi byc zrozumiane
 * (czasownik, rodzaj urzadzenia, wartosc albo czesc nazwy kanalu), inaczej polecenie nie jest wykonywane.
 */
class VoiceParser(
    channels: List<ChannelView>, hidden: Set<Int> = emptySet(),
    private val scenes: List<Scene> = emptyList(), private val groups: List<GroupView> = emptyList(), private val asks: Asks = Asks(),
) {
    private val all = channels.filter { it.func != 0 && !it.child && it.id !in hidden }

    /** Czujniki przypisane np. do termostatu: nie da sie nimi sterowac, ale pytanie o otwarte okna musi je objac. */
    private val sensors = channels.filter { it.watchable && it.child && it.id !in hidden }

    private enum class Verb { ON, OFF, OPEN, CLOSE, STOP, SET, WARMER, COLDER }

    /** Rodzaj urzadzenia nazwany w poleceniu. */
    private class Noun(val plural: Boolean, val fits: (ChannelView) -> Boolean)

    fun parse(text: String): VoiceReply {
        heard = Regex("\\p{L}+").findAll(text.lowercase()).map { it.value }.associateBy { words(it).firstOrNull().orEmpty() }
        val words = words(text)
        if (words.isEmpty()) return VoiceReply.Unknown("Nic nie usłyszałem.")
        if ("nie" in words) return VoiceReply.Unknown("Polecenie z „nie” – nic nie wysłano.")
        named(words)?.let { return it }
        if (words[0] in QUESTION) return answer(words.drop(1))
        val reply = channel(words)
        // "uruchom dobranoc": gdy nie ma takiego kanalu, moze to byc cala nazwa sceny albo grupy
        return if (reply is VoiceReply.Unknown) other(words) ?: reply else reply
    }

    private var heard: Map<String, String> = emptyMap()

    /** Slowa tak, jak je wypowiedziano, z polskimi znakami. */
    private fun plain(list: List<String>) = list.joinToString(" ") { heard[it] ?: it }

    // ---- sceny i grupy ----
    /** Nazwy, w ktorych wystapily wszystkie slowa; whole = tylko nazwy wypowiedziane w calosci. */
    private fun <X> find(content: List<String>, from: List<X>, whole: Boolean, name: (X) -> String): List<X> {
        val said = content.filter { it !in FILLER }.ifEmpty { content }
        if (said.isEmpty()) return emptyList()
        val hits = from.mapNotNull { x ->
            val own = nameWords(name(x))
            if (own.isEmpty()) return@mapNotNull null
            val used = said.map { w -> own.indices.maxBy { similarity(w, own[it]) }.takeIf { similarity(w, own[it]) >= SIMILAR } ?: return@mapNotNull null }.toSet()
            x to used.size.toDouble() / own.size
        }
        val top = hits.maxOfOrNull { it.second } ?: return emptyList()
        return if (whole && top < 1.0) emptyList() else hits.filter { it.second == top }.map { it.first }
    }

    private fun <X> choose(list: List<X>, name: (X) -> String, reply: (X) -> VoiceReply): VoiceReply = when {
        list.size == 1 -> reply(list[0])
        list.size > MAX_CHOICES -> VoiceReply.Unknown("Pasuje ${list.size} nazw. Powiedz dokładniej.")
        else -> VoiceReply.Choose(list.map { name(it) to reply(it) })
    }

    /** Polecenie ze slowem "scena" albo "grupa", a takze sama, pelna nazwa sceny. */
    private fun named(words: List<String>): VoiceReply? {
        val at = words.indexOfFirst { it in SCENE || it in GROUP }
        if (at < 0) return scenes.filter { words(it.name) == words }.takeIf { it.isNotEmpty() }?.let { l -> choose(l, Scene::name) { scene(it, Verb.ON) } }
        val scene = words[at] in SCENE
        if (scene && scenes.isEmpty() || !scene && groups.isEmpty()) return null         // slowo moze nalezec do nazwy kanalu
        val before = words.subList(0, at)
        val after = words.subList(at + 1, words.size)
        val verb = before.firstNotNullOfOrNull { VERBS[it] } ?: if (scene) null else after.firstNotNullOfOrNull { VERBS[it] }
        val name = if (after.any { it !in VERBS || scene }) (if (scene || before.any { it in VERBS }) after else after.filter { it !in VERBS }) else before.filter { it !in VERBS }
        if (name.isEmpty()) return VoiceReply.Unknown(if (scene) "Powiedz też nazwę sceny." else "Powiedz też nazwę grupy.")
        val text = plain(name)
        if (scene) return find(name, scenes, false, Scene::name).let { l ->
            if (l.isEmpty()) VoiceReply.Unknown("Nie znam sceny „$text”.") else choose(l, Scene::name) { scene(it, verb ?: Verb.ON) }
        }
        if (verb == null) return VoiceReply.Unknown("Powiedz, co zrobić z grupą, np. „włącz grupę $text”.")
        return find(name, groups, false, GroupView::name).let { l ->
            if (l.isEmpty()) VoiceReply.Unknown("Nie znam grupy „$text”.") else choose(l, GroupView::name) { group(it, verb) }
        }
    }

    private fun other(words: List<String>): VoiceReply? {
        val verb = VERBS[words[0]] ?: return null
        val name = words.drop(1)
        val s = if (verb == Verb.ON || verb == Verb.OFF || verb == Verb.STOP) find(name, scenes, true, Scene::name) else emptyList()
        val g = find(name, groups, true, GroupView::name)
        val all = s.map { "Scena ${it.name}" to scene(it, verb) } + g.map { "Grupa ${it.name}" to group(it, verb) }
        return if (all.isEmpty()) null else choose(all, { it.first }) { it.second }
    }

    private fun scene(s: Scene, verb: Verb): VoiceReply = when (verb) {
        Verb.ON -> listOf(VoiceCommand(Op.A, s.id, subject = P.SUBJECT_SCENE)).let { if (asks.voice(P.SUBJECT_SCENE, s.id, Ask.SCENE)) VoiceReply.Confirm("Uruchomić scenę: ${s.name}?", it) else VoiceReply.Run(it) }
        Verb.OFF, Verb.STOP -> VoiceReply.Run(listOf(VoiceCommand(Op.STOP, s.id, subject = P.SUBJECT_SCENE)))
        else -> VoiceReply.Unknown("Scenę ${s.name} można uruchomić albo przerwać.")
    }

    private fun group(g: GroupView, verb: Verb): VoiceReply {
        if (!g.online) return VoiceReply.Unknown(offlineText(g.name, P.SUBJECT_GROUP))
        val ask = asks.voice(P.SUBJECT_GROUP, g.id, askOfGroup(g.func) ?: Ask.GROUP)
        if (g.kind == Kind.GATE && (verb == Verb.OPEN || verb == Verb.CLOSE)) {
            val plan = gatePlan(g)
            val open = verb == Verb.OPEN
            val list = if (open) plan.closed else plan.open
            // panel nie zna polozenia zadnej bramy: zostaje wspolny impuls, zawsze po potwierdzeniu
            if (plan.open.isEmpty() && plan.closed.isEmpty())
                return VoiceReply.Confirm("Nie znam położenia bram. Wysłać impuls do grupy: ${g.name}?", listOf(VoiceCommand(Op.HOLD, g.id, subject = P.SUBJECT_GROUP)))
            val left = if (plan.skipped.isEmpty()) "" else "Pominięte: ${plan.skipped.joinToString(", ") { "${it.name} (${gateText(it)})" }}."
            if (list.isEmpty()) return VoiceReply.Unknown("Grupa ${g.name}: żadna brama nie jest ${if (open) "zamknięta" else "otwarta"}. $left".trim())
            val run = list.map { VoiceCommand(if (open) Op.A else Op.B, it.id) }
            return if (ask) VoiceReply.Confirm("${if (open) "Otworzyć" else "Zamknąć"}: ${list.joinToString(", ") { it.name }}? $left".trim(), run) else VoiceReply.Run(run, left)
        }
        val op = when (g.kind) {
            Kind.SWITCH, Kind.HVAC -> when (verb) { Verb.ON -> Op.A; Verb.OFF -> Op.B; else -> null }
            Kind.SHUTTER -> when (verb) { Verb.OPEN -> Op.A; Verb.CLOSE -> Op.B; Verb.STOP -> Op.STOP; else -> null }
            Kind.VALVE -> when (verb) { Verb.OPEN -> Op.A; Verb.CLOSE -> Op.B; else -> null }
            Kind.LOCK -> if (verb == Verb.OPEN) Op.A else null
            Kind.GATE, Kind.READONLY -> null
        } ?: return VoiceReply.Unknown("Grupa ${g.name}: tego polecenia nie można tu wykonać.")
        val warning = if (op == Op.A) valveWarning(g.valve) else ""
        val sure = if (warning.isNotEmpty()) 1 else 0                                    // po zalaniu pyta zawsze
        val run = listOf(VoiceCommand(op, g.id, sure, P.SUBJECT_GROUP))
        if (op == Op.STOP || !ask && warning.isEmpty()) return VoiceReply.Run(run)
        val switch = g.kind == Kind.SWITCH || g.kind == Kind.HVAC
        return VoiceReply.Confirm(
            "$warning ${if (op == Op.A) (if (switch) "Włączyć" else "Otworzyć") else if (switch) "Wyłączyć" else "Zamknąć"} grupę: ${g.name}?".trim(),
            run,
        )
    }

    private fun channel(words: List<String>): VoiceReply {
        val verbs = words.mapNotNull { VERBS[it] }.distinct()
        val warmer = verbs.firstOrNull { it == Verb.WARMER || it == Verb.COLDER }
        val verb = when {
            warmer != null && verbs.all { it == warmer || it == Verb.SET } -> warmer
            verbs.size > 1 -> return VoiceReply.Unknown("Powiedz jedno polecenie naraz.")
            verbs.isEmpty() -> null
            else -> verbs[0]
        }
        val value = value(words)
        val rest = value.rest.filter { it !in VERBS }
        val v = verb ?: if (value.degrees != null || value.percent != null) Verb.SET else return unknown()
        if (v == Verb.SET && value.degrees == null && value.percent == null) return VoiceReply.Unknown("Powiedz też wartość, np. „ustaw salon na 21 stopni”.")
        if (value.degrees != null && v != Verb.SET) return unknown()
        if (value.percent != null && v !in setOf(Verb.SET, Verb.OPEN, Verb.CLOSE, Verb.ON)) return unknown()
        if (value.percent != null && value.percent !in 0..100) return VoiceReply.Unknown("Procent musi być od 0 do 100.")

        // "w salonie i kuchni": kazda czesc osobno, rodzaj urzadzenia przechodzi na nastepna
        val parts = split(rest)
        val replies = ArrayList<VoiceReply>()
        var noun: Noun? = if (words.any { it in LIGHT_VERBS }) Noun(false) { it.kind == Kind.SWITCH } else null   // "zapal salon" to nie termostat
        for (p in parts) {
            val r = target(p, v, value, noun)
            if (parts.size > 1 && r !is Found) return r.reply() as? VoiceReply.Unknown ?: VoiceReply.Unknown("Nie wiem, o co chodzi w „${plain(p)}”. Powiedz jedno polecenie naraz.")
            replies += r.reply()
            noun = p.firstNotNullOfOrNull { NOUNS[it] } ?: noun
        }
        if (replies.size == 1) return replies[0]
        // "wylacz salon i piec", gdy piec jest juz wylaczony: reszta polecenia nadal dziala
        val (done, others) = replies.partition { it is VoiceReply.Answer }
        val said = done.joinToString(" ") { (it as VoiceReply.Answer).text }
        if (others.isEmpty()) return VoiceReply.Answer(said)
        val commands = others.flatMap { (it as? VoiceReply.Run)?.commands ?: (it as? VoiceReply.Confirm)?.commands ?: return it }
        return when (val r = confirm(v, value, commands.distinct().map { c -> all.first { it.id == c.id } to c })) {
            is VoiceReply.Run -> r.copy(note = "${r.note} $said".trim())
            is VoiceReply.Confirm -> r.copy(question = "${r.question} $said".trim())
            else -> r
        }
    }

    private fun unknown() = VoiceReply.Unknown("Nie rozumiem polecenia.")

    // ---- wartosci ----
    private class Value(val degrees: Int?, val percent: Int?, val rest: List<String>)

    private fun value(words: List<String>): Value {
        val rest = words.toMutableList()
        val half = rest.indexOf("polowy").let { if (it < 0) rest.indexOf("polowe") else it }
        if (half >= 0) {
            rest.removeAt(half)
            return Value(null, 50, rest)
        }
        val i = rest.indexOfFirst { it.startsWith("stop") && it != "stop" || it == "°" }
        val j = rest.indexOfFirst { it.startsWith("procent") || it == "%" }
        val unit = if (i >= 0) i else j
        if (unit < 1) return Value(null, null, rest)
        // liczba stoi przed jednostka: "21", "21,5", "21 i pol", "dwadziescia jeden i pol"
        var from = unit
        var tenths = 0
        if (from >= 2 && rest[from - 1] == "pol" && rest[from - 2] == "i") {
            tenths = 5
            from -= 2
        }
        var n: Int? = null
        val word = rest[from - 1]
        val num = Regex("(\\d{1,3})(?:[.,](\\d))?").matchEntire(word)
        if (num != null) {
            n = num.groupValues[1].toInt() * 10 + (num.groupValues[2].toIntOrNull() ?: 0) + tenths
            from--
        } else {
            val ones = ONES[word]
            val tens = TENS[word] ?: if (from >= 2 && ones != null && ones < 10) TENS[rest[from - 2]] else null
            if (TENS[word] != null) {
                n = tens!! * 10 + tenths
                from--
            } else if (ones != null) {
                n = ((tens ?: 0) + ones) * 10 + tenths
                from -= if (tens != null) 2 else 1
            }
        }
        if (n == null) return Value(null, null, rest)
        val out = rest.subList(0, from) + rest.subList(unit + 1, rest.size)
        return if (i >= 0) Value(n, null, out) else if (n % 10 != 0) Value(null, null, rest) else Value(null, n / 10, out)
    }

    private fun split(words: List<String>): List<List<String>> {
        val out = ArrayList<List<String>>()
        var part = ArrayList<String>()
        for (w in words) if (w == "i" || w == "oraz") {
            if (part.isNotEmpty()) out += part
            part = ArrayList()
        } else part += w
        if (part.isNotEmpty() || out.isEmpty()) out += part
        return out
    }

    // ---- wybor kanalu ----
    private sealed interface Target { fun reply(): VoiceReply }
    private class Found(val r: VoiceReply) : Target { override fun reply() = r }
    private class Missing(val r: VoiceReply) : Target { override fun reply() = r }

    private fun usable(v: ChannelView, verb: Verb, value: Value): Boolean = when (verb) {
        Verb.ON -> if (value.percent != null) v.kind == Kind.SWITCH && hasSlider(v.func) else v.kind == Kind.SWITCH || v.kind == Kind.HVAC
        Verb.OFF -> v.kind == Kind.SWITCH || v.kind == Kind.HVAC
        Verb.OPEN -> if (value.percent != null) v.kind == Kind.SHUTTER else v.kind in setOf(Kind.GATE, Kind.LOCK, Kind.SHUTTER, Kind.VALVE)
        Verb.CLOSE -> if (value.percent != null) v.kind == Kind.SHUTTER else v.kind in setOf(Kind.GATE, Kind.SHUTTER, Kind.VALVE)
        Verb.STOP -> v.kind == Kind.SHUTTER
        Verb.SET -> if (value.degrees != null) v.kind == Kind.HVAC else hasSlider(v.func)
        Verb.WARMER, Verb.COLDER -> v.kind == Kind.HVAC
    }

    private class Match(val channel: ChannelView, val coverage: Double)

    /** Kanaly, do ktorych pasuja wszystkie slowa; coverage mowi, jaka czesc nazwy kanalu padla w poleceniu. */
    private fun match(content: List<String>, noun: Noun?, from: List<ChannelView>): List<Match> = from.mapNotNull { v ->
        val name = nameWords(v.name)
        val used = HashSet<Int>()
        for (w in content) {
            val best = name.indices.maxByOrNull { similarity(w, name[it]) }
            if (best != null && similarity(w, name[best]) >= SIMILAR) used += best
            else if (NOUNS[w]?.fits?.invoke(v) != true) return@mapNotNull null
        }
        if (noun != null && !noun.fits(v) && content.none { NOUNS[it] != null }) return@mapNotNull null
        val own = name.indices.filter { NOUNS[name[it]]?.fits?.invoke(v) != true || it in used }
        Match(v, if (own.isEmpty()) 1.0 else own.count { it in used }.toDouble() / own.size)
    }

    private fun target(part: List<String>, verb: Verb, value: Value, inherited: Noun?): Target {
        val everything = part.any { it in ALL }
        val content = part.filter { it !in ALL && it !in FILLER }
        val noun = content.firstNotNullOfOrNull { NOUNS[it] } ?: inherited
        if (content.isEmpty() && noun == null) {
            // "cieplej", "ustaw 21 stopni": oczywiste tylko przy jednym termostacie
            val one = all.filter { usable(it, verb, value) }
            if (verb !in setOf(Verb.WARMER, Verb.COLDER) && value.degrees == null || one.isEmpty())
                return Missing(VoiceReply.Unknown("Powiedz, czego dotyczy polecenie."))
            return pick(one.map { Match(it, 1.0) }, false, verb, value)
        }
        val hits = match(content, noun, all.filter { usable(it, verb, value) })
        if (hits.isEmpty()) {
            val other = match(content, noun, all)
            return Missing(
                VoiceReply.Unknown(
                    if (other.isNotEmpty()) "${other.maxBy { it.coverage }.channel.name}: tego polecenia nie można tu wykonać."
                    else "Nie znam kanału „${plain(part)}”."
                )
            )
        }
        val onlyNoun = content.all { NOUNS[it] != null }
        return pick(hits, everything || content.any { NOUNS[it]?.plural == true }, verb, value, exact = !onlyNoun)
    }

    private fun pick(hits: List<Match>, many: Boolean, verb: Verb, value: Value, exact: Boolean = false): Target {
        val list = if (many) hits else {
            val top = hits.maxOf { it.coverage }
            if (exact) hits.filter { it.coverage == top } else hits
        }.map { it.channel }
        if (many && list.size > 1) return Found(group(verb, value, list))
        if (list.size == 1) return Found(single(list[0], verb, value))
        if (list.size > MAX_CHOICES) return Missing(VoiceReply.Unknown("Pasuje ${list.size} kanałów. Powiedz dokładniej, np. dodaj nazwę pomieszczenia."))
        return Missing(VoiceReply.Choose(list.map { v ->
            val twin = list.count { it.name == v.name } > 1
            (if (twin) "${v.name} (${funcName(v.func).lowercase()})" else v.name) to single(v, verb, value)
        }))
    }

    // ---- polecenie dla kanalu ----
    private fun command(v: ChannelView, verb: Verb, value: Value): Pair<VoiceCommand?, String> {
        if (!v.online) return null to offlineText(v.name)
        val no = { why: String -> null to "${v.name}: $why" }
        val p = value.percent
        return when (verb) {
            Verb.ON -> if (p != null) VoiceCommand(Op.SET, v.id, p) to "" else VoiceCommand(Op.A, v.id) to ""
            Verb.OFF -> VoiceCommand(Op.B, v.id) to ""
            Verb.STOP -> VoiceCommand(Op.STOP, v.id) to ""
            Verb.OPEN, Verb.CLOSE -> {
                val open = verb == Verb.OPEN
                when {
                    p != null -> VoiceCommand(Op.SET, v.id, if (open) 100 - p else p) to ""     // SUPLA liczy procent zamkniecia
                    open && v.valve != ValveAlert.NONE -> VoiceCommand(Op.A, v.id, 1) to ""     // 1 = po ostrzezeniu
                    v.kind != Kind.GATE -> VoiceCommand(if (open) Op.A else Op.B, v.id) to ""
                    v.gate == Gate.UNKNOWN -> VoiceCommand(Op.HOLD, v.id) to ""                 // bez czujnika zostaje impuls, po potwierdzeniu
                    v.gate == Gate.PARTIAL -> VoiceCommand(Op.HOLD, v.id) to ""
                    else -> VoiceCommand(if (open) Op.A else Op.B, v.id) to ""
                }
            }

            Verb.SET -> {
                val d = value.degrees
                when {
                    d == null -> VoiceCommand(Op.SET, v.id, p ?: 0) to ""
                    !v.set.ok || v.mode == HvacMode.OFF -> no("termostat jest wyłączony.")
                    d !in setpointRange(v.func) -> setpointRange(v.func).let { no("temperatura musi być od ${it.first / 10} do ${it.last / 10}°.") }
                    else -> VoiceCommand(Op.TEMP, v.id, d) to ""
                }
            }

            Verb.WARMER, Verb.COLDER ->
                if (!v.set.ok || v.mode == HvacMode.OFF) no("termostat jest wyłączony.")
                else VoiceCommand(Op.TEMP, v.id, stepSetpoint(v.func, v.set.lo, if (verb == Verb.WARMER) 5 else -5)) to ""
        }
    }

    private fun risky(v: ChannelView) = v.kind == Kind.GATE || v.kind == Kind.LOCK || v.kind == Kind.VALVE || v.func == 950

    private fun asks(v: ChannelView) = askOf(v.func)?.let { asks.voice(P.SUBJECT_CHANNEL, v.id, it) } ?: false

    private fun single(v: ChannelView, verb: Verb, value: Value): VoiceReply {
        val (c, why) = command(v, verb, value)
        if (c == null) return VoiceReply.Unknown(why)
        // polecenie, ktore niczego nie zmienia: bramy, drzwi, zawory i kanaly z pytaniem zostawiamy w spokoju
        already(v, c.op, c.param)?.let { if (risky(v) || asks(v)) return VoiceReply.Answer("${v.name}: $it.") }
        // zawor po zalaniu i brama o nieznanym polozeniu pytaja zawsze: "zamknij" mogloby otworzyc
        val must = v.kind == Kind.VALVE && c.param == 1 || v.kind == Kind.GATE && c.op == Op.HOLD
        if (c.op == Op.STOP || !must && !asks(v)) return VoiceReply.Run(listOf(c))
        if (!risky(v)) return VoiceReply.Confirm("${what(verb, value)}: ${v.name}?", listOf(c))
        return VoiceReply.Confirm(
            when {
                v.gate == Gate.PARTIAL -> "${v.name}: ${v.state.lowercase()}. Brama może jeszcze jechać, a impuls ją wtedy zatrzyma. Wysłać impuls?"
                c.op == Op.HOLD -> "Wysłać impuls do: ${v.name}?"
                verb == Verb.OPEN -> "${valveWarning(v.valve)} Otworzyć: ${v.name}?".trim()
                else -> "Zamknąć: ${v.name}?"
            },
            listOf(c),
        )
    }

    private fun group(verb: Verb, value: Value, list: List<ChannelView>): VoiceReply {
        // bramy i zawory tylko pojedynczo
        if (list.any { risky(it) }) return VoiceReply.Unknown("Bramami, drzwiami i zaworami steruj pojedynczo. Podaj nazwę.")
        val ready = list.mapNotNull { v -> command(v, verb, value).first?.let { v to it } }
        val away = offlineNames(list)
        if (ready.isEmpty()) return VoiceReply.Unknown(if (away.isNotEmpty() && list.none { it.online }) "Wszystkie te kanały są offline." else "Żaden z tych kanałów nie jest teraz dostępny.")
        return when (val r = confirm(verb, value, ready)) {
            is VoiceReply.Confirm -> if (away.isEmpty()) r else r.copy(question = "${r.question} $away")
            is VoiceReply.Run -> r.copy(note = away)
            else -> r
        }
    }

    private fun confirm(verb: Verb, value: Value, list: List<Pair<ChannelView, VoiceCommand>>): VoiceReply {
        if (list.any { risky(it.first) }) return VoiceReply.Unknown("Bramami, drzwiami i zaworami steruj pojedynczo.")
        val all = if (list.all { it.first.kind == Kind.SHUTTER }) Ask.SHUTTERS else Ask.MANY
        // pytanie wymienia tylko to, co sie zmieni
        val change = list.filter { (v, c) -> already(v, c.op, c.param) == null }
        if (change.isEmpty()) return if (list.any { asks(it.first) }) VoiceReply.Answer(alreadyText(list.map { it.second }, list.map { it.first })) else VoiceReply.Run(list.map { it.second })
        if (verb == Verb.STOP || !asks.voice(all) && list.none { asks(it.first) }) return VoiceReply.Run(list.map { it.second })
        val names = change.take(6).joinToString(", ") { it.first.name } + if (change.size > 6) " i ${change.size - 6} kolejnych" else ""
        return VoiceReply.Confirm("${what(verb, value)}: $names?", list.map { it.second })
    }

    private fun what(verb: Verb, value: Value): String {
        val what = when (verb) {
            Verb.ON -> "Włączyć"
            Verb.OFF -> "Wyłączyć"
            Verb.OPEN -> "Otworzyć"
            Verb.CLOSE -> "Zamknąć"
            Verb.STOP -> "Zatrzymać"
            else -> "Ustawić"
        }
        val to = value.degrees?.let { " na " + fmt("%.1f°", it / 10.0) } ?: value.percent?.let { " na $it%" } ?: ""
        return what + to
    }

    // ---- pytania o stan ----
    private fun answer(words: List<String>): VoiceReply {
        val content = words.filter { it !in FILLER && it !in STATE && it !in QUESTION && it !in ALL }
        val temp = content.any { it.startsWith("temperatur") || it.startsWith("stopni") || it == "cieplo" || it == "zimno" }
        val hum = content.any { it.startsWith("wilgotn") }
        val name = content.filterNot { it.startsWith("temperatur") || it.startsWith("stopni") || it.startsWith("wilgotn") || it == "cieplo" || it == "zimno" }
        if (name.isEmpty() && !temp && !hum) {
            if (words.any { it.startsWith("otwart") }) {
                val open = (all + sensors).filter { canWarn(it.func) && (it.event == Event.ON || it.event == Event.PARTIAL) }
                return VoiceReply.Answer(if (open.isEmpty()) "Nic nie jest otwarte." else "Otwarte: " + open.joinToString(", ") { it.name })
            }
            if (words.any { it.startsWith("swiec") || it.startsWith("wlaczon") }) {
                val on = all.filter { it.kind == Kind.SWITCH && it.online && it.on }
                return VoiceReply.Answer(if (on.isEmpty()) "Nic nie jest włączone." else "Włączone: " + on.joinToString(", ") { it.name })
            }
            return VoiceReply.Unknown("Nie rozumiem pytania.")
        }
        val from = (all + sensors).filter { if (temp) it.temp != null else if (hum) it.hum != null else true }
        val hits = match(name, name.firstNotNullOfOrNull { NOUNS[it] }, from)
        if (hits.isEmpty()) return VoiceReply.Unknown("Nie znam odpowiedzi: „${plain(words)}”.")
        val top = hits.maxOf { it.coverage }
        val list = (if (name.isEmpty()) hits else hits.filter { it.coverage == top }).map { it.channel }
        val lines = list.take(MAX_CHOICES).map { v ->
            v.name + ": " + when {
                !v.online -> "offline"
                temp -> fmt("%.1f °C", v.temp ?: 0.0)
                hum -> fmt("%.0f%%", v.hum ?: 0.0)
                else -> v.state.ifEmpty { "brak danych" }.replaceFirstChar { it.lowercase() }
            }
        }
        return VoiceReply.Answer(lines.joinToString("\n"))
    }

    companion object {
        private const val SIMILAR = 0.62
        const val MAX_CHOICES = 6

        private val FILLER = setOf(
            "w", "we", "na", "do", "z", "ze", "przy", "nad", "pod", "prosze", "teraz", "mi", "to", "ten", "ta", "te", "sie", "u", "od", "jest", "sa", "o",
        )
        private val ALL = setOf("wszystkie", "wszystko", "wszystkich", "wszedzie", "wszystkim", "caly", "cala", "calym", "calej", "domu", "dom")
        private val QUESTION = setOf("czy", "jaka", "jaki", "jakie", "ile", "co", "jak", "sprawdz", "gdzie")
        private val STATE = setOf(
            "otwarta", "otwarte", "otwarty", "zamknieta", "zamkniete", "zamkniety", "wlaczone", "wlaczona", "wlaczony", "wylaczone", "wylaczona",
            "wylaczony", "swieci", "swieca", "cos", "stan", "aktualna", "wynosi",
        )

        private val SCENE = setOf("scena", "scene", "sceny", "scenie", "scen")
        private val GROUP = setOf("grupa", "grupe", "grupy", "grupie")
        private val LIGHT_VERBS = setOf("zapal", "zapalic", "zaswiec", "zaswiecic", "zgas", "zgasic", "pogas", "pogasic")

        private val VERBS: Map<String, Verb> = buildMap {
            fun put(v: Verb, words: String) = words.split(' ').forEach { put(it, v) }
            put(Verb.ON, "wlacz wlaczyc wlaczaj zapal zapalic zaswiec zaswiecic uruchom uruchomic odpal")
            put(Verb.OFF, "wylacz wylaczyc wylaczaj zgas zgasic pogas pogasic")
            put(Verb.OPEN, "otworz otworzyc otwieraj odslon odslonic podnies podniesc rozsun")
            put(Verb.CLOSE, "zamknij zamknac zamykaj zaslon zaslonic opusc opuscic spusc spuscic zasun")
            put(Verb.STOP, "stop zatrzymaj zatrzymac stoj przerwij przerwac")
            put(Verb.SET, "ustaw ustawic nastaw przyciemnij sciemnij rozjasnij zmien")
            put(Verb.WARMER, "cieplej podgrzej")
            put(Verb.COLDER, "chlodniej zimniej ochlodz")
        }

        private val NOUNS: Map<String, Noun> = buildMap {
            fun put(plural: Boolean, words: String, fits: (ChannelView) -> Boolean) = words.split(' ').forEach { put(it, Noun(plural, fits)) }
            val light = { v: ChannelView -> v.kind == Kind.SWITCH && !isPower(v.func) }
            put(false, "swiatlo swiatelko lampe lampa lampke oswietlenie zarowke", light)
            put(true, "swiatla lampy lampki", light)
            val power = { v: ChannelView -> v.func == 130 }
            put(false, "gniazdko gniazdo kontakt wlacznik", power)
            put(true, "gniazdka gniazda kontakty wlaczniki", power)
            put(false, "pompe pompa") { it.func == 960 }
            val shutter = { v: ChannelView -> v.kind == Kind.SHUTTER && v.func != 950 }
            put(false, "rolete roleta zaluzje zaluzja markize markiza zaslone zaslona", shutter)
            put(true, "rolety zaluzji markizy zaslony", shutter)
            val gate = { v: ChannelView -> v.kind == Kind.GATE || v.func == 950 }
            put(false, "brame brama wrota", gate)
            put(true, "bramy", gate)
            put(false, "furtke furtka") { it.func == 10 }
            put(false, "drzwi") { it.func == 90 || it.func == 100 }
            put(false, "okno") { it.func == 115 || it.func == 125 || it.func == 230 }
            put(true, "okna") { it.func == 115 || it.func == 125 || it.func == 230 }
            put(false, "ogrzewanie termostat grzejnik temperature temperatura kaloryfer") { it.kind == Kind.HVAC }
            put(true, "termostaty grzejniki kaloryfery") { it.kind == Kind.HVAC }
            put(false, "zawor") { it.kind == Kind.VALVE }
            put(true, "zawory") { it.kind == Kind.VALVE }
        }

        private val ONES = ("zero jeden dwa trzy cztery piec szesc siedem osiem dziewiec dziesiec jedenascie dwanascie trzynascie czternascie pietnascie " +
            "szesnascie siedemnascie osiemnascie dziewietnascie").split(' ').withIndex().associate { it.value to it.index }
        private val TENS = "dwadziescia trzydziesci czterdziesci piecdziesiat szescdziesiat siedemdziesiat osiemdziesiat dziewiecdziesiat sto"
            .split(' ').withIndex().associate { it.value to (it.index + 2) * 10 }

        /** Male litery, bez polskich znakow i znakow przestankowych; "40%" -> "40", "%". */
        fun words(text: String): List<String> {
            val plain = Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return Regex("\\d+(?:[.,]\\d+)?|[a-z]+|[%°]").findAll(plain).map { it.value }.toList()
        }

        private fun nameWords(name: String) = words(name).filter { it !in FILLER }.ifEmpty { words(name) }

        private val YES = setOf("tak", "potwierdzam", "dobrze", "ok", "okej", "jasne", "wykonaj", "zrob", "pewnie", "dawaj")
        private val NO = setOf("nie", "anuluj", "stop", "rezygnuje", "zostaw", "zaden", "zadna", "zadne")
        private val ORDER = listOf("pierwsz", "drug", "trzeci", "czwart", "piat", "szost")

        /** Pytania o bramy, drzwi i zawory potwierdza sie tylko na ekranie: glos moze przyjsc z telewizora albo zza okna. */
        fun byVoice(r: VoiceReply, channels: List<ChannelView>, groups: List<GroupView>): Boolean {
            fun safe(k: Kind) = k != Kind.GATE && k != Kind.LOCK && k != Kind.VALVE
            fun fine(c: VoiceCommand) = when (c.subject) {
                P.SUBJECT_CHANNEL -> channels.firstOrNull { it.id == c.id }?.let { safe(it.kind) } ?: false
                P.SUBJECT_GROUP -> groups.firstOrNull { it.id == c.id }?.let { safe(kindOf(it.func)) } ?: false
                else -> true
            }
            return when (r) {
                is VoiceReply.Confirm -> r.commands.all(::fine)
                is VoiceReply.Choose -> true                 // sam wybor niczego nie wykonuje, gdy potem trzeba jeszcze potwierdzic
                else -> false
            }
        }

        /** Odpowiedz na pytanie panelu. Unknown = nie zrozumiano, Answer z pustym tekstem = rezygnacja. */
        fun follow(asked: VoiceReply, texts: List<String>): VoiceReply {
            for (t in texts) {
                val w = words(t)
                if (w.isEmpty()) continue
                if (asked is VoiceReply.Choose) pick(asked.options, w)?.let { return it }
                if (w.any { it in NO }) return VoiceReply.Answer("")
                if (asked is VoiceReply.Confirm && w.any { it in YES }) return VoiceReply.Run(asked.commands)
            }
            return VoiceReply.Unknown("Nie zrozumiałem odpowiedzi.")
        }

        /** Jedna, wyraznie najlepsza pozycja: po nazwie albo po numerze. */
        private fun pick(options: List<Pair<String, VoiceReply>>, said: List<String>): VoiceReply? {
            if (said.size <= 3) ORDER.indexOfFirst { o -> said.any { it.startsWith(o) } }.let { n -> if (n >= 0) return options.getOrNull(n)?.second }
            val score = options.map { (name, _) ->
                val own = nameWords(name)
                val hit = said.count { w -> own.any { similarity(w, it) >= SIMILAR } }
                if (hit == 0) 0.0 else hit + hit.toDouble() / own.size / 10       // przy remisie wygrywa nazwa bez reszty
            }
            val top = score.max()
            return if (top > 0 && score.count { it == top } == 1) options[score.indexOf(top)].second else null
        }

        /** Rdzen slowa niezalezny od odmiany: "piętrze" i "piętro", "Tomka" i "Tomek". */
        private fun stem(w: String): String {
            var s = w.replace("rz", "r").replace(Regex("jezdzie$"), "jazd")       // "podjeździe" i "Podjazd"
            if (s.length >= 5 && s[s.length - 2] == 'e' && s.last() in "klcnrt") s = s.dropLast(2) + s.last()
            return s
        }

        /** 1 = to samo slowo, 0 = nic wspolnego. Liczby musza sie zgadzac dokladnie. */
        fun similarity(a: String, b: String): Double {
            val x = ONES[a]?.toString() ?: a
            val y = ONES[b]?.toString() ?: b
            if (x == y) return 1.0
            if (x[0].isDigit() || y[0].isDigit()) return 0.0
            val s = stem(x)
            val t = stem(y)
            val common = s.commonPrefixWith(t).length
            if (common < 3 || (minOf(s.length, t.length) == 3 && maxOf(s.length, t.length) > 5)) return 0.0
            return minOf(0.95, common.toDouble() / maxOf(s.length, t.length))
        }
    }
}
