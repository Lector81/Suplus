package io.github.lector81.suplus.ui

import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.core.BoxItem
import io.github.lector81.suplus.core.Boxes
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Cards
import io.github.lector81.suplus.core.HomeBox
import io.github.lector81.suplus.core.ItemKind
import io.github.lector81.suplus.core.OwnCard
import io.github.lector81.suplus.core.QUIET_ITEM
import io.github.lector81.suplus.core.Tab
import io.github.lector81.suplus.core.channelsFor
import io.github.lector81.suplus.core.channelsIn
import io.github.lector81.suplus.core.ordered
import io.github.lector81.suplus.core.roomsOf
import io.github.lector81.suplus.core.sideOrdered
import io.github.lector81.suplus.core.visibleTabs

/** Karta, na ktorej stoja boksy: Dom, rodzaj urzadzen, lokalizacja, ekran uzytkownika albo Pozostale. */
internal data class BoxPage(val key: String, val title: String, val tab: Tab, val room: Int = 0) {
    val main get() = tab == Tab.HOME
    /** Uklada sie zawsze sama. */
    val rest get() = tab == Tab.REST
    /** Czujniki, liczniki i termometry jako male wiersze w jednym boksie. */
    val compact get() = main || rest || tab == Tab.ROOM || tab == Tab.OWN
}

internal val HOME_PAGE = BoxPage("dom", Tab.HOME.title, Tab.HOME)
internal val REST_PAGE = BoxPage("REST", Tab.REST.title, Tab.REST)

private fun pageOf(c: OwnCard): BoxPage? = if (c.tab == Tab.SCENES || c.tab == Tab.GROUPS) null else BoxPage(c.key, c.name, c.tab, c.room)

/** Karty, na ktorych mozna cos ustawic. Bez [REST_PAGE], bo tam nic sie nie wklada. */
internal fun pagesOf(ui: UiState): List<BoxPage> = listOf(HOME_PAGE) + when {
    ui.settings.custom -> ui.settings.cards.orEmpty().mapNotNull(::pageOf)
    ui.settings.byLocation -> roomsOf(ui.channels, ui.settings.hidden).map { BoxPage("r${it.id}", it.name, Tab.ROOM, it.id) }
    else -> visibleTabs(ui.channels, ui.settings.hidden).filter { it != Tab.HOME && it != Tab.PANEL && !(it == Tab.METERS && ui.settings.oldSensors) }.sorted().map { BoxPage(it.name, it.title, it) }
}

/** Uklad sprzed 0.8.0 z ustawiona karta Czujniki: liczniki stoja na niej, wiec nie dostaja drugiej karty. */
private val Settings.oldSensors get() = moving && Tab.SENSORS.name in pages

/** null = karta bez boksow: ustawienia, sceny i grupy. */
internal fun pageOf(ui: UiState, tab: Tab, room: Int): BoxPage? = when (tab) {
    Tab.HOME -> HOME_PAGE
    Tab.REST -> REST_PAGE
    Tab.PANEL, Tab.SCENES, Tab.GROUPS -> null
    else -> pagesOf(ui).firstOrNull { it.tab == tab && it.room == room }
}

/** Uklad ustawiony przez uzytkownika; null = karta uklada sie sama. Karty wedlug typu i lokalizacji nie maja wlasnego ukladu: kazda zmiana przechodzi do „Własne”. */
internal fun Settings.layout(p: BoxPage): List<HomeBox>? = when {
    p.main -> boxes
    p.rest -> null
    custom -> pages[p.key].orEmpty()
    moving -> pages[p.key]                                   // uklad sprzed 0.8.0, zanim przejdzie do „Własne”
    else -> null
}

/** Wlacza „Własne” jako kopie tego, co widac teraz. */
internal fun Settings.copied(ui: UiState): Settings {
    val now = ui.copy(settings = copy(custom = false))
    val list = pagesOf(now).filter { !it.main }.map { OwnCard(it.key, Cards.clip(it.title), sideIcons[it.key].orEmpty()) to boxesOf(now, it) }
    val lists = listOfNotNull(Tab.SCENES.takeIf { ui.scenes.isNotEmpty() }, Tab.GROUPS.takeIf { ui.groups.isNotEmpty() }).map { OwnCard(it.name, it.title, sideIcons[it.name].orEmpty()) }
    // kolejnosc zapisana przed 0.8.0 nie zna Licznikow: ich miejsce jest zaraz za Czujnikami
    val order = if (Tab.METERS.name in sideOrder) sideOrder else sideOrder.flatMap { if (it == Tab.SENSORS.name) listOf(it, Tab.METERS.name) else listOf(it) }
    return copy(
        custom = true, moving = false, cards = sideOrdered(list.map { it.first } + lists, order) { it.key },
        pages = list.associate { it.first.key to it.second }, sideOrder = emptyList(), sideIcons = emptyMap(),
    )
}

