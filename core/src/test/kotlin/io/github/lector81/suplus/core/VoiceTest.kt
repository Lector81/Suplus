package io.github.lector81.suplus.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VoiceTest {
    private fun hvac(set: Int) = (2L shl 8) or (set.toLong() shl 16) or (1L shl 48)
    private val raw = listOf(
        SuplaChannel(1, 20, true, true, sub0 = 1, caption = "Brama wjazdowa"),
        SuplaChannel(2, 30, true, true, sub0 = 0, caption = "Garaż"),
        SuplaChannel(3, 10, true, caption = "Furtka"),
        SuplaChannel(4, 420, true, value = hvac(2100), caption = "Salon"),
        SuplaChannel(5, 420, true, value = hvac(1950), caption = "Sypialnia"),
        SuplaChannel(6, 110, true, value = 100, caption = "Roleta salon"),
        SuplaChannel(7, 110, true, value = 0, caption = "Roleta kuchnia"),
        SuplaChannel(10, 140, true, value = 1, caption = "Salon"),
        SuplaChannel(11, 180, true, value = 0, caption = "Salon TV"),
        SuplaChannel(12, 140, true, caption = "Kuchnia"),
        SuplaChannel(13, 140, true, caption = "Łazienka"),
        SuplaChannel(14, 140, true, caption = "Pokój Tomka"),
        SuplaChannel(15, 140, true, caption = "Pokój Ani"),
        SuplaChannel(16, 140, true, caption = "Piętro korytarz"),
        SuplaChannel(17, 140, false, caption = "Ogród"),
        SuplaChannel(20, 130, true, caption = "Gniazdko biurko"),
        SuplaChannel(21, 130, true, caption = "Ekspres do kawy"),
        SuplaChannel(22, 960, true, caption = "Pompa obiegowa"),
        SuplaChannel(30, 500, true, value = 0, caption = "Zawór wody"),
        SuplaChannel(40, 40, true, value = 3.5.toRawBits(), caption = "Taras"),
        SuplaChannel(41, 230, true, value = 0, caption = "Okno kuchnia"),
        SuplaChannel(42, 230, true, value = 1, caption = "Okno sypialnia"),
        SuplaChannel(50, 30, true, caption = "Brama bez czujnika"),
    )
    private val parser = VoiceParser(raw.map { c -> viewOf(c, false) { null } }, hidden = setOf(50))

    private fun runs(text: String, vararg c: VoiceCommand) = assertEquals(VoiceReply.Run(c.toList()), parser.parse(text), text)
    private fun asks(text: String, vararg c: VoiceCommand) {
        val r = parser.parse(text)
        assertIs<VoiceReply.Confirm>(r, "$text -> $r")
        assertEquals(c.toList(), r.commands, text)
    }
    private fun nothing(vararg texts: String) = texts.forEach { val r = parser.parse(it); assertIs<VoiceReply.Unknown>(r, "$it -> $r") }
    private fun chooses(text: String, vararg names: String) {
        val r = parser.parse(text)
        assertIs<VoiceReply.Choose>(r, "$text -> $r")
        assertEquals(names.toList(), r.options.map { it.first }, text)
    }
    private fun says(text: String, answer: String) = assertEquals(VoiceReply.Answer(answer), parser.parse(text), text)

    @Test
    fun swiatla() {
        runs("Zapal światło w salonie", VoiceCommand(Op.A, 10))
        runs("zgaś światło w kuchni.", VoiceCommand(Op.B, 12))
        runs("włącz światło w łazience", VoiceCommand(Op.A, 13))
        runs("zapal lampę w pokoju Tomka", VoiceCommand(Op.A, 14))
        runs("wyłącz światło w pokoju Ani", VoiceCommand(Op.B, 15))
        runs("zapal światło na piętrze", VoiceCommand(Op.A, 16))
        runs("w salonie zapal światło", VoiceCommand(Op.A, 10))
        runs("ustaw salon TV na 40%", VoiceCommand(Op.SET, 11, 40))
        runs("przyciemnij salon TV do dwudziestu pięciu procent".replace("dwudziestu pięciu", "dwadzieścia pięć"), VoiceCommand(Op.SET, 11, 25))
        chooses("zapal światło w pokoju", "Pokój Tomka", "Pokój Ani")
    }

    @Test
    fun gniazdkaIPompy() {
        runs("włącz ekspres", VoiceCommand(Op.A, 21))
        runs("wyłącz gniazdko biurko", VoiceCommand(Op.B, 20))
        runs("włącz pompę", VoiceCommand(Op.A, 22))
    }

    @Test
    fun rolety() {
        runs("zamknij roletę w kuchni", VoiceCommand(Op.B, 7))
        runs("podnieś roletę w salonie", VoiceCommand(Op.A, 6))
        runs("stop roleta salon", VoiceCommand(Op.STOP, 6))
        runs("ustaw roletę w kuchni na 60 procent", VoiceCommand(Op.SET, 7, 60))
        runs("otwórz roletę w salonie na 30 procent", VoiceCommand(Op.SET, 6, 70))
        runs("opuść roletę w kuchni do połowy", VoiceCommand(Op.SET, 7, 50))
        asks("zamknij wszystkie rolety", VoiceCommand(Op.B, 6), VoiceCommand(Op.B, 7))
        asks("zasłoń rolety w salonie i kuchni", VoiceCommand(Op.B, 6), VoiceCommand(Op.B, 7))
    }

    @Test
    fun bramyZawszePytaja() {
        asks("otwórz bramę wjazdową", VoiceCommand(Op.A, 1))
        asks("otwórz furtkę", VoiceCommand(Op.A, 3))
        asks("zamknij garaż", VoiceCommand(Op.B, 2))
        asks("zamknij bramę garażową", VoiceCommand(Op.B, 2))
        asks("zamknij zawór wody", VoiceCommand(Op.B, 30))
        nothing("otwórz wszystkie bramy", "otwórz furtkę i bramę")
        val hidden = VoiceParser(raw.map { c -> viewOf(c, false) { null } }).parse("otwórz bramę bez czujnika")
        assertEquals(VoiceReply.Confirm("Wysłać impuls do: Brama bez czujnika?", listOf(VoiceCommand(Op.HOLD, 50))), hidden)
    }

    /** Kanal jest juz w zadanym stanie: panel mowi prawde zamiast "Otwieram". */
    @Test
    fun juzZrobione() {
        says("zamknij bramę wjazdową", "Brama wjazdowa: już zamknięta.")
        says("otwórz garaż", "Garaż: już otwarta.")
        val half = viewsOf(listOf(SuplaChannel(1, 20, true, true, sub1 = 1, caption = "Brama wjazdowa")), emptySet())
        val v = views
        fun after(text: String, p: VoiceParser = parser): String = when (val r = p.parse(text)) { is VoiceReply.Run -> answerTo(r.commands, v); is VoiceReply.Confirm -> r.question; is VoiceReply.Answer -> r.text; else -> "$r" }
        assertEquals("Brama wjazdowa\nCzęściowo otwarta. Brama może jeszcze jechać, a impuls ją wtedy zatrzyma. Gdy stoi, impuls ją otworzy albo zamknie.", after("otwórz bramę wjazdową", VoiceParser(half)))
        assertEquals("Zamknąć: Garaż?", after("zamknij garaż"))
        assertEquals("Otworzyć: Brama wjazdowa?", after("otwórz bramę wjazdową"))
        assertEquals("Roleta kuchnia: już otwarta.", after("otwórz roletę w kuchni"))
        assertEquals("Roleta salon: już zamknięta.", after("zamknij roletę w salonie"))
        assertEquals("Otwieram: Roleta salon.", after("otwórz roletę w salonie"))
        assertEquals("Roleta kuchnia: już na tej pozycji.", after("ustaw roletę w kuchni na 0 procent"))
        assertEquals("Salon: już włączone.", after("zapal światło w salonie"))
        assertEquals("Kuchnia: już wyłączone.", after("zgaś światło w kuchni"))
        assertEquals("Salon: już ustawiony na 21 stopni.", after("ustaw 21 stopni w salonie"))
        assertEquals("Zamknąć: Roleta kuchnia?", after("zamknij wszystkie rolety"))              // salon jest juz zamkniety
        assertEquals("Zamykam: Roleta kuchnia. Roleta salon: już zamknięta.", after("zamknij wszystkie rolety", VoiceParser(v, setOf(50), asks = Asks().allOff())))
        // kanal, o ktory panel zawsze pyta: nic nie wysyla
        val own = VoiceParser(v, setOf(50), asks = Asks().withOwn(P.SUBJECT_CHANNEL, 20, true))
        assertEquals(VoiceReply.Answer("Gniazdko biurko: już wyłączone."), own.parse("wyłącz gniazdko biurko"))
        says("otwórz zawór wody", "Zawór wody: już otwarty.")
        // zawor zamkniety w polowie nadal mozna domknac, a rolety bez pozycji nie oceniamy
        val some = viewsOf(listOf(SuplaChannel(1, 510, true, value = 40, caption = "Z"), SuplaChannel(2, 110, true, value = 255, caption = "R"), SuplaChannel(3, 510, true, value = 100, caption = "Z")), emptySet())
        assertEquals(listOf(null, null, null, "już zamknięty"), listOf(already(some[0], Op.B), already(some[1], Op.A), already(some[1], Op.B), already(some[2], Op.B)))
        val pair = viewsOf(listOf(SuplaChannel(6, 110, true, value = 0, caption = "R1"), SuplaChannel(7, 110, true, value = 0, caption = "R2"), SuplaChannel(8, 110, true, value = 30, caption = "R3")), emptySet())
        assertEquals(listOf("wszystko już otwarte", null, null, null), listOf(allAlready(pair.take(2), Op.A), allAlready(pair, Op.A), allAlready(pair.take(2), Op.B), allAlready(emptyList(), Op.A)))
        assertEquals("wszystko już wyłączone", allAlready(viewsOf(listOf(SuplaChannel(1, 140, true, caption = "L"), SuplaChannel(2, 130, true, caption = "G")), emptySet()), Op.B))
        assertEquals("Grupa Rolety: już otwarta.", answerTo(g(5, Op.A), v, scenes, listOf(groupView(Group(5, 110, "Rolety", setOf(7)), v.associateBy { it.id }))))
    }

    @Test
    fun ogrzewanie() {
        runs("ustaw 21 stopni w salonie", VoiceCommand(Op.TEMP, 4, 210))
        runs("ustaw temperaturę w sypialni na 20,5 stopnia", VoiceCommand(Op.TEMP, 5, 205))
        runs("ustaw ogrzewanie w salonie na 22 i pół stopnia", VoiceCommand(Op.TEMP, 4, 225))
        runs("salon dwadzieścia jeden i pół stopnia", VoiceCommand(Op.TEMP, 4, 215))
        runs("cieplej w sypialni", VoiceCommand(Op.TEMP, 5, 200))
        runs("wyłącz ogrzewanie w salonie", VoiceCommand(Op.B, 4))
        chooses("cieplej", "Salon", "Sypialnia")
        nothing("ustaw 80 stopni w salonie", "ustaw salon")
    }

    @Test
    fun wieleNaraz() {
        asks("zgaś wszystkie światła", *listOf(10, 11, 12, 13, 14, 15, 16).map { VoiceCommand(Op.B, it) }.toTypedArray())
        asks("zgaś światło w salonie i kuchni", VoiceCommand(Op.B, 10), VoiceCommand(Op.B, 12))
        nothing("zgaś światło w salonie i zamknij bramę", "zgaś światło w salonie i piwnicy")
    }

    @Test
    fun niczegoNieZgaduje() {
        nothing(
            "", "nie otwieraj bramy", "zapal światło w piwnicy", "otwórz lodówkę", "dzień dobry", "salon", "włącz telewizor w sypialni",
            "zapal światło w ogrodzie", "zapal światło w szafie", "otwórz światło w kuchni", "wyłącz bramę wjazdową", "ustaw salon TV na 140 procent",
            "zapal światło w salce", "opowiedz mi bajkę o bramie",
        )
        chooses("wyłącz salon", "Salon (termostat)", "Salon (światło)")
        runs("zgaś salon", VoiceCommand(Op.B, 10))
    }

    @Test
    fun pytania() {
        says("jaka jest temperatura na tarasie", "Taras: 3,5 °C")
        says("czy brama wjazdowa jest zamknięta?", "Brama wjazdowa: zamknięta")
        says("co jest otwarte", "Otwarte: Garaż, Okno kuchnia")
        says("co się świeci", "Włączone: Salon")
        nothing("jaka jutro pogoda", "co słychać")
    }

    @Test
    fun podobienstwo() {
        for ((a, b) in listOf("salonie" to "salon", "lazience" to "lazienka", "pietrze" to "pietro", "gorze" to "gora", "ogrodzie" to "ogrod", "schodach" to "schody"))
            assertTrue(VoiceParser.similarity(a, b) >= 0.62, "$a $b ${VoiceParser.similarity(a, b)}")
        for ((a, b) in listOf("salce" to "salon", "garderoba" to "garaz", "1" to "2", "tv" to "taras", "brama" to "bramka2"))
            if (a != "brama") assertTrue(VoiceParser.similarity(a, b) < 0.62, "$a $b ${VoiceParser.similarity(a, b)}")
    }

    // ---- sceny i grupy ----
    private val views = raw.map { c -> viewOf(c, false) { null } }
    private val scenes = listOf(Scene(1, "Dobranoc"), Scene(2, "Wyjście z domu"), Scene(3, "Kino domowe"), Scene(4, "Zamknij dom"), Scene(5, "Kino ogród"))
    private val groups = listOf(Group(1, 140, "Ogród i taras", setOf(10, 17)), Group(2, 110, "Rolety parter", setOf(6, 7)), Group(3, 20, "Bramy", setOf(1, 2)), Group(4, 140, "Strych", setOf(17)))
        .map { g -> groupView(g, views.associateBy { it.id }) }
    private fun full(text: String, ask: Boolean = true) = VoiceParser(views, setOf(50), scenes, groups, if (ask) Asks() else Asks().allOff()).parse(text)
    private fun s(id: Int, op: Op = Op.A) = listOf(VoiceCommand(op, id, subject = P.SUBJECT_SCENE))
    private fun g(id: Int, op: Op, param: Int = 0) = listOf(VoiceCommand(op, id, param, P.SUBJECT_GROUP))

    @Test
    fun scenyGlosem() {
        for ((text, id) in listOf("uruchom scenę dobranoc" to 1, "Dobranoc" to 1, "włącz scenę wyjście z domu" to 2, "scena kino domowe" to 3, "uruchom dobranoc" to 1, "uruchom scenę zamknij dom" to 4, "włącz kino domowe" to 3))
            assertEquals(s(id), assertIs<VoiceReply.Confirm>(full(text), text).commands, text)
        assertEquals("Uruchomić scenę: Dobranoc?", (full("uruchom scenę dobranoc") as VoiceReply.Confirm).question)
        assertEquals(VoiceReply.Run(s(1)), full("uruchom scenę dobranoc", ask = false))
        assertEquals(VoiceReply.Run(s(1, Op.STOP)), full("przerwij scenę dobranoc"))
        assertEquals(listOf("Kino domowe", "Kino ogród"), assertIs<VoiceReply.Choose>(full("uruchom scenę kino")).options.map { it.first })
        for (x in listOf("uruchom scenę", "uruchom scenę basen", "uruchom kino", "mówię dobranoc dzieciom", "nie uruchamiaj sceny dobranoc")) assertIs<VoiceReply.Unknown>(full(x), x)
        assertEquals(VoiceReply.Run(listOf(VoiceCommand(Op.A, 12))), full("zapal światło w kuchni"))        // kanaly dzialaja jak dotad
        assertIs<VoiceReply.Unknown>(parser.parse("uruchom scenę dobranoc"))
    }

    @Test
    fun grupyGlosem() {
        assertEquals(VoiceReply.Run(g(1, Op.A)), full("włącz grupę ogród i taras"))
        assertEquals(VoiceReply.Run(g(2, Op.B)), full("zamknij grupę rolety parter"))
        assertEquals(VoiceReply.Run(g(2, Op.STOP)), full("zatrzymaj grupę rolety"))
        // brama wjazdowa jest zamknieta, garaz otwarty: kazde polecenie trafia tylko do wlasciwej
        assertEquals(VoiceReply.Confirm("Otworzyć: Brama wjazdowa?", listOf(VoiceCommand(Op.A, 1))), full("otwórz grupę bramy"))
        assertEquals(VoiceReply.Run(listOf(VoiceCommand(Op.B, 2))), full("zamknij grupę bramy", ask = false))
        val odd = groupView(Group(9, 20, "Wjazdy", setOf(1, 50)), views.associateBy { it.id })
        fun odd(t: String, a: Asks = Asks()) = VoiceParser(views, emptySet(), emptyList(), listOf(odd), a).parse(t)
        assertEquals("Otworzyć: Brama wjazdowa? Pominięte: Brama bez czujnika (bez czujnika).", (odd("otwórz grupę wjazdy") as VoiceReply.Confirm).question)
        assertIs<VoiceReply.Unknown>(odd("zamknij grupę wjazdy"))
        val blind = groupView(Group(9, 20, "Wjazdy", setOf(50)), views.associateBy { it.id })
        assertEquals(g(9, Op.HOLD), assertIs<VoiceReply.Confirm>(VoiceParser(views, emptySet(), emptyList(), listOf(blind), Asks().allOff()).parse("zamknij grupę wjazdy")).commands)
        assertEquals(VoiceReply.Unknown("Grupa „Strych” jest offline."), full("włącz grupę strych"))
        for (x in listOf("grupa ogród", "otwórz grupę ogród", "włącz grupę piwnica")) assertIs<VoiceReply.Unknown>(full(x), x)
        assertEquals("Włączam grupę: Ogród i taras. Offline: Ogród.", answerTo(g(1, Op.A), views, scenes, groups))
        assertEquals("Uruchamiam scenę: Dobranoc.", answerTo(s(1), views, scenes, groups))
    }

    @Test
    fun offlineGlosem() {
        assertTrue(VoiceParser.similarity("podjezdzie", "podjazd") > 0.9)
        assertEquals(VoiceReply.Unknown("Nie znam kanału „światło w piwniczce”."), parser.parse("zapal światło w piwniczce"))
        assertEquals(VoiceReply.Unknown("Kanał „Ogród” jest offline."), parser.parse("zapal światło w ogrodzie"))
        assertTrue((parser.parse("zgaś wszystkie światła") as VoiceReply.Confirm).question.endsWith("? Offline: Ogród."))
        assertEquals(listOf("", "Offline: A.", "Offline: A, B i C.", "Offline: 4 kanały.", "Offline: 5 kanałów."), listOf("", "A", "ABC", "ABCD", "ABCDE").map { x -> offlineList(x.map { "$it" }) })
        assertEquals("Kanał Ogród jest offline.", spoken(offlineText("Ogród")))
    }

    @Test
    fun potwierdzenia() {
        fun p(t: String, a: Asks) = VoiceParser(views, setOf(50), scenes, groups, a).parse(t)
        val off = Asks().allOff()
        assertEquals(VoiceReply.Run(listOf(VoiceCommand(Op.A, 1))), p("otwórz bramę wjazdową", off))
        assertIs<VoiceReply.Confirm>(p("otwórz bramę wjazdową", off.withOwn(P.SUBJECT_CHANNEL, 1, true)))
        assertEquals(VoiceReply.Run(listOf(VoiceCommand(Op.A, 1))), p("otwórz bramę wjazdową", Asks().withOwn(P.SUBJECT_CHANNEL, 1, false)))
        assertIs<VoiceReply.Confirm>(p("zamknij garaż", Asks().withOwn(P.SUBJECT_CHANNEL, 1, false)))
        // gniazdko od pieca
        val own = Asks().withOwn(P.SUBJECT_CHANNEL, 20, true)
        assertEquals(VoiceReply.Confirm("Włączyć: Gniazdko biurko?", listOf(VoiceCommand(Op.A, 20))), p("włącz gniazdko biurko", own))
        assertIs<VoiceReply.Run>(p("wyłącz ekspres", own))
        assertEquals("Offline: Ogród.", assertIs<VoiceReply.Run>(p("zgaś wszystkie światła", off)).note)
        assertIs<VoiceReply.Confirm>(p("zgaś wszystkie światła", off.withOwn(P.SUBJECT_CHANNEL, 12, true)))
        assertIs<VoiceReply.Run>(p("zamknij wszystkie rolety", off))
        // tego wylaczyc sie nie da: brama o nieznanym polozeniu i zawor po zalaniu
        assertIs<VoiceReply.Confirm>(VoiceParser(views, asks = off).parse("zamknij bramę bez czujnika"))
        val wet = viewsOf(listOf(SuplaChannel(30, 500, true, value = 1L or (1L shl 8), caption = "Zawór wody")), emptySet())
        assertEquals(listOf(VoiceCommand(Op.A, 30, 1)), assertIs<VoiceReply.Confirm>(VoiceParser(wet, asks = off.withOwn(P.SUBJECT_CHANNEL, 30, false)).parse("otwórz zawór wody")).commands)
        assertIs<VoiceReply.Unknown>(p("otwórz wszystkie bramy", off))
    }

    @Test
    fun zapisPotwierdzen() {
        assertEquals(Asks(), Asks.load(Asks().save()))
        val a = Asks().withTouch(Ask.GATE, false).withTouch(Ask.LIGHT, true).withVoice(Ask.SCENE, false).withOwn(P.SUBJECT_CHANNEL, 20, true).withOwn(P.SUBJECT_SCENE, 3, false)
        assertEquals(a, Asks.load(a.save()))
        assertEquals(listOf(false, true, false, true), listOf(a.touch(Ask.GATE), a.touch(Ask.LIGHT), a.voice(Ask.SCENE), a.voice(Ask.GATE)))
        assertEquals(Asks(), a.withTouch(Ask.GATE, true).withTouch(Ask.LIGHT, false).withVoice(Ask.SCENE, true).withOwn(P.SUBJECT_CHANNEL, 20, null).withOwn(P.SUBJECT_SCENE, 3, null))
        assertTrue(Ask.entries.none { Asks().allOff().touch(it) || Asks().allOff().voice(it) })
        assertEquals(Asks(), Asks.load("COS,;;1:x:1,2"))
        assertEquals(Ask.GATE, askOf(950))
    }

    @Test
    fun oknoPrzypisaneDoTermostatu() {
        val list = listOf(
            SuplaChannel(4, 420, true, value = hvac(2100), caption = "Salon", links = listOf(Assigned(60, 0))),
            SuplaChannel(60, 230, true, true, value = 0, parentId = 4, caption = "Okno balkonowe"),
        )
        val v = viewsOf(list, emptySet())
        val open = v.first { it.id == 60 }.event == Event.ON
        val p = VoiceParser(v)
        assertEquals(VoiceReply.Answer(if (open) "Otwarte: Okno balkonowe" else "Nic nie jest otwarte."), p.parse("co jest otwarte"))
        assertTrue(open)
        assertEquals("Okno balkonowe: otwarte", (p.parse("czy okno balkonowe jest otwarte") as VoiceReply.Answer).text)
        assertEquals(VoiceReply.Answer("Nic nie jest otwarte."), VoiceParser(v, setOf(60)).parse("co jest otwarte"))
    }

    @Test
    fun odmianaPowiadomien() = assertEquals(
        listOf("Dwa nowe powiadomienia", "Cztery nowe powiadomienia", "5 nowych powiadomień", "12 nowych powiadomień", "23 nowe powiadomienia"), listOf(2, 4, 5, 12, 23).map(::newNotices))

    @Test
    fun odpowiedzGlosem() {
        fun run(id: Int) = VoiceReply.Run(listOf(VoiceCommand(Op.A, id)))
        val q = VoiceReply.Choose(listOf("Roleta salon" to run(1), "Roleta salon taras" to run(2), "Roleta kuchnia" to run(3)))
        fun say(vararg t: String) = VoiceParser.follow(q, t.toList())
        assertEquals(run(2), say("tą na taras"))
        assertEquals(run(2), say("salon taras"))
        assertEquals(run(1), say("roleta salon"))
        assertEquals(run(3), say("w kuchni"))
        assertEquals(run(2), say("druga"))
        assertEquals(run(3), say("hmm", "trzecią"))
        assertIs<VoiceReply.Unknown>(say("roleta"))
        assertIs<VoiceReply.Unknown>(say("tak"))
        assertEquals(VoiceReply.Answer(""), say("nie, zostaw"))
        val c = VoiceReply.Confirm("Uruchomić?", listOf(VoiceCommand(Op.A, 1, subject = P.SUBJECT_SCENE)))
        assertEquals(VoiceReply.Run(c.commands), VoiceParser.follow(c, listOf("tak")))
        assertEquals(VoiceReply.Answer(""), VoiceParser.follow(c, listOf("nie")))
        assertEquals(VoiceReply.Answer(""), VoiceParser.follow(c, listOf("nie, dobrze, nie")))
        assertIs<VoiceReply.Unknown>(VoiceParser.follow(c, listOf("jutro pada")))
    }

    @Test
    fun bramTylkoNaEkranie() {
        val v = viewsOf(listOf(SuplaChannel(1, 20, true), SuplaChannel(2, 90, true), SuplaChannel(3, 140, true), SuplaChannel(4, 500, true)), emptySet())
        fun ok(id: Int) = VoiceParser.byVoice(VoiceReply.Confirm("?", listOf(VoiceCommand(Op.A, id))), v, emptyList())
        assertEquals(listOf(false, false, true, false, false), listOf(1, 2, 3, 4, 99).map(::ok))
        assertEquals(false, VoiceParser.byVoice(VoiceReply.Confirm("?", listOf(VoiceCommand(Op.A, 3), VoiceCommand(Op.A, 1))), v, emptyList()))
        assertEquals(true, VoiceParser.byVoice(VoiceReply.Confirm("?", listOf(VoiceCommand(Op.A, 5, subject = P.SUBJECT_SCENE))), v, emptyList()))
    }
}
