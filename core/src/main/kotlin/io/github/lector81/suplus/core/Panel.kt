package io.github.lector81.suplus.core

import java.text.Normalizer

/** Zakladki i sekcje ekranu, tak jak w ui.cpp z SupLans. */
enum class Tab(val title: String) {
    HOME("Dom"), GATES("Bramy"), SHUTTERS("Rolety"), CLIMATE("Klimat"), LIGHTS("Światło"), POWER("Włączniki"), SENSORS("Czujniki"), METERS("Liczniki"), OTHER("Inne"), SCENES("Sceny"), GROUPS("Grupy"), PANEL("Panel"),
    /** Lokalizacja z SUPLA Cloud, gdy kanaly sa grupowane wedlug lokalizacji. */
    ROOM(""),
    /** Ekran dodany przez uzytkownika. */
    OWN(""),
    /** Kanaly, ktorych nie ma na zadnej karcie. */
    REST("Pozostałe")
}

enum class Section(val title: String) {
    /** COUNTER: liczniki jako male wiersze, tam gdzie stoja razem z innymi rodzajami; METER: duze kafelki na karcie Liczniki. */
    GATE("BRAMY"), HVAC("TERMOSTATY"), SHUTTER("ROLETY"), SENSOR("CZUJNIKI"), COUNTER("LICZNIKI"), SWITCH("ŚWIATŁO"), POWER("WŁĄCZNIKI"), VALVE("ZAWORY"), TEMP("TEMPERATURA"), METER("LICZNIKI")
}

/** Gniazdka i inne wlaczniki zasilania, pompy, zrodla ciepla. O podziale decyduje funkcja kanalu z SUPLA Cloud, a nie jego ikona. */
fun isPower(func: Int): Boolean = func == 130 || func == 960 || func == 970

/** Kazdy licznik: pradu, wody, gazu, ciepla, impulsow, czasu i ogolnego przeznaczenia. */
fun isMeter(v: ChannelView): Boolean = v.kind == Kind.READONLY && !v.sensorOnly && (v.func == 310 || v.func == 530 || isCounter(v.func) || v.meter != null)

fun tabOf(v: ChannelView): Tab = when (v.kind) {
    Kind.GATE, Kind.LOCK -> Tab.GATES
    Kind.SHUTTER -> Tab.SHUTTERS
    Kind.HVAC -> Tab.CLIMATE
    Kind.SWITCH -> if (isPower(v.func)) Tab.POWER else Tab.LIGHTS
    Kind.VALVE -> Tab.OTHER
    Kind.READONLY -> if (isMeasure(v.func)) Tab.CLIMATE else if (isMeter(v)) Tab.METERS else Tab.SENSORS
}

/** home = czujniki i liczniki jako male wiersze; split = wtedy liczniki maja osobny boks (wszedzie poza Domem). */
fun sectionOf(v: ChannelView, home: Boolean, split: Boolean = false): Section = when (v.kind) {
    Kind.GATE, Kind.LOCK -> Section.GATE
    Kind.HVAC -> Section.HVAC
    Kind.SHUTTER -> Section.SHUTTER
    Kind.SWITCH -> if (isPower(v.func)) Section.POWER else Section.SWITCH
    Kind.VALVE -> Section.VALVE
    Kind.READONLY -> if (home) (if (split && isMeter(v)) Section.COUNTER else Section.SENSOR) else if (isMeter(v)) Section.METER else if (isMeasure(v.func) && !v.sensorOnly) Section.TEMP else Section.SENSOR
}

/** Rodzaje rolet i wejsc: na kartach Rolety i Bramy kazdy ma swoj boks. MAIN = boks z nazwa sekcji. */
enum class Sort(val title: String) {
    MAIN(""), WICKET("FURTKI"), DOOR("DRZWI"),
    VENETIAN("ŻALUZJE"), AWNING("MARKIZY"), CURTAIN("ZASŁONY"), SCREEN("EKRANY"), ROOF("OKNA DACHOWE"), GARAGE("BRAMY ROLOWANE")
}

