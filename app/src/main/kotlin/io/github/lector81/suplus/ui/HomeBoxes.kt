package io.github.lector81.suplus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.core.BoxItem
import io.github.lector81.suplus.core.Boxes
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.GroupView
import io.github.lector81.suplus.core.HomeBox
import io.github.lector81.suplus.core.ItemKind
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.Link
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.PartRole
import io.github.lector81.suplus.core.Scene
import io.github.lector81.suplus.core.Section
import io.github.lector81.suplus.core.channelsFor
import io.github.lector81.suplus.core.funcName
import io.github.lector81.suplus.core.matches
import io.github.lector81.suplus.core.ordered
import io.github.lector81.suplus.core.sectionOf
import io.github.lector81.suplus.core.Tab
import kotlin.math.roundToInt

private const val GAP = 16
private const val PAD = 16
internal const val TOP = 14

/** Pozycja menu na liscie. */
internal class Entry(val icon: ImageVector, val text: String, val action: () -> Unit)

/** Co jest teraz otwarte przy ukladaniu ekranu glownego. */
internal class HomeEditor {
    var editing by mutableStateOf(false)                     // widac siatke, boksy mozna przesuwac
    var selected by mutableStateOf(0)
    var menu by mutableStateOf<Pair<Offset?, Int>?>(null)    // menu: miejsce na ekranie i boks (0 = puste miejsce)
    var cell by mutableStateOf(0 to 0)                       // pole siatki pod palcem
    var rename by mutableStateOf<Int?>(null)
    var pick by mutableStateOf<Int?>(null)
    var full by mutableStateOf<Int?>(null)                   // caly boks w oknie, gdy na ekranie nie miesci sie wszystko
    var root: LayoutCoordinates? = null

    fun stop() { editing = false; selected = 0 }
}

private class Shown(val item: BoxItem, val section: Section?, val channel: ChannelView? = null, val scene: Scene? = null, val group: GroupView? = null)

/** Boksy na ekranie: wlasne albo ulozone same z wybranych kanalow, jak przed wprowadzeniem boksow. */
internal fun boxesOf(ui: UiState): List<HomeBox> {
    val s = ui.settings
    s.boxes?.let { return it }
    val needs = ArrayList<Boxes.Need>()
    val scenes = s.homeScenes.filter { id -> ui.scenes.any { it.id == id } }
    val groups = s.homeGroups.filter { id -> ui.groups.any { it.id == id } }
    fun rows(n: Int, columns: Int) = (n + columns - 1) / columns
    fun tall(n: Int, columns: Int, one: Int, gap: Int) = rows(n, columns).let { Boxes.rowsFor(it * one + (it - 1) * gap) }
    if (scenes.isNotEmpty()) needs += Boxes.Need(100, "SCENY", 1f, tall(scenes.size, 4, 64, 12), scenes.map { BoxItem(ItemKind.SCENE, it) })
    if (groups.isNotEmpty()) needs += Boxes.Need(101, "GRUPY", 1f, tall(groups.size, 3, 138, 12), groups.map { BoxItem(ItemKind.GROUP, it) })
    // ukryte recznie wypadaja, a chwilowo offline zostaja: boks ma miec stale miejsce
    val by = channelsFor(Tab.HOME, ordered(ui.channels, s.order), s.favourites, s.hidden).groupBy { sectionOf(it, true) }
    fun n(x: Section) = by[x]?.size ?: 0
    val small = Section.entries.count { it in SMALL && n(it) > 0 }
    for (x in Section.entries) by[x]?.let { list ->
        if (list.all { it.id in ui.hidden }) return@let
        val share = when {
            x == Section.GATE || x == Section.HVAC -> if (n(Section.GATE) in 1..2 && n(Section.HVAC) in 1..2) 0.5f else 1f
            x == Section.SHUTTER -> if (small > 0) 0.5f else 1f
            small > 1 && n(Section.SHUTTER) > 0 -> 0.25f
            small > 1 || n(Section.SHUTTER) > 0 -> 0.5f
            else -> 1f
        }
        val inner = (share * Boxes.COLUMNS).toInt() * (1136 + GAP) / Boxes.COLUMNS - GAP - 2 * PAD
        val look = Look(s, x, inner, true)
        val one = list.maxOf { tallOf(it, look, inner) }
        needs += Boxes.Need(x.ordinal + 1, x.title, share, tall(list.size, look.columns, one, look.gap), list.map { BoxItem(ItemKind.CHANNEL, it.id) })
    }
    return Boxes.pack(needs)
}

