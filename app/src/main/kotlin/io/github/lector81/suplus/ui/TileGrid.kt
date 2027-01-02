package io.github.lector81.suplus.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.core.BoxItem
import io.github.lector81.suplus.core.Boxes
import io.github.lector81.suplus.core.GroupView
import io.github.lector81.suplus.core.HomeBox
import io.github.lector81.suplus.core.QUIET_NAME
import io.github.lector81.suplus.core.Section
import io.github.lector81.suplus.core.Spot
import io.github.lector81.suplus.core.Spots
import io.github.lector81.suplus.core.TileSize
import io.github.lector81.suplus.core.Want
import io.github.lector81.suplus.core.largeOf
import io.github.lector81.suplus.core.sectionOf
import kotlin.math.roundToInt

private const val SPACE = 12
private const val PITCH = Spots.ROW + Spots.GAP
private const val TILE_ROWS = 8

/** Kafelki boksu na siatce: tyle kolumn, ile cwiartek ekranu ma boks, a na mniejszym ekranie mniej. */
internal class Grid(val list: List<Shown>, val inner: Int, private val s: Settings, val page: BoxPage, private val box: HomeBox) {
    val columns = ((inner + SPACE) / 240).coerceIn(1, Boxes.COLUMNS)
    val one = (inner - (columns - 1) * SPACE) / columns.toFloat()
    fun wide(w: Int) = one * w + SPACE * (w - 1)
    fun tall(x: Shown) = box.sizeAt(x.item)?.let { it != TileSize.SMALL } ?: ((x.quiet || x.section in SIZED) && (box.big ?: s.bigTiles))

    /** Duzy licznik z fazami i roleta jako okno maja swoja wysokosc; licznik moze tez byc jednym wierszem. */
    fun fixed(x: Shown): Int? = x.channel?.let { v ->
        if (x.section == Section.SHUTTER && window) Spots.rowsFor(276)
        else if (largeOf(v) != null && !simple(v)) Spots.rowsFor(tallOf(v, Look(s, Section.METER, inner, page.main, box = box), inner)) else null
    }
    fun shutter(x: Shown) = x.section == Section.SHUTTER && window

    /** Wysokosc wybrana przez uzytkownika, w rzedach. */
    fun rows(x: Shown, h: Int): Int = fixed(x)?.let { if (h > 1 || shutter(x)) it else 1 } ?: h.coerceIn(1, TILE_ROWS)

    /** Wysokosc na poczatek, zanim uzytkownik ja zmieni. */
    private fun first(x: Shown, w: Int): Int {
        val v = x.channel ?: return if (x.quiet) (if (tall(x)) 2 else 1) else if (x.group != null) 3 else 1
        return when (x.section) {
            Section.SHUTTER -> fixed(x) ?: if (wide(w) < 420) 2 else 1
            Section.GATE -> 2
            Section.HVAC -> Spots.rowsFor(tallOf(v, Look(s, x.section, inner, page.main, box = box), inner))
            Section.TEMP, Section.METER -> fixed(x) ?: if (x.large) 2 else 3
            else -> if (tall(x)) 2 else 1
        }
    }
    private val window = Look(s, Section.SHUTTER, inner, page.main, box = box).window

    /** Pasek rolety zajmuje dwa pola, zeby zostal suwak. */
    private fun start(x: Shown) = if (box.sizes[x.item] == TileSize.WIDE || x.section == Section.SHUTTER && !window) 2 else 1

    val spots: Map<BoxItem, Spot> = Spots.place(list.map { x -> Want(x.item, box.spots[x.item], start(x)) { w -> box.spots[x.item]?.let { rows(x, it.h) } ?: first(x, w) } }, columns)
    val high get() = Spots.rows(spots.values)

    fun sized(x: Shown, to: Spot): Spot = to.w.coerceIn(1, columns - to.x).let { w -> to.copy(w = w, h = fixed(x)?.let { if (shutter(x) || to.h * 2 > it) it else 1 } ?: rows(x, to.h)) }
}