fun sortOf(func: Int): Sort = when (func) {
    10 -> Sort.WICKET
    90 -> Sort.DOOR
    900, 940 -> Sort.VENETIAN
    910 -> Sort.AWNING
    930 -> Sort.CURTAIN
    920 -> Sort.SCREEN
    115 -> Sort.ROOF
    950 -> Sort.GARAGE
    else -> Sort.MAIN
}

/** Boks na karcie, ktora uklada sie sama. */
data class AutoBox(val section: Section, val sort: Sort = Sort.MAIN) : Comparable<AutoBox> {
    val title get() = sort.title.ifEmpty { section.title }
    val id get() = if (sort == Sort.MAIN) section.ordinal + 1 else 200 + sort.ordinal
    override fun compareTo(other: AutoBox) = compareValuesBy(this, other, { it.section }, { it.sort })
}

fun autoBox(v: ChannelView, home: Boolean, split: Boolean): AutoBox = sectionOf(v, home, split).let { AutoBox(it, if (home) Sort.MAIN else sortOf(v.func)) }

/** Szerokosc boksu obok innych rodzajow na tej samej karcie: male boksy stoja parami. */
fun sortShare(kinds: Int, count: Int): Float = if (kinds > 1 && count <= 4) 0.5f else 1f

/** Kanaly zakladki. Dom pokazuje ulubione, a bez wyboru wszystko do sterowania i kilka czujnikow. */
fun channelsFor(tab: Tab, all: List<ChannelView>, favourites: List<Int>, hidden: Set<Int>): List<ChannelView> {
    if (tab == Tab.HOME && favourites.isNotEmpty()) {
        val byId = all.associateBy { it.id }
        return favourites.filter { it !in hidden }.mapNotNull { byId[it] }
    }
    val shown = all.filter { it.func != 0 && !it.child && it.id !in hidden }
    if (tab != Tab.HOME) return shown.filter { tabOf(it) == tab }
    val control = shown.filter { it.kind != Kind.READONLY }
    return control + shown.filter { it.kind == Kind.READONLY }.take(maxOf(0, 32 - control.size))
}

/** Kolejnosc ustawiona w panelu. Kanaly spoza listy (np. nowe) zostaja na koncu w kolejnosci z serwera. */
fun ordered(all: List<ChannelView>, order: List<Int>): List<ChannelView> {
    if (order.isEmpty()) return all
    val at = order.withIndex().associate { (i, id) -> id to i }
    return all.sortedBy { at[it.id] ?: Int.MAX_VALUE }        // sortowanie jest stabilne
}

/** Tekst do porownywania: male litery bez polskich znakow. */
fun plain(s: String): String = Normalizer.normalize(s.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK }

/** Czy kazde wpisane slowo wystepuje w ktoryms z tekstow; puste zapytanie pasuje do wszystkiego. */
fun matches(query: String, vararg texts: String): Boolean {
    val all = plain(texts.joinToString(" "))
    return plain(query).split(' ').all { it in all }
}

/** Grupa, w ktorej kanal stoi na ekranie: lokalizacja (0 = zakladki wedlug rodzaju) i boks. */
fun groupOf(v: ChannelView, byLocation: Boolean): Pair<Int, AutoBox> = (if (byLocation) v.room?.id ?: 0 else 0) to autoBox(v, byLocation, split = true)

/** Nowa kolejnosc po zamianie kanalu z sasiadem z tej samej grupy: by = -1 wyzej, 1 nizej. */
fun moved(all: List<ChannelView>, order: List<Int>, id: Int, by: Int, byLocation: Boolean): List<Int> {
    val list = ordered(all, order)
    val from = list.indexOfFirst { it.id == id }
    if (from < 0) return order
    val group = groupOf(list[from], byLocation)
    var to = from + by
    while (to in list.indices && (list[to].func == 0 || list[to].child || groupOf(list[to], byLocation) != group)) to += by
    if (to !in list.indices) return order
    val ids = list.map { it.id }.toMutableList()
    ids[from] = ids[to].also { ids[to] = id }
    return ids + (order - ids.toSet())                       // chwilowo niewidoczne kanaly nie traca wpisu
}