/** Przyblizona wysokosc kafelka, do dobrania wysokosci boksu. */
private fun tallOf(v: ChannelView, look: Look, inner: Int): Int = when (look.section) {
    Section.GATE -> if (v.kind == Kind.GATE && v.gate == Gate.UNKNOWN) 168 else 138
    Section.HVAC -> 136 + if (v.parts.any { it.role != PartRole.MAIN }) 44 else 0
    Section.SHUTTER -> if (look.window) 276 else if (inner / look.columns < 420) 92 else 60
    else -> if (look.big) 104 else 50
}

/** Zmienia wielkosc kafelkow w boksie. Boks rosnie, gdy duze by sie nie zmiescily. */
private fun resized(ui: UiState, all: List<HomeBox>, box: HomeBox, big: Boolean, groups: List<GroupView>): List<HomeBox> {
    val b = box.copy(big = big)
    if (!big) return all.map { if (it.id == b.id) b else it }
    val inner = b.w * (1136 + GAP) / Boxes.COLUMNS - GAP - 2 * PAD
    val lines = linesOf(shownItems(ui, b, groups), inner, ui.settings, true, big)
    val high = lines.withIndex().sumOf { (i, l) ->
        l.items.maxOf { x -> x.channel?.let { tallOf(it, Look(ui.settings, x.section, inner, true, own = big), inner) } ?: if (x.group != null) 138 else 64 } + if (i == 0) 0 else maxOf(l.gap, lines[i - 1].gap)
    }
    return Boxes.put(all, b.copy(h = maxOf(b.h, Boxes.rowsFor(high))))
}

/** Ile kolumn i jakie odstepy maja kafelki w boksie o tej szerokosci. */
private class Look(s: Settings, val section: Section?, inner: Int, main: Boolean, group: Boolean = false, own: Boolean? = null) {
    val window = section == Section.SHUTTER && s.shutterWindow && (s.shutterHome || !main)
    val big = (own ?: s.bigTiles) && (section == Section.SWITCH || section == Section.POWER || section == Section.VALVE)
    val columns = when {
        section == null -> (inner / if (group) 300 else 250).coerceIn(1, 4)
        big -> (inner / 200).coerceIn(1, 6)
        window -> (inner / 230).coerceIn(1, 5)
        section == Section.SHUTTER -> if (inner >= 1000) 2 else 1
        else -> if (inner >= 1000) 3 else if (inner >= 480) 2 else 1
    }
    val gap = if (section in SMALL || section == Section.SHUTTER && !window) 10 else 12
}

private fun shownItems(ui: UiState, box: HomeBox, groups: List<GroupView>): List<Shown> = box.items.mapNotNull { i ->
    when (i.kind) {
        ItemKind.CHANNEL -> ui.channels.firstOrNull { it.id == i.id && it.func != 0 && it.id !in ui.hidden }?.let { Shown(i, sectionOf(it, true), channel = it) }
        ItemKind.SCENE -> ui.scenes.firstOrNull { it.id == i.id }?.let { Shown(i, null, scene = it) }
        ItemKind.GROUP -> groups.firstOrNull { it.id == i.id }?.let { Shown(i, null, group = it) }
    }
}

private class Line(val items: List<Shown>, val columns: Int, val gap: Int)

/** Sasiednie pozycje o tej samej liczbie kolumn staja obok siebie, nawet gdy to rozne urzadzenia. */
private fun linesOf(list: List<Shown>, inner: Int, s: Settings, main: Boolean, big: Boolean?): List<Line> {
    val out = ArrayList<Line>()
    var run = ArrayList<Shown>()
    var last: Look? = null
    fun flush() { last?.let { l -> run.chunked(l.columns).forEach { out += Line(it, l.columns, l.gap) } }; run = ArrayList() }
    for (x in list) {
        val l = Look(s, x.section, inner, main, x.group != null, big)
        if (last != null && (last!!.columns != l.columns || (last!!.gap == 0) != (l.gap == 0))) flush()
        last = l
        run += x
    }
    flush()
    return out
}