internal fun nameOf(x: Shown): String = x.channel?.name ?: x.scene?.let { it.name.ifBlank { "Scena ${it.id}" } } ?: x.group?.name ?: QUIET_NAME

/** Zapis miejsc. Ukryte kanaly zachowuja swoje, a boks rosnie, gdy kafelki by sie nie zmiescily. */
internal fun arranged(all: List<HomeBox>, b: HomeBox, spots: Map<BoxItem, Spot>): List<HomeBox> =
    Boxes.put(all.map { if (it.id == b.id) b else it }, b.copy(spots = b.spots.filterKeys { it in b.items } + spots, h = maxOf(b.h, heightFor(Spots.rows(spots.values)))))

internal fun heightFor(rows: Int) = Boxes.rowsFor(Spots.high(rows))

@Composable
private fun GridTile(x: Shown, spot: Spot, g: Grid, ui: UiState, env: TileEnv, box: HomeBox) {
    val cell = g.wide(spot.w).toInt()
    val h = spot.h
    Box(Modifier.size(g.wide(spot.w).dp, Spots.high(spot.h).dp), propagateMinConstraints = true) {
        val v = x.channel
        if (v != null) { if (largeOf(v) != null) MeasureGrid(v, cell, h, !g.page.compact, env) else ChannelCell(v, x.section!!, cell, h > 1, Look(env.settings, x.section, g.inner, env.main, box = box).window, env, h) }
        x.scene?.let { SceneRow(it, secondsLeft(it, ui), env.actions, env.hold, rows = h) }
        x.group?.let { GroupTile(it, env.actions, env.hold, narrow = cell < 300, rows = h) }
        if (x.quiet) QuietTile(ui, env, h > 1, narrow = cell < 300)
    }
}

/** Boks ulozony recznie. Kafelki, ktore sie nie mieszcza, sa pod przyciskiem „jeszcze N”. */
@Composable
internal fun ArrangedTiles(g: Grid, ui: UiState, env: TileEnv, box: HomeBox, all: Boolean, onMore: () -> Unit) = BoxWithConstraints(if (all) Modifier.size(g.inner.dp, Spots.high(g.high).dp) else Modifier.fillMaxSize()) {
    fun fits(high: Float) = g.list.filter { Spots.high(g.spots.getValue(it.item).bottom) <= high + 6 }
    val view = maxHeight.value
    val whole = if (all) g.list else fits(view)
    val shown = if (whole.size == g.list.size) whole else fits(view - 44)
    for (x in shown) key(x.item) {
        val s = g.spots.getValue(x.item)
        Box(Modifier.offset((s.x * (g.one + SPACE)).dp, (s.y * PITCH).dp)) { GridTile(x, s, g, ui, env, box) }
    }
    if (shown.size < g.list.size) Btn(onMore, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp), "jeszcze ${g.list.size - shown.size}", style = T.s16, fg = C.Mut)
}

