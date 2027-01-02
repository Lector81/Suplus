package io.github.lector81.suplus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.lector81.suplus.R
import io.github.lector81.suplus.core.Cards
import io.github.lector81.suplus.core.Tab
import io.github.lector81.suplus.core.roomIcon
import io.github.lector81.suplus.core.sideOrdered
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

private val ICONS = mapOf(
    Tab.HOME to { Icons.Home }, Tab.GATES to { Icons.Garage }, Tab.SHUTTERS to { Icons.Blind }, Tab.CLIMATE to { Icons.Thermo },
    Tab.LIGHTS to { Icons.Bulb }, Tab.POWER to { Icons.Plug }, Tab.SENSORS to { Icons.Eye }, Tab.METERS to { Icons.Gauge }, Tab.OTHER to { Icons.Sliders }, Tab.SCENES to { Icons.Play }, Tab.GROUPS to { Icons.Layers }, Tab.REST to { Icons.Question },
)

/** Pozycja lewego paska: zakladka, pomieszczenie albo ekran uzytkownika. */
internal class SideItem(val tab: Tab, val room: Int, val key: String, val name: String, own: String?) {
    /** Ikona z bazy, ktora jest teraz pokazana; null = stala ikona zakladki. */
    val base: String? = own?.takeIf { it in ROOM_ICONS } ?: if (tab == Tab.ROOM || tab == Tab.OWN) roomIcon(name) else null
    val icon: ImageVector get() = base?.let { ROOM_ICONS.getValue(it).value } ?: ICONS.getValue(tab)()
    /** Karte mozna zmienic albo usunac. */
    val fixed get() = tab == Tab.REST
}

internal fun sideItems(ui: UiState): List<SideItem> {
    val s = ui.settings
    val lists = listOfNotNull(Tab.SCENES.takeIf { ui.scenes.isNotEmpty() }, Tab.GROUPS.takeIf { ui.groups.isNotEmpty() })
    val main = if (s.custom) s.cards.orEmpty().filter { (it.tab != Tab.SCENES && it.tab != Tab.GROUPS) || it.tab in lists }.map { SideItem(it.tab, it.room, it.key, it.name, it.icon) }
    else sideOrdered(
        pagesOf(ui).filter { !it.main }.map { SideItem(it.tab, it.room, it.key, it.title, s.sideIcons[it.key]) } + lists.map { SideItem(it, 0, it.name, it.title, s.sideIcons[it.name]) },
        s.sideOrder,
    ) { it.key }
    return if (hasRest(ui)) main + SideItem(Tab.REST, 0, Tab.REST.name, Tab.REST.title, null) else main
}

/** Co jest teraz otwarte przy pasku. */
internal class SideEditor {
    var sorting by mutableStateOf(false)
    var menu by mutableStateOf<Pair<Offset?, String>?>(null)
    var icon by mutableStateOf<String?>(null)
    var adding by mutableStateOf(false)                      // okno z nazwa nowego ekranu
    var rename by mutableStateOf<String?>(null)
    var open by mutableStateOf<String?>(null)                // nowy ekran: przejscie na niego i wybor ikony, gdy tylko sie pojawi
    var root: LayoutCoordinates? = null
}

