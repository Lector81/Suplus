package io.github.lector81.suplus.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.GroupView
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.P
import io.github.lector81.suplus.core.Scene
import io.github.lector81.suplus.core.groupView
import java.time.ZoneId

/** Kafelki w trzech kolumnach na wspolnej karcie. */
@Composable
private fun <I> Tiles(title: String, list: List<I>, id: (I) -> Int, columns: Int = 3, tile: @Composable (I) -> Unit) =
    Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Txt(title, T.s16.copy(letterSpacing = T.s16.fontSize / 16), C.Mut, lines = 1)
        for (chunk in list.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (x in chunk) key(id(x)) { Box(Modifier.weight(1f)) { tile(x) } }
            repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }

@Composable
private fun Scroll(content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) { content() }

@Composable
internal fun groupsOf(ui: UiState): List<GroupView> = remember(ui.groups, ui.channels) {
    val byId = ui.channels.associateBy { it.id }
    ui.groups.map { groupView(it, byId) }
}

internal fun secondsLeft(s: Scene, ui: UiState): Long =
    ((s.until - ui.now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 999) / 1000).coerceAtLeast(0)

private fun leftText(left: Long) = if (left < 60) "$left s" else "${(left + 59) / 60} min"

@Composable
private fun Head(icon: @Composable () -> Unit, name: String, state: String, on: Boolean) = Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    icon()
    Column(Modifier.weight(1f)) {
        Txt(name, T.s20, lines = 2)
        if (state.isNotEmpty()) Txt(state, T.s16, if (on) C.Yellow else C.Mut, lines = 1)
    }
}

// ---------------- Sceny ----------------
@Composable
internal fun ScenesPage(ui: UiState, actions: Asking, hold: (Int, Int) -> Unit) {
    Scroll { Tiles("SCENY", ui.scenes, Scene::id) { s -> SceneTile(s, secondsLeft(s, ui), actions, hold) } }
}

/** Mala scena na ekran glowny. */
@Composable
internal fun SceneRow(s: Scene, left: Long, actions: Asking, hold: (Int, Int) -> Unit, rows: Int = 0) {
    if (rows >= 3) return SceneTile(s, left, actions, hold)
    val runs = left > 0
    Row(
        Modifier.fillMaxWidth().height(64.dp).background(C.Tile, RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f).holds(s.id) { hold(P.SUBJECT_SCENE, s.id) }) {
            Txt(s.name.ifBlank { "Scena ${s.id}" }, T.s16, lines = if (runs) 1 else 2)
            if (runs) Txt("jeszcze ${leftText(left)}", T.s16, C.Green, lines = 1)
        }
        Btn({ actions.scene(s.id, !runs) }, Modifier.size(if (rows == 2) 64.dp else 48.dp, if (rows == 1) 38.dp else if (rows == 2) 64.dp else 48.dp), icon = if (runs) Icons.Stop else Icons.Play, iconSize = 24,
            label = (if (runs) "przerwij: " else "uruchom: ") + s.name, fg = if (runs) C.Red else C.Green)
    }
}

@Composable
private fun SceneTile(s: Scene, left: Long, actions: Asking, hold: (Int, Int) -> Unit) {
    val runs = left > 0
    TileBox(if (runs) C.Green else null) {
        Box(Modifier.holds(s.id) { hold(P.SUBJECT_SCENE, s.id) }) { Head({ Icon(Icons.Play, null, Modifier.size(26.dp), tint = if (runs) C.Green else C.Mut) }, s.name.ifBlank { "Scena ${s.id}" },
            if (!runs) "" else "Trwa, jeszcze ${leftText(left)}", false) }
        Btn({ actions.scene(s.id, !runs) }, Modifier.fillMaxWidth().height(52.dp), if (runs) "Przerwij" else "Uruchom", style = T.s20, fg = if (runs) C.Red else C.Fg)
    }
}

// ---------------- Grupy ----------------
@Composable
internal fun GroupsPage(ui: UiState, actions: Asking, hold: (Int, Int) -> Unit) {
    val list = groupsOf(ui)
    Scroll { Tiles("GRUPY", list, GroupView::id) { g -> GroupTile(g, actions, hold) } }
}