/** Ustawienia, w ktorych karty mozna zmieniac: „Własne” wlacza sie samo przy pierwszej zmianie. */
internal fun Settings.own(ui: UiState): Settings = if (custom) this else copied(ui)

internal fun Settings.withLayout(ui: UiState, p: BoxPage, list: List<HomeBox>?): Settings =
    if (p.main) copy(boxes = list) else if (p.rest) this else own(ui).let { it.copy(pages = it.pages + (p.key to list.orEmpty())) }

internal fun Settings.withCard(ui: UiState, key: String, f: (OwnCard) -> OwnCard): Settings = own(ui).let { s -> s.copy(cards = s.cards.orEmpty().map { if (it.key == key) f(it) else it }) }
internal fun Settings.withCards(ui: UiState, order: List<String>): Settings = own(ui).let { s -> s.copy(cards = sideOrdered(s.cards.orEmpty(), order) { it.key }) }
internal fun Settings.withoutCard(ui: UiState, key: String): Settings = own(ui).let { s -> s.copy(cards = s.cards.orEmpty().filter { it.key != key }, pages = s.pages - key) }
internal fun Settings.plusCard(ui: UiState, name: String): Settings = own(ui).let { s ->
    val key = Cards.nextKey(s.cards.orEmpty())
    s.copy(cards = s.cards.orEmpty() + OwnCard(key, Cards.clip(name)), pages = s.pages + (key to emptyList()))
}

/** Zostaja tylko Dom i Pozostale. */
internal fun Settings.fresh(): Settings = copy(custom = true, moving = false, cards = emptyList(), pages = emptyMap(), sideOrder = emptyList(), sideIcons = emptyMap())

/** Kanaly nalezace do karty, w ustawionej kolejnosci. */
internal fun ownChannels(ui: UiState, p: BoxPage, hidden: Set<Int> = ui.hidden): List<ChannelView> = ordered(ui.channels, ui.settings.order).let { all ->
    when (p.tab) {
        Tab.ROOM -> channelsIn(p.room, all, hidden)
        Tab.OWN -> emptyList()
        Tab.REST -> loose(ui, hidden)
        else -> channelsFor(p.tab, all, if (p.main) ui.settings.favourites else emptyList(), hidden)
    }
}

/** Kanaly, ktorych nie ma na zadnej karcie. Dom, ktory uklada sie sam, sie nie liczy, bo nikt ich tam nie postawil. */
internal fun loose(ui: UiState, hidden: Set<Int> = ui.hidden): List<ChannelView> {
    val s = ui.settings
    if (!s.custom) return emptyList()
    val placed = HashSet<Int>()
    val lists = pagesOf(ui).map { s.layout(it).orEmpty() }
    for (l in lists) for (b in l) for (i in b.items) if (i.kind == ItemKind.CHANNEL) placed += i.id
    if (s.boxes == null) placed += s.favourites
    return ordered(ui.channels, s.order).filter { it.func != 0 && !it.child && it.id !in hidden && it.id !in placed }
}

/** Kafelek ciszy czeka w Pozostalych, dopoki ktos go nie postawi gdzie indziej. */
internal fun quietLoose(ui: UiState): Boolean = ui.settings.quietTile && pagesOf(ui).none { p -> ui.settings.layout(p)?.let { Boxes.has(it, QUIET_ITEM) } == true }

internal fun hasRest(ui: UiState): Boolean = quietLoose(ui) || loose(ui).isNotEmpty()

/** Przenosi kafelek do boksu na wskazanej karcie; box = null tworzy tam nowy. Z karty, na ktorej stal, znika. */
internal fun moveTo(ui: UiState, s: Settings, item: BoxItem, from: BoxPage?, to: BoxPage, box: Int?, title: String): Settings {
    var out = s
    if (from != null && !from.rest && from != to) out = out.withLayout(ui, from, Boxes.take(out.layout(from) ?: boxesOf(ui, from), item))
    val list = Boxes.take(out.layout(to) ?: boxesOf(ui, to), item)
    val b = list.firstOrNull { it.id == box }
    return out.withLayout(ui, to, if (b != null) Boxes.items(list, b.id, b.items + item) else list + HomeBox(Boxes.nextId(list), Boxes.clip(title), 0, Boxes.rows(list), 2, Boxes.NEW_H, listOf(item)))
}