/** Lewy pasek: logo otwiera ustawienia, Dom jest przypiety, reszta sie przewija. */
@Composable
internal fun SideBar(ui: UiState, tab: Tab, room: Int, items: List<SideItem>, editor: SideEditor, actions: Actions, onTab: (Tab, Int) -> Unit) {
    val rooms = items.any { it.tab == Tab.ROOM || it.tab == Tab.OWN }
    val high = if (rooms) 72 else if (items.size > 8) 64 else 72
    val gap = if (high < 72) 4 else 6
    Row(Modifier.width(96.dp).fillMaxHeight().background(C.Side)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val shape = RoundedCornerShape(14.dp)
            Image(
                painterResource(R.drawable.logo), null,
                Modifier.size(52.dp).ring(shape).then(if (tab == Tab.PANEL) Modifier.border(3.dp, C.Green, shape) else Modifier).clip(shape)
                    .clickable(role = Role.Tab, onClickLabel = "ustawienia") { onTab(Tab.PANEL, 0) }.semantics { contentDescription = "Ustawienia" },
            )
            Spacer(Modifier.height(10.dp))
            SideTab(Icons.Home, Tab.HOME.title, tab == Tab.HOME, high, Modifier.ring(shape).clip(shape).clickable(role = Role.Tab) { onTab(Tab.HOME, 0) })
            Box(Modifier.padding(top = 5.dp).size(60.dp, 2.dp).background(C.Btn))
            SideList(ui, tab, room, items, high, gap, editor, actions, onTab, Modifier.weight(1f))
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF222C33)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideList(ui: UiState, tab: Tab, room: Int, items: List<SideItem>, high: Int, gap: Int, editor: SideEditor, actions: Actions, onTab: (Tab, Int) -> Unit, modifier: Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val scroll = rememberScrollState()
    val pitch = with(LocalDensity.current) { (high + gap).dp.toPx() }
    val view = constraints.maxHeight
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    var held by remember { mutableStateOf<String?>(null) }           // przeciagana ikona
    var at by remember { mutableStateOf(0f) }                        // jej gorna krawedz na liscie
    val list by rememberUpdatedState(items)
    fun save(l: List<String>) = actions.change { it.withCards(ui, l) }
    fun settle() {
        val from = list.indexOfFirst { it.key == held }
        val to = (at / pitch).roundToInt().coerceIn(0, list.count { !it.fixed } - 1)      // Pozostale stoja zawsze na koncu
        if (from >= 0 && from != to) save(list.map { it.key }.toMutableList().apply { add(to, removeAt(from)) })
    }
    // otwarta karta, np. wlasnie dodany ekran, ma byc widoczna na pasku
    LaunchedEffect(tab, room, items.size, view) {
        val i = items.indexOfFirst { it.tab == tab && it.room == room }
        if (i >= 0) { if ((i + 1) * pitch > scroll.value + view) scroll.animateScrollTo(((i + 1) * pitch - view).roundToInt()) else if (i * pitch < scroll.value) scroll.animateScrollTo((i * pitch).roundToInt()) }
    }
    // przy krawedzi lista przewija sie razem z palcem
    LaunchedEffect(held) {
        while (held != null && isActive) {
            val top = at - scroll.value
            val by = if (top < 0) -8f else if (top + pitch > view) 8f else 0f
            if (by != 0f) { at += scroll.scrollBy(by); settle() }
            delay(16)
        }
    }
    Box(Modifier.fillMaxWidth().verticalScroll(scroll).padding(top = 5.dp)) {          // miejsce na obwodke pilota
        Box(Modifier.fillMaxWidth().height((items.size * (high + gap) + 8).dp)) {
            for ((i, x) in items.withIndex()) key(x.key) {
                val lift = held == x.key
                val y by animateDpAsState((i * (high + gap)).dp, label = "miejsce")
                val shape = RoundedCornerShape(14.dp)
                var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val pin = LocalPin.current
                val menu = { pin { editor.menu = place?.let { c -> editor.root?.localPositionOf(c, Offset(c.size.width.toFloat(), 0f)) } to x.key } }
                val press = if (editor.sorting && !keys && !x.fixed) Modifier.pointerInput(x.key, pitch) {
                    detectDragGestures(
                        onDragStart = { held = x.key; at = list.indexOfFirst { it.key == x.key } * pitch },
                        onDragEnd = { held = null }, onDragCancel = { held = null },
                    ) { ch, by -> ch.consume(); at = (at + by.y).coerceIn(0f, (list.size - 1) * pitch); settle() }
                } else if (x.fixed) Modifier.clickable(role = Role.Tab) { onTab(x.tab, x.room) }
                else Modifier.combinedClickable(role = Role.Tab, onLongClickLabel = "zmień ekran, ikonę lub kolejność", onLongClick = {
                    if (ui.settings.layoutLock) actions.say("Układ jest zablokowany. Odblokujesz go w Panel → Wygląd.") else menu()
                }) { onTab(x.tab, x.room) }
                SideTab(
                    x.icon, x.name, !editor.sorting && tab == x.tab && x.room == room, high,
                    Modifier.align(Alignment.TopCenter).zIndex(if (lift) 1f else 0f).offset(y = if (lift) with(LocalDensity.current) { at.toDp() } else y).onGloballyPositioned { place = it }
                        .then(if (lift) Modifier.shadow(10.dp, shape) else Modifier).ring(shape).clip(shape)
                        .background(if (lift) C.Btn else if (editor.sorting) C.Card else C.Side)
                        .then(if (editor.sorting && !x.fixed) Modifier.border(1.5.dp, if (lift) C.Green else C.Blue.copy(alpha = 0.4f), shape) else Modifier).then(press),
                    drag = editor.sorting && !x.fixed,
                )
            }
        }
    }
}

/** Tylko ikona i nazwa: odczyty celowo nie pojawiaja sie na pasku. */
@Composable
private fun SideTab(icon: ImageVector, name: String, on: Boolean, high: Int, modifier: Modifier, drag: Boolean = false) {
    val c = if (on || drag) C.Fg else C.TabOff
    Column(
        modifier.size(84.dp, high.dp).then(if (on) Modifier.background(C.Tile) else Modifier).padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.height(24.dp).widthIn(max = 32.dp), tint = c)
        Txt(name, T.s16.copy(fontSize = 14.sp, lineHeight = 16.sp), c, lines = 2, align = TextAlign.Center)
    }
}