/** Bramy i drzwi: dziala caly kafelek. Pozostale grupy maja przyciski. O potwierdzenie pyta [Asking]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupTile(g: GroupView, actions: Asking, hold: (Int, Int) -> Unit, narrow: Boolean = false, rows: Int = 0) {
    if (rows in 1..2) return GroupLow(g, rows, actions, hold)
    val whole = when (g.kind) { Kind.GATE -> Op.HOLD; Kind.LOCK -> Op.A; else -> null }
    val shape = RoundedCornerShape(16.dp)
    val open = { hold(P.SUBJECT_GROUP, g.id) }
    Box(if (whole == null) Modifier else Modifier.ring(shape).clip(shape).combinedClickable(role = Role.Button, onLongClickLabel = "ustawienia: ${g.name}", onLongClick = open) { actions.group(whole, g.id) }, propagateMinConstraints = true) {
        TileBox(if (g.active) (if (g.kind == Kind.SWITCH) C.Yellow else if (g.kind == Kind.HVAC) C.Heat else C.Orange) else null) {
            Box(if (whole != null) Modifier else Modifier.holds(g.id, open)) {
                Head({ Box(Modifier.size(30.dp).drawWithContent { drawContent(); if (!g.online) drawOffline() }, contentAlignment = Alignment.Center) { Icon(Icons.of(g.func), null, Modifier.height(24.dp).widthIn(max = 30.dp), tint = if (g.active) C.Yellow else C.Mut) } }, g.name, g.state, g.active)
            }
            fun send(op: Op) = actions.group(op, g.id)
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp)) {
                @Composable
                fun B(text: String, click: () -> Unit) = Btn(click, Modifier.weight(1f).height(52.dp), text, style = if (narrow) T.s16.copy(fontSize = T.s16.fontSize * 0.85f) else T.s16, enabled = g.online, pad = PaddingValues(horizontal = if (narrow) 2.dp else 4.dp))
                when (g.kind) {
                    Kind.GATE -> Txt("Dotknij, aby wybrać polecenie", T.s16, C.Mut, lines = 1)
                    Kind.LOCK -> Txt("Dotknij, aby otworzyć", T.s16, C.Mut, lines = 1)
                    Kind.SWITCH -> { B("Włącz") { send(Op.A) }; B("Wyłącz") { send(Op.B) } }
                    Kind.SHUTTER -> {
                        Btn({ send(Op.A) }, Modifier.weight(1f).height(52.dp), icon = Icons.Up, label = "otwórz: ${g.name}", enabled = g.online)
                        Btn({ send(Op.STOP) }, Modifier.weight(1f).height(52.dp), icon = Icons.Stop, label = "stop: ${g.name}", enabled = g.online)
                        Btn({ send(Op.B) }, Modifier.weight(1f).height(52.dp), icon = Icons.Down, label = "zamknij: ${g.name}", enabled = g.online)
                    }
                    Kind.VALVE -> { B("Otwórz") { send(Op.A) }; B("Zamknij") { send(Op.B) } }
                    Kind.HVAC -> { B("Program") { send(Op.PROGRAM) }; B("Ręcznie") { send(Op.MANUAL) }; B("Wyłącz") { send(Op.B) } }
                    Kind.READONLY -> Txt("Tej grupy nie można sterować z panelu.", T.s16, C.Mut)
                }
            }
        }
    }
}

/** Niska grupa: w jednym rzedzie nazwa i przyciski obok siebie, w dwoch przyciski pod nazwa. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupLow(g: GroupView, rows: Int, actions: Asking, hold: (Int, Int) -> Unit) {
    val one = rows == 1
    val whole = when (g.kind) { Kind.GATE -> Op.HOLD; Kind.LOCK -> Op.A; else -> null }
    val shape = RoundedCornerShape(if (one) 12.dp else 16.dp)
    val open = { hold(P.SUBJECT_GROUP, g.id) }
    val small = T.s16.copy(fontSize = T.s16.fontSize * 0.82f)
    val name: @Composable (Modifier) -> Unit = { m ->
        Row(if (whole != null) m else m.holds(g.id, open), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(26.dp).drawWithContent { drawContent(); if (!g.online) drawOffline() }, contentAlignment = Alignment.Center) { Icon(Icons.of(g.func), null, Modifier.height(20.dp).widthIn(max = 26.dp), tint = if (g.active) C.Yellow else C.Mut) }
            Column(Modifier.weight(1f)) {
                Txt(g.name, T.s16, lines = 1)
                if (g.state.isNotEmpty()) Txt(g.state, small, if (g.active) C.Yellow else C.Mut, lines = 1)
            }
        }
    }
    val high = if (one) 38.dp else 44.dp
    val keys: @Composable (Modifier) -> Unit = { m ->
        fun send(op: Op) = actions.group(op, g.id)
        @Composable
        fun B(text: String, label: String, op: Op) = Btn({ send(op) }, m.height(high), text, label = "$label: ${g.name}", style = if (one || g.kind == Kind.HVAC) small else T.s16, enabled = g.online, pad = PaddingValues(horizontal = 2.dp))
        @Composable
        fun I(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, op: Op) = Btn({ send(op) }, m.height(high), icon = icon, label = "$label: ${g.name}", enabled = g.online, pad = PaddingValues(0.dp))
        when (g.kind) {
            Kind.SWITCH -> { B(if (one) "Wł." else "Włącz", "włącz", Op.A); B(if (one) "Wył." else "Wyłącz", "wyłącz", Op.B) }
            Kind.SHUTTER -> { I(Icons.Up, "otwórz", Op.A); I(Icons.Stop, "stop", Op.STOP); I(Icons.Down, "zamknij", Op.B) }
            Kind.VALVE -> { B(if (one) "Otw." else "Otwórz", "otwórz", Op.A); B(if (one) "Zam." else "Zamknij", "zamknij", Op.B) }
            Kind.HVAC -> { B(if (one) "Prog." else "Program", "program", Op.PROGRAM); B(if (one) "Ręcz." else "Ręcznie", "ręcznie", Op.MANUAL); B(if (one) "Wył." else "Wyłącz", "wyłącz", Op.B) }
            else -> {}
        }
    }
    val color = if (!g.active) null else if (g.kind == Kind.SWITCH) C.Yellow else if (g.kind == Kind.HVAC) C.Heat else C.Orange
    val base = Modifier.fillMaxWidth()
        .then(if (whole == null) Modifier else Modifier.ring(shape).clip(shape).combinedClickable(role = Role.Button, onLongClickLabel = "ustawienia: ${g.name}", onLongClick = open) { actions.group(whole, g.id) })
        .background(C.Tile, shape).then(if (color == null) Modifier else Modifier.border(2.dp, color, shape))
    val buttons = g.kind != Kind.READONLY && whole == null
    if (one) Row(base.padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        name(Modifier.weight(1f))
        if (buttons) keys(Modifier.width(if (g.kind == Kind.SWITCH || g.kind == Kind.VALVE) 48.dp else 42.dp))
    }
    else Column(base.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = if (buttons) Arrangement.SpaceBetween else Arrangement.Center) {
        name(Modifier.fillMaxWidth())
        if (buttons) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { keys(Modifier.weight(1f)) }
    }
}

/** Przytrzymanie nazwy otwiera ustawienia sceny albo grupy. */
private fun Modifier.holds(id: Int, open: () -> Unit) = pointerInput(id) { detectTapGestures(onLongPress = { open() }) }