@Composable
private fun LineRow(line: Line, inner: Int, ui: UiState, env: TileEnv, big: Boolean?) {
    val cell = (inner - (line.columns - 1) * 12) / line.columns
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (x in line.items) key(x.item) {
            Box(Modifier.weight(1f)) {
                val v = x.channel
                if (v != null) Look(env.settings, x.section, inner, env.main, own = big).let { ChannelCell(v, x.section!!, cell, it.big, it.window, env) }
                x.scene?.let { SceneRow(it, secondsLeft(it, ui), env.actions) }
                x.group?.let { GroupTile(it, env.actions, env.ask, narrow = cell < 300) }
            }
        }
        repeat(line.columns - line.items.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Uklada tyle wierszy, ile miesci boks; zamiast reszty jest przycisk „jeszcze N”. */
@Composable
private fun FitLines(lines: List<Line>, inner: Int, ui: UiState, env: TileEnv, big: Boolean?, onMore: () -> Unit) = SubcomposeLayout(Modifier.fillMaxSize()) { c ->
    val loose = c.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
    val placed = ArrayList<Pair<Int, Placeable>>()
    var y = 0
    for ((i, l) in lines.withIndex()) {
        val p = subcompose(i) { LineRow(l, inner, ui, env, big) }.map { it.measure(loose) }
        val h = p.maxOfOrNull { it.height } ?: 0
        val top = if (i == 0) 0 else y + maxOf(l.gap, lines[i - 1].gap).dp.roundToPx()
        if (top + h > c.maxHeight + 6.dp.roundToPx()) break
        p.forEach { placed += top to it }
        y = top + h
    }
    val high = 36.dp.roundToPx()
    val gap = 8.dp.roundToPx()
    if (placed.size < lines.size) while (placed.isNotEmpty() && placed.last().let { it.first + it.second.height } + gap + high > c.maxHeight) placed.removeAt(placed.size - 1)
    val left = lines.drop(placed.size).sumOf { it.items.size }
    val more = if (left == 0) null else subcompose("more") {
        Btn(onMore, Modifier.fillMaxWidth().height(36.dp), "jeszcze $left", style = T.s16, fg = C.Mut)
    }.first().measure(loose)
    layout(c.maxWidth, c.maxHeight) {
        for ((at, p) in placed) p.place(0, at)
        more?.place(0, c.maxHeight - high)
    }
}

/** Boks z tytulem i kafelkami. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxCard(b: HomeBox, w: Int, ui: UiState, groups: List<GroupView>, env: TileEnv, editor: HomeEditor) {
    val locked = ui.settings.layoutLock
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val list = shownItems(ui, b, groups)
    val inner = w - 2 * PAD
    var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val menu = { editor.menu = at?.let { c -> editor.root?.localPositionOf(c, Offset(0f, c.size.height.toFloat())) } to b.id }
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxSize().background(C.Card, RoundedCornerShape(20.dp)).padding(start = PAD.dp, end = PAD.dp, top = 12.dp, bottom = 14.dp)) {
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            val hold = if (locked || editor.editing) Modifier else Modifier.combinedClickable(
                remember { MutableInteractionSource() }, null, onLongClickLabel = "menu boksu ${b.title}", onLongClick = { menu() }, onClick = { if (keys) menu() },
            )
            Box(Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { at = it }.ring(shape).clip(shape).then(hold), contentAlignment = Alignment.CenterStart) {
                Txt(b.title, T.s16.copy(letterSpacing = T.s16.fontSize / 16), C.Mut, lines = 1)
            }
            val blinds = list.mapNotNull { it.channel }.filter { it.kind == Kind.SHUTTER }
            if (blinds.size > 1 && w > 500) Btn({
                env.ask(Question("Rolety", "Zamknąć wszystkie rolety w tym boksie (${blinds.size})?", "Zamknij") { blinds.forEach { env.actions.send(Op.B, it.id) } })
            }, Modifier.size(190.dp, 36.dp), "Zamknij wszystkie", style = T.s16)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isNotEmpty()) FitLines(linesOf(list, inner, env.settings, env.main, b.big), inner, ui, env, b.big) { editor.full = b.id }
            else if (b.items.isNotEmpty()) Txt(if (ui.link.link == Link.OK) "Kanały z tego boksu są ukryte albo zniknęły z konta." else "Czekam na połączenie...", T.s16, C.Mut)
        }
    }
}

private class Drag(val base: List<HomeBox>, val id: Int, val side: Side, val want: HomeBox, val now: List<HomeBox>)
private enum class Side(val dx: Int, val dy: Int, val text: String) { MOVE(0, 0, ""), LEFT(-1, 0, "lewy"), RIGHT(1, 0, "prawy"), TOP(0, -1, "górny"), BOTTOM(0, 1, "dolny") }

/** Ekran glowny z boksami na siatce: 4 kolumny, wiersz 80 jednostek. */
@Composable
internal fun HomeBoxes(ui: UiState, env: TileEnv, editor: HomeEditor) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val view = maxHeight
    val unit = (maxWidth.value + GAP) / Boxes.COLUMNS
    val groups = groupsOf(ui)
    val boxes = remember(ui.channels, ui.scenes, ui.groups, ui.settings, ui.hidden) { boxesOf(ui) }
    val now by rememberUpdatedState(boxes)
    val density = LocalDensity.current
    var drag by remember { mutableStateOf<Drag?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }           // czytane dopiero przy ukladaniu, zeby nie rysowac wszystkiego od nowa
    val scroll = rememberScrollState()
    val ready = ui.settings.boxes != null || ui.channels.isNotEmpty()
    val hold by rememberUpdatedState(ready && !ui.settings.layoutLock)
    var grid by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun save(list: List<HomeBox>) = env.actions.change { it.copy(boxes = list) }
    BackHandler(editor.editing) { editor.stop() }

    if (boxes.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(20.dp).pointerInput(Unit) { detectTapGestures(onLongPress = { if (hold) { editor.cell = 0 to 0; editor.menu = null to 0 } }) }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Txt(if (ui.settings.boxes != null) "Ekran główny jest pusty." else if (ui.link.link == Link.OK) "Brak kanałów w tej zakładce." else "Czekam na połączenie z SUPLA...", T.s24, C.Mut)
            if (ui.settings.boxes != null && !ui.settings.layoutLock) Btn({ editor.cell = 0 to 0; newBox(ui, env.actions, editor) }, Modifier.height(56.dp), "Dodaj boks", bg = C.Acc, fg = C.OnAcc)
        }
        return@BoxWithConstraints
    }
    val shown = drag?.now ?: boxes
    // wybrany boks ma byc widoczny takze wtedy, gdy przesuwaja go przyciski
    LaunchedEffect(editor.selected, boxes) {
        val b = boxes.firstOrNull { it.id == editor.selected } ?: return@LaunchedEffect
        val (top, bottom) = with(density) { (b.y * Boxes.PITCH).dp.toPx() to (b.bottom * Boxes.PITCH).dp.toPx() }
        val high = with(density) { view.toPx() }
        if (bottom > scroll.value + high) scroll.animateScrollTo((bottom - high + 20).toInt()) else if (top < scroll.value) scroll.animateScrollTo(top.toInt())
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = TOP.dp)) {   // miejsce na gorna kropke boksu
        val rows = Boxes.rows(shown) + if (editor.editing) 3 else 0
        Box(
            Modifier.fillMaxWidth().height(maxOf(view - TOP.dp, (rows * Boxes.PITCH + 8).dp)).onGloballyPositioned { grid = it }
                .pointerInput(unit) {
                    fun cellAt(o: Offset) = (o.x.toDp().value / unit).toInt().coerceIn(0, Boxes.COLUMNS - 1) to (o.y.toDp().value / Boxes.PITCH).toInt()
                    detectTapGestures(
                        onTap = { if (editor.editing) editor.selected = 0 },
                        onLongPress = { o ->
                            val (x, y) = cellAt(o)
                            if (hold && now.none { it.hits(HomeBox(0, "", x, y, 1, 1)) }) {
                                editor.cell = x to y
                                editor.menu = grid?.let { g -> editor.root?.localPositionOf(g, o) } to 0
                            }
                        },
                    )
                }
                .drawBehind {
                    if (!editor.editing) return@drawBehind
                    val dash = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())))
                    val line = Color(0xFF33424C)
                    for (y in 0 until (size.height / Boxes.PITCH.dp.toPx()).toInt()) for (x in 0 until Boxes.COLUMNS)
                        drawRoundRect(line, Offset((x * unit).dp.toPx(), (y * Boxes.PITCH).dp.toPx()), Size((unit - GAP).dp.toPx(), (Boxes.PITCH - GAP).dp.toPx()), CornerRadius(12.dp.toPx()), style = dash)
                },
        ) {
            fun left(b: HomeBox) = (b.x * unit).dp
            fun top(b: HomeBox) = (b.y * Boxes.PITCH).dp
            fun wide(b: HomeBox) = (b.w * unit - GAP).dp
            fun high(b: HomeBox) = (b.h * Boxes.PITCH - GAP).dp
            val spec: AnimationSpec<Dp> = if (editor.editing) tween(180) else snap()
            drag?.takeIf { it.side == Side.MOVE }?.let { d ->
                val b = d.now.first { it.id == d.id }
                Box(Modifier.offset(left(b), top(b)).size(wide(b), high(b)).background(C.Acc.copy(alpha = 0.18f), RoundedCornerShape(20.dp)).border(2.dp, C.Acc, RoundedCornerShape(20.dp)))
            }
            for (b in shown.sortedBy { it.id }) key(b.id) {
                val d = drag?.takeIf { it.id == b.id }
                val lift = d != null && d.side == Side.MOVE
                val x by animateDpAsState(left(b), spec, label = "x")
                val y by animateDpAsState(top(b), spec, label = "y")
                val w by animateDpAsState(wide(b), spec, label = "w")
                val h by animateDpAsState(high(b), spec, label = "h")
                val from = if (lift) d!!.base.first { it.id == b.id } else b
                val on = editor.editing && editor.selected == b.id
                val place = (if (lift) Modifier.offset { IntOffset((left(from).toPx() + finger.x).roundToInt(), (top(from).toPx() + finger.y).roundToInt()) } else Modifier.offset(x, y)).size(w, h)
                fun moved(side: Side, by: Offset, base: List<HomeBox>) {
                    val o = base.firstOrNull { it.id == b.id } ?: return
                    val dx = with(density) { (by.x.toDp().value / unit).roundToInt() }
                    val dy = with(density) { (by.y.toDp().value / Boxes.PITCH).roundToInt() }
                    val want = changed(o, side, dx, dy)
                    finger = by
                    if (drag?.want != want) drag = Drag(base, b.id, side, want, Boxes.put(base, want))
                }
                fun Modifier.drags(side: Side) = pointerInput(b.id, side, unit) {
                    detectDragGestures(
                        onDragStart = { editor.selected = b.id; moved(side, Offset.Zero, now) },
                        onDragEnd = { drag?.let { save(it.now) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { ch, by -> ch.consume(); drag?.let { moved(side, finger + by, it.base) } }
                }
                Box(place.zIndex(if (lift) 5f else if (on) 2f else 1f).graphicsLayer { val k = if (lift) 1.02f else 1f; scaleX = k; scaleY = k }.then(if (lift) Modifier.shadow(18.dp, RoundedCornerShape(20.dp)) else Modifier)) {
                    BoxCard(b, (b.w * unit).toInt() - GAP, ui, groups, env, editor)
                    if (editor.editing) {
                        // przezroczysta warstwa: podczas ukladania kafelki niczego nie wysylaja
                        Box(
                            Modifier.fillMaxSize().border(if (on) 3.dp else 2.dp, C.Blue.copy(alpha = if (on) 1f else 0.35f), RoundedCornerShape(20.dp)).semantics { contentDescription = "przesuń boks: ${b.title}" }
                                .pointerInput(b.id) { detectTapGestures { editor.selected = b.id } }.drags(Side.MOVE),
                        )
                    }
                    if (b.items.isEmpty() && !lift && !ui.settings.layoutLock) Btn({ editor.pick = b.id }, Modifier.align(Alignment.Center).padding(top = 30.dp).height(48.dp), "Dodaj kanały", style = T.s16)
                }
                if (on && !lift) for (s in Side.entries) if (s != Side.MOVE) {
                    val px = if (s.dx < 0) x else if (s.dx > 0) x + w else x + w / 2
                    val py = if (s.dy < 0) y else if (s.dy > 0) y + h else y + h / 2
                    Box(
                        Modifier.zIndex(6f).offset(px - 28.dp, py - 28.dp).size(56.dp).semantics { contentDescription = "${s.text} bok: ${b.title}" }.drags(s),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(26.dp).background(C.Acc, CircleShape).border(3.dp, C.Fg, CircleShape)) }
                }
            }
        }
    }
}