/** Lokalizacje z widocznymi kanalami, w kolejnosci z serwera. */
fun roomsOf(all: List<ChannelView>, hidden: Set<Int>): List<Room> =
    all.filter { it.func != 0 && !it.child && it.id !in hidden }.mapNotNull { it.room }.distinctBy { it.id }

fun channelsIn(room: Int, all: List<ChannelView>, hidden: Set<Int>): List<ChannelView> =
    all.filter { it.func != 0 && !it.child && it.id !in hidden && it.room?.id == room }

fun visibleTabs(all: List<ChannelView>, hidden: Set<Int>): Set<Tab> =
    all.filter { it.func != 0 && !it.child && it.id !in hidden }.mapTo(mutableSetOf(Tab.HOME, Tab.PANEL)) { tabOf(it) }

/** Ostrzezenie o otwarciu albo wlaczeniu: ktore kanaly sa otwarte (wlaczone) dluzej niz ustawiony czas. */
class OpenWarn {
    private class Slot(var since: Long = 0, var open: Boolean = false, var known: Boolean = false, var muted: Boolean = false)

    private val slots = LinkedHashMap<Int, Slot>()

    /** Podaje biezacy stan wszystkich pilnowanych kanalow. Event.NONE (brak lacznosci) nie ostrzega, ale czas liczy sie dalej. */
    fun feed(states: Map<Int, Event>, nowSec: Long) {
        slots.keys.retainAll(states.keys)
        for ((id, e) in states) {
            val s = slots.getOrPut(id) { Slot() }
            s.known = e != Event.NONE
            if (!s.known) continue
            val open = e != Event.OFF                        // czesciowo otwarte to tez otwarte
            if (open && !s.open) s.since = nowSec
            if (open != s.open) s.muted = false
            s.open = open
        }
    }

    /** Kanaly do ostrzezenia: ID i liczba minut od otwarcia. */
    fun active(nowSec: Long, limitMin: Int): List<Pair<Int, Long>> =
        slots.filterValues { it.known && it.open && !it.muted && nowSec - it.since >= limitMin * 60L }.map { (id, s) -> id to (nowSec - s.since) / 60 }

    /** Wycisza to, co teraz ostrzega - do zamkniecia i ponownego otwarcia. */
    fun mute(nowSec: Long, limitMin: Int) = active(nowSec, limitMin).forEach { slots.getValue(it.first).muted = true }
}

/** Cisza nocna w minutach od polnocy; moze przechodzic przez polnoc. Rowne godziny = brak ciszy. */
fun inQuiet(now: Int, from: Int, to: Int): Boolean = if (from <= to) now in from until to else now >= from || now < to

/** Czasy do wyboru na suwakach ostrzezen, w minutach. */
val OPEN_TIMES = listOf(1, 2, 3, 5, 10, 15, 20, 30, 45, 60, 90, 120)
val ON_TIMES = listOf(15, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720)

/** Suwak ciszy nocnej: pol godziny na krok, od poludnia do poludnia. */
const val NIGHT_STEPS = 48
fun nightStep(minutes: Int, end: Boolean = false): Int = ((minutes - 720 + 1440) % 1440 / 30).let { if (end && it == 0) NIGHT_STEPS else it }
fun nightMinutes(step: Int): Int = (step * 30 + 720) % 1440

/** Duza postac czujnika tam, gdzie zwykle jest malym wierszem; null = ma tylko mala. */
fun largeOf(v: ChannelView): Section? = if (v.kind != Kind.READONLY) null else sectionOf(v, false).takeIf { it == Section.TEMP || it == Section.METER }

fun sinceText(minutes: Long): String = if (minutes < 60) "od $minutes min" else "od ${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')} min"

/** Dodatnia, gdy a jest nowsza niz b; 1.10.0 > 1.9.0 */
fun compareVersions(a: String, b: String): Int {
    fun parts(s: String) = Regex("\\d+").findAll(s).map { it.value.take(9).toInt() }.toList()
    val x = parts(a)
    val y = parts(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
        if (d != 0) return d
    }
    return 0
}