/** Ukladanie kafelkow palcem: widac pola, przeciagniecie przenosi, a kropka w rogu zmienia wielkosc. Urzadzenia w tym czasie nie reaguja. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LayTiles(g: Grid, ui: UiState, env: TileEnv, box: HomeBox, editor: HomeEditor, save: (Map<BoxItem, Spot>) -> Unit) {
    val density = LocalDensity.current
    val base by rememberUpdatedState(g)
    val store by rememberUpdatedState(save)
    var held by remember { mutableStateOf<BoxItem?>(null) }          // kafelek pod palcem
    var finger by remember { mutableStateOf(Offset.Zero) }
    val now = editor.draft ?: g.spots
    Box(
        Modifier.fillMaxSize().drawBehind {
            val dash = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())))
            for (y in 0 until ((size.height + 12.dp.toPx()) / PITCH.dp.toPx()).toInt()) for (x in 0 until g.columns) if (Spot(x, y).let { c -> now.values.none { it.hits(c) } })
                drawRoundRect(Color(0xFF3E505C), Offset((x * (g.one + SPACE)).dp.toPx(), (y * PITCH).dp.toPx()), Size(g.one.dp.toPx(), Spots.ROW.dp.toPx()), CornerRadius(12.dp.toPx()), style = dash)
        },
    ) {
        fun left(s: Spot) = (s.x * (g.one + SPACE)).dp
        fun top(s: Spot) = (s.y * PITCH).dp
        held?.let { now[it] }?.let { s ->
            Box(Modifier.offset(left(s), top(s)).size(g.wide(s.w).dp, Spots.high(s.h).dp).background(C.Acc.copy(alpha = 0.18f), RoundedCornerShape(14.dp)).border(2.dp, C.Acc, RoundedCornerShape(14.dp)))
        }
        for (x in g.list) key(x.item) {
            val s = now[x.item] ?: g.spots.getValue(x.item)
            val lift = held == x.item
            val on = editor.tile == x.item
            val ax by animateDpAsState(left(s), tween(180), label = "x")
            val ay by animateDpAsState(top(s), tween(180), label = "y")
            val from = g.spots.getValue(x.item)
            val shape = RoundedCornerShape(if (s.h > 1) 16.dp else 12.dp)
            val place = if (lift) Modifier.offset { IntOffset((left(from).toPx() + finger.x).roundToInt(), (top(from).toPx() + finger.y).roundToInt()) } else Modifier.offset(ax, ay)
            fun Modifier.drags(move: Boolean) = pointerInput(x.item, move) {
                detectDragGestures(
                    onDragStart = { editor.tile = x.item; finger = Offset.Zero; if (move) held = x.item; editor.draft = base.spots },
                    onDragEnd = { editor.draft?.let { if (it != base.spots) store(it) }; editor.draft = null; held = null },
                    onDragCancel = { editor.draft = null; held = null },
                ) { ch, by ->
                    ch.consume()
                    finger += by
                    val b = base
                    val old = b.spots[x.item] ?: return@detectDragGestures
                    val dx = with(density) { (finger.x.toDp().value / (b.one + SPACE)).roundToInt() }
                    val dy = with(density) { (finger.y.toDp().value / PITCH).roundToInt() }
                    val want = if (move) old.copy(x = (old.x + dx).coerceIn(0, b.columns - old.w), y = (old.y + dy).coerceIn(0, b.high)) else b.sized(x, old.copy(w = old.w + dx, h = old.h + dy))
                    val next = Spots.put(b.spots, x.item, want, b.columns)
                    if (next != editor.draft) editor.draft = next
                }
            }
            Box(place.zIndex(if (lift) 5f else if (on) 2f else 1f).then(if (lift) Modifier.shadow(18.dp, shape) else Modifier)) {
                Box(Modifier.inert()) { GridTile(x, s, g, ui, env, box) }
                Box(
                    Modifier.size(g.wide(s.w).dp, Spots.high(s.h).dp).then(if (on) Modifier.border(3.dp, C.Blue, shape) else Modifier).ring(shape)
                        .semantics { contentDescription = "przesuń kafelek: ${nameOf(x)}" }
                        .drags(true).clickable(remember { MutableInteractionSource() }, null) { editor.tile = x.item },
                )
            }
            if (on && !lift) Box(
                Modifier.zIndex(6f).offset(ax + g.wide(s.w).dp - 26.dp, ay + Spots.high(s.h).dp - 26.dp).size(44.dp).semantics { contentDescription = "zmień wielkość: ${nameOf(x)}" }.drags(false),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(24.dp).background(C.Acc, CircleShape).border(3.dp, C.Fg, CircleShape)) }
        }
    }
}

/** Gorny pasek podczas ukladania kafelkow: strzalki i wielkosc, takze dla pilota. */
@Composable
internal fun TileBar(ui: UiState, page: BoxPage, actions: Actions, editor: HomeEditor) = BoxWithConstraints(Modifier.fillMaxWidth().height(80.dp)) {
    val boxes = boxesOf(ui, page)
    val b = boxes.firstOrNull { it.id == editor.tiles }
    val g = b?.let { Grid(shownItems(ui, it, groupsOf(ui), page.compact), innerOf(it, unitOf(maxWidth.value)), ui.settings, page, it) }
    val x = g?.list?.firstOrNull { it.item == editor.tile }
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Txt(if (x == null) "Układ kafelków" else nameOf(x), T.s24, lines = 1)
            Txt(if (x == null) "Dotknij kafelka i przeciągnij go na dowolne pole." else "Przeciągnij na dowolne pole.", T.s16, C.Mut, lines = 2)
        }
        if (x != null) {
            val s = g.spots.getValue(x.item)
            fun save(n: Map<BoxItem, Spot>) { if (n != g.spots) actions.change { it.withLayout(ui, page, arranged(boxes, b, n)) } }
            fun size(to: Spot) = save(Spots.put(g.spots, x.item, g.sized(x, to), g.columns))
            fun step(dx: Int, dy: Int) = save(Spots.step(g.spots, x.item, dx, dy, g.columns))
            @Composable
            fun Key(icon: ImageVector? = null, text: String? = null, label: String, on: Boolean = true, click: () -> Unit) =
                Btn(click, Modifier.size(48.dp), text, icon, 20, label, T.s24, enabled = on, pad = PaddingValues(0.dp), describe = label)
            Key(Icons.Left, label = "w lewo", on = s.x > 0) { step(-1, 0) }
            Key(Icons.Right, label = "w prawo", on = s.right < g.columns) { step(1, 0) }
            Key(Icons.Up, label = "w górę", on = s.y > 0) { step(0, -1) }
            Key(Icons.Down, label = "w dół") { step(0, 1) }
            Txt("Szer.", T.s16, C.Mut, Modifier.padding(start = 12.dp), lines = 1)
            Key(text = "−", label = "węższy", on = s.w > 1) { size(s.copy(w = s.w - 1)) }
            Key(text = "+", label = "szerszy", on = s.w < g.columns) { size(s.copy(x = minOf(s.x, g.columns - s.w - 1), w = s.w + 1)) }
            val fixed = g.fixed(x)
            val free = !g.shutter(x)
            Txt("Wys.", T.s16, C.Mut, Modifier.padding(start = 12.dp), lines = 1)
            Key(text = "−", label = "niższy", on = free && s.h > 1) { size(s.copy(h = if (fixed != null) 1 else s.h - 1)) }
            Key(text = "+", label = "wyższy", on = free && s.h < (fixed ?: TILE_ROWS)) { size(s.copy(h = fixed ?: (s.h + 1))) }
        }
        Spacer(Modifier.width(8.dp))
        Btn(editor::stop, Modifier.size(140.dp, 56.dp), "Gotowe", bg = C.Acc, fg = C.OnAcc)
    }
}

/** Nowy rozmiar kafelka w boksie ulozonym recznie, wybrany w oknie po przytrzymaniu. */
internal fun gridSized(ui: UiState, page: BoxPage, all: List<HomeBox>, b: HomeBox, item: BoxItem, size: TileSize, groups: List<GroupView>): List<HomeBox> {
    val g = Grid(shownItems(ui, b, groups, page.compact), innerOf(b, UNIT), ui.settings, page, b)
    val x = g.list.firstOrNull { it.item == item } ?: return all
    val old = g.spots.getValue(item)
    val w = if (size == TileSize.WIDE) maxOf(2, old.w).coerceAtMost(g.columns) else 1
    return arranged(all, b, Spots.put(g.spots, item, g.sized(x, Spot(minOf(old.x, g.columns - w), old.y, w, if (size == TileSize.SMALL) 1 else g.fixed(x) ?: 2)), g.columns))
}