private fun changed(o: HomeBox, side: Side, dx: Int, dy: Int): HomeBox = when (side) {
    Side.MOVE -> o.copy(x = o.x + dx, y = o.y + dy)
    Side.RIGHT -> o.copy(w = (o.w + dx).coerceIn(1, Boxes.COLUMNS - o.x))
    Side.BOTTOM -> o.copy(h = (o.h + dy).coerceIn(Boxes.MIN_H, Boxes.MAX_H))
    Side.LEFT -> dx.coerceIn(-o.x, o.w - 1).let { o.copy(x = o.x + it, w = o.w - it) }
    Side.TOP -> dy.coerceIn(maxOf(-o.y, o.h - Boxes.MAX_H), o.h - Boxes.MIN_H).let { o.copy(y = o.y + it, h = o.h - it) }
}

private fun newBox(ui: UiState, actions: Actions, editor: HomeEditor) {
    val (x, y) = editor.cell
    val all = Boxes.add(boxesOf(ui), x, y, "NOWY BOKS")
    actions.change { it.copy(boxes = all) }
    editor.selected = all.maxOf { it.id }
    editor.editing = true
    editor.rename = editor.selected
}

/** Gorny pasek podczas ukladania: strzalki i wielkosc wybranego boksu, takze dla pilota. */
@Composable
internal fun EditBar(ui: UiState, actions: Actions, editor: HomeEditor) = Row(
    Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    val boxes = boxesOf(ui)
    val b = boxes.firstOrNull { it.id == editor.selected }
    Column(Modifier.weight(1f)) {
        Txt("Układ ekranu", T.s24, lines = 1)
        Txt(if (b == null) "Dotknij boksu, przeciągnij go albo przytrzymaj puste miejsce." else b.title, T.s16, C.Mut, lines = 2)
    }
    if (b != null) {
        fun put(n: HomeBox) = actions.change { it.copy(boxes = Boxes.put(boxes, n)) }
        @Composable
        fun Key(icon: ImageVector? = null, text: String? = null, label: String, on: Boolean = true, click: () -> Unit) =
            Btn(click, Modifier.size(48.dp), text, icon, 20, label, T.s24, enabled = on, pad = PaddingValues(0.dp), describe = label)
        Key(Icons.Left, label = "w lewo", on = b.x > 0) { put(b.copy(x = b.x - 1)) }
        Key(Icons.Right, label = "w prawo", on = b.right < Boxes.COLUMNS) { put(b.copy(x = b.x + 1)) }
        Key(Icons.Up, label = "w górę", on = b.y > 0) { put(b.copy(y = b.y - 1)) }
        Key(Icons.Down, label = "w dół") { put(b.copy(y = b.y + 1)) }
        Txt("Szer.", T.s16, C.Mut, Modifier.padding(start = 12.dp), lines = 1)
        Key(text = "−", label = "węższy", on = b.w > 1) { put(b.copy(w = b.w - 1)) }
        Key(text = "+", label = "szerszy", on = b.w < Boxes.COLUMNS) { put(b.copy(w = b.w + 1)) }
        Txt("Wys.", T.s16, C.Mut, Modifier.padding(start = 12.dp), lines = 1)
        Key(text = "−", label = "niższy", on = b.h > Boxes.MIN_H) { put(b.copy(h = b.h - 1)) }
        Key(text = "+", label = "wyższy", on = b.h < Boxes.MAX_H) { put(b.copy(h = b.h + 1)) }
        Spacer(Modifier.width(8.dp))
        Key(Icons.Pen, label = "zmień nazwę") { editor.rename = b.id }
        Key(Icons.Plus, label = "kanały w boksie") { editor.pick = b.id }
    }
    Spacer(Modifier.width(8.dp))
    Btn(editor::stop, Modifier.size(140.dp, 56.dp), "Gotowe", bg = C.Acc, fg = C.OnAcc)
}