// ---------------- Wybor termometru ----------------
/** Lista: temperatura z pogody albo z wlasnego termometru, z biezacym odczytem. */
@Composable
internal fun TempBox(ui: UiState, actions: Actions, close: () -> Unit) = Shade(close) {
    val own = ui.channels.filter { (it.func == 40 || it.func == 45) && (!it.child || it.id == ui.settings.outdoor) }
    Column(Modifier.width(620.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Txt("Temperatura na górze ekranu", T.s24)
        Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            @Composable
            fun Pick(name: String, value: String, on: Boolean, id: Int) = Btn(
                { actions.change { it.copy(outdoor = id) }; close() }, Modifier.fillMaxWidth().height(56.dp), if (value.isEmpty()) name else "$name · $value", style = T.s20,
                bg = if (on) C.Acc else C.Btn, fg = if (on) C.OnAcc else C.Fg,
            )
            Pick("Z pogody", ui.weather?.let { degrees(it.temp) } ?: "", own.none { it.id == ui.settings.outdoor }, 0)
            for (v in own) key(v.id) { Pick(v.name, v.temp?.let { degrees(it) } ?: "offline", v.id == ui.settings.outdoor, v.id) }
        }
        Btn(close, Modifier.fillMaxWidth().height(48.dp), "Anuluj", style = T.s16, bg = C.Card, fg = C.Mut)
    }
}