private fun deleteQuestion(x: SideItem, ui: UiState, actions: Actions) = Question(
    "Usunąć ekran ${x.name}?",
    if (x.tab == Tab.SCENES || x.tab == Tab.GROUPS) "${x.name} możesz potem dodać do boksu na innym ekranie." else "Kanały, których nie ma nigdzie indziej, znajdziesz w „Pozostałe”.",
    "Usuń",
) { actions.change { it.withoutCard(ui, x.key) } }

/** Okna paska: menu karty, nazwa, baza ikon, koniec zmiany kolejnosci i jednorazowa podpowiedz o logo. */
@Composable
internal fun SideDialogs(ui: UiState, items: List<SideItem>, tab: Tab, editor: SideEditor, actions: Actions, ask: (Question) -> Unit, own: (() -> Unit) -> Unit) {
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    editor.menu?.let { (at, k) ->
        val i = items.indexOfFirst { it.key == k }
        fun move(by: Int) = own { actions.change { s -> s.withCards(ui, items.map { it.key }.toMutableList().apply { add(i + by, removeAt(i)) }) } }
        if (i < 0) editor.menu = null
        else MenuBox(
            at,
            listOfNotNull(
                Entry(Icons.Pen, "Zmień nazwę") { own { editor.rename = k } },
                Entry(Icons.Palette, "Zmień ikonę") { own { editor.icon = k } },
                Entry(Icons.UpDown, "Zmień kolejność") { own { editor.sorting = true } }.takeIf { !keys },
                Entry(Icons.Up, "Wyżej") { move(-1) }.takeIf { keys && i > 0 },
                Entry(Icons.Down, "Niżej") { move(1) }.takeIf { keys && i < items.count { !it.fixed } - 1 },
                Entry(Icons.Plus, "Dodaj ekran") { own { editor.adding = true } },
                Entry(Icons.Trash, "Usuń ekran") { own { ask(deleteQuestion(items[i], ui, actions)) } },
            ),
        ) { editor.menu = null }
    }
    BackHandler(editor.sorting) { editor.sorting = false }
    if (editor.sorting) Column(
        Modifier.padding(start = 108.dp, top = 148.dp).width(330.dp).background(Color(0xFF223039), RoundedCornerShape(18.dp)).border(1.dp, Color(0xFF3A4953), RoundedCornerShape(18.dp)).keepTaps().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Txt("Przeciągnij ikony w górę albo w dół. Dom zostaje na górze.", T.s16)
        Btn({ editor.sorting = false }, Modifier.fillMaxWidth().height(52.dp), "Gotowe", bg = C.Acc, fg = C.OnAcc)
    }
    editor.icon?.let { k ->
        val x = items.firstOrNull { it.key == k }
        if (x == null) editor.icon = null
        else Shade({ editor.icon = null }) {
            fun set(name: String) { actions.change { s -> s.withCard(ui, k) { it.copy(icon = name) } }; editor.icon = null }
            IconBox("Ikona: ${x.name}", x.base, { editor.icon = null }, { set("") }.takeIf { ui.settings.cards.orEmpty().any { it.key == k && it.icon.isNotEmpty() } }) { set(it) }
        }
    }
    editor.rename?.let { k ->
        val x = items.firstOrNull { it.key == k }
        if (x == null) editor.rename = null
        else NameBox("Nazwa ekranu", x.name, 30, { editor.rename = null }) { n -> actions.change { s -> s.withCard(ui, k) { it.copy(name = Cards.clip(n).ifEmpty { it.name }) } }; editor.rename = null }
    }
    if (editor.adding) NameBox("Nowy ekran", "", 30, { editor.adding = false }) { n ->
        editor.adding = false
        actions.change { s -> s.plusCard(ui, n.ifBlank { "Nowy ekran" }).also { editor.open = it.cards!!.last().key } }
    }
    if (!ui.settings.logoSeen && tab != Tab.PANEL) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier.padding(start = 92.dp, top = 16.dp).shadow(12.dp, shape).background(C.Acc, shape).clip(shape).clickable { actions.change { it.copy(logoSeen = true) } }.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Left, null, Modifier.size(20.dp), tint = C.OnAcc)
            Txt("Ustawienia są pod logo", T.s20, C.OnAcc, lines = 1)
        }
    }
}