/** Okna do ukladania: menu, nazwa, wybor kanalow i caly boks. */
@Composable
internal fun HomeDialogs(ui: UiState, env: TileEnv, editor: HomeEditor) {
    val boxes = boxesOf(ui)
    val actions = env.actions
    fun save(list: List<HomeBox>) = actions.change { it.copy(boxes = list) }
    fun box(id: Int?) = boxes.firstOrNull { it.id == id }
    val groups = groupsOf(ui)
    editor.menu?.let { (at, id) ->
        val b = box(id)
        val add = Entry(Icons.Plus, "Dodaj boks") { if (b != null) editor.cell = b.x to b.bottom; newBox(ui, actions, editor) }
        val list = if (b == null) listOf(add) + (if (boxes.isNotEmpty() && !editor.editing) listOf(Entry(Icons.Resize, "Zmień układ") { editor.selected = 0; editor.editing = true }) else emptyList()) else listOfNotNull(
            Entry(Icons.Pen, "Zmień nazwę") { editor.rename = b.id },
            Entry(Icons.Resize, "Zmień wielkość i miejsce") { editor.selected = b.id; editor.editing = true },
            Entry(Icons.Sliders, "Kanały i kolejność") { editor.pick = b.id },
            (b.big ?: ui.settings.bigTiles).let { big -> Entry(Icons.Bulb, if (big) "Małe kafelki" else "Duże kafelki") { save(resized(ui, boxes, b, !big, groups)) } }
                .takeIf { shownItems(ui, b, groups).any { it.section == Section.SWITCH || it.section == Section.POWER || it.section == Section.VALVE } },
            add,
            Entry(Icons.Trash, "Usuń boks") {
                env.ask(Question("Usunąć boks ${b.title}?", "Znika tylko z ekranu głównego. Kanały zostają w swoich zakładkach.", "Usuń") { save(Boxes.remove(boxes, b.id)) })
            },
        )
        MenuBox(at, list) { editor.menu = null }
    }
    editor.rename?.let { id ->
        val b = box(id)
        if (b == null) editor.rename = null
        else NameBox(b.title, { editor.rename = null }) { save(Boxes.rename(boxes, id, it)); editor.rename = null }
    }
    editor.pick?.let { id ->
        val b = box(id)
        if (b == null) editor.pick = null else PickBox(ui, b, { save(Boxes.items(boxes, id, it)) }) { editor.pick = null }
    }
    editor.full?.let { id ->
        val b = box(id)
        val list = b?.let { shownItems(ui, it, groupsOf(ui)) } ?: emptyList()
        if (b == null || list.isEmpty()) editor.full = null
        else Shade({ editor.full = null }) {
            Column(Modifier.width(880.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Txt(b.title.ifEmpty { "Boks" }, T.s24, lines = 1)
                Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
                    for ((i, l) in linesOf(list, 824, env.settings, env.main, b.big).withIndex()) { if (i > 0) Spacer(Modifier.height(l.gap.dp)); LineRow(l, 824, ui, env, b.big) }
                }
                Btn({ editor.full = null }, Modifier.fillMaxWidth().height(52.dp), "Zamknij", style = T.s20)
            }
        }
    }
}

/** Menu przy palcu. Bez miejsca (pilot) stoi na srodku. */
@Composable
internal fun MenuBox(at: Offset?, list: List<Entry>, close: () -> Unit) = Shade(close, light = true) {
    Box(Modifier.fillMaxSize(), contentAlignment = if (at == null) Alignment.Center else Alignment.TopStart) {
        Column(
            (if (at == null) Modifier else Modifier.layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                layout(c.maxWidth, c.maxHeight) { p.place(at.x.toInt().coerceIn(0, maxOf(0, c.maxWidth - p.width - 16)), (at.y.toInt() + 8).coerceIn(0, maxOf(0, c.maxHeight - p.height - 16))) }
            }).width(390.dp).background(Color(0xFF223039), RoundedCornerShape(18.dp)).border(1.dp, Color(0xFF3A4953), RoundedCornerShape(18.dp)).keepTaps().padding(10.dp),
        ) {
            for (e in list) {
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.fillMaxWidth().height(56.dp).ring(shape).clip(shape).combinedClickable { close(); e.action() }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(e.icon, null, Modifier.size(22.dp), tint = C.Mut)
                    Txt(e.text, T.s20, lines = 1)
                }
            }
        }
    }
}

@Composable
private fun NameBox(old: String, close: () -> Unit, save: (String) -> Unit) = Shade(close) {
    var text by remember { mutableStateOf(TextFieldValue(old, TextRange(0, old.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.width(560.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Txt("Nazwa boksu", T.s24)
        OutlinedTextField(
            text, { if (it.text.length <= 40) text = it }, Modifier.fillMaxWidth().focusRequester(focus), textStyle = T.s20, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save(text.text) }), colors = fieldColors(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Btn(close, Modifier.weight(1f).height(60.dp), "Anuluj", style = T.s24)
            Btn({ save(text.text) }, Modifier.weight(1f).height(60.dp), "Zapisz", style = T.s24, bg = C.Acc, fg = C.OnAcc)
        }
    }
}

private class Row2(val item: BoxItem, val name: String, val about: String, val icon: ImageVector)

/** Zawartosc boksu: u gory to, co w nim jest (ze zmiana kolejnosci), nizej reszta kanalow, scen i grup. */
@Composable
private fun PickBox(ui: UiState, b: HomeBox, set: (List<BoxItem>) -> Unit, close: () -> Unit) = Shade(close) {
    var query by remember { mutableStateOf("") }
    val all = remember(ui.channels, ui.scenes, ui.groups, ui.settings.order) {
        ordered(ui.channels, ui.settings.order).filter { it.func != 0 && !it.child }.sortedBy { sectionOf(it, true).ordinal }
            .map { Row2(BoxItem(ItemKind.CHANNEL, it.id), it.name, funcName(it.func) + (it.room?.name?.let { r -> " · $r" } ?: ""), Icons.of(it.func)) } +
            ui.scenes.map { Row2(BoxItem(ItemKind.SCENE, it.id), it.name.ifBlank { "Scena ${it.id}" }, "Scena", Icons.Play) } +
            ui.groups.map { Row2(BoxItem(ItemKind.GROUP, it.id), it.name.ifBlank { "Grupa ${it.id}" }, "Grupa", Icons.of(it.func)) }
    }
    val byItem = remember(all) { all.associateBy { it.item } }
    val rest = all.filter { it.item !in b.items && it.item.let { i -> i.kind != ItemKind.CHANNEL || i.id !in ui.settings.hidden } && matches(query, it.name, it.about) }
    @Composable
    fun Item(r: Row2, tail: @Composable () -> Unit) = Row(
        Modifier.fillMaxWidth().height(60.dp).background(C.Tile, RoundedCornerShape(14.dp)).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(r.icon, null, Modifier.size(22.dp), tint = C.Mut)
        Column(Modifier.weight(1f)) {
            Txt(r.name, T.s16, lines = 1)
            Txt(r.about, T.s16.copy(fontSize = T.s16.fontSize * 0.85f), C.Mut, lines = 1)
        }
        tail()
    }
    Column(Modifier.width(760.dp).fillMaxHeight(0.92f).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Kanały w boksie ${b.title}", T.s24, modifier = Modifier.weight(1f), lines = 1)
            Btn(close, Modifier.size(140.dp, 52.dp), "Gotowe", bg = C.Acc, fg = C.OnAcc)
        }
        SearchField(query, "") { query = it }
        val scroll = rememberLazyListState()
        LaunchedEffect(query, b.items.isEmpty()) { scroll.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), scroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (query.isBlank() && b.items.isNotEmpty()) {
                item(key = "w") { Txt("W BOKSIE · ${b.items.size}", T.s16, C.Mut) }
                itemsIndexed(b.items, key = { _, i -> "w$i" }) { n, i ->
                    fun swap(d: Int) = set(b.items.toMutableList().apply { add(n + d, removeAt(n)) })
                    Item(byItem[i] ?: Row2(i, "Niewidoczny (${i.id})", "zniknął z konta albo jest offline", Icons.Eye)) {
                        val name = byItem[i]?.name ?: "${i.id}"
                        Btn({ swap(-1) }, Modifier.size(44.dp), icon = Icons.Up, label = "wyżej: $name", enabled = n > 0, pad = PaddingValues(0.dp))
                        Btn({ swap(1) }, Modifier.size(44.dp), icon = Icons.Down, label = "niżej: $name", enabled = n < b.items.size - 1, pad = PaddingValues(0.dp))
                        Btn({ set(b.items - i) }, Modifier.size(44.dp), icon = Icons.Close, label = "usuń z boksu: $name", fg = C.Red, pad = PaddingValues(0.dp))
                    }
                }
            }
            item(key = "r") { Txt(if (rest.isEmpty()) "NIC WIĘCEJ DO DODANIA" else "DO DODANIA", T.s16, C.Mut, Modifier.padding(top = 6.dp)) }
            items(rest, key = { "r${it.item}" }) { r ->
                Item(r) { Btn({ set(b.items + r.item) }, Modifier.size(44.dp), icon = Icons.Plus, label = "dodaj: ${r.name}", fg = C.Green, pad = PaddingValues(0.dp)) }
            }
        }
    }
}
