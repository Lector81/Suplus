package io.github.lector81.suplus.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import io.github.lector81.suplus.Weather
import io.github.lector81.suplus.core.AutoBox
import io.github.lector81.suplus.core.autoBox
import io.github.lector81.suplus.core.sortShare
import io.github.lector81.suplus.core.HvacWork
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Event
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.GateLook
import io.github.lector81.suplus.core.PartRole
import io.github.lector81.suplus.core.HvacMode
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.Many
import io.github.lector81.suplus.core.manyOf
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.Section
import io.github.lector81.suplus.core.Tone
import io.github.lector81.suplus.core.ValveAlert
import io.github.lector81.suplus.core.valveWarning
import io.github.lector81.suplus.core.fmt
import io.github.lector81.suplus.core.funcName
import io.github.lector81.suplus.core.isPower
import io.github.lector81.suplus.core.isMeasure
import io.github.lector81.suplus.core.phaseText
import io.github.lector81.suplus.core.powerText
import io.github.lector81.suplus.core.largeOf
import io.github.lector81.suplus.core.sectionOf
import io.github.lector81.suplus.core.counterTexts
import io.github.lector81.suplus.core.stepSetpoint
import kotlinx.coroutines.delay
import java.time.LocalDateTime

private const val GAP = 16
internal val SMALL = setOf(Section.SENSOR, Section.COUNTER, Section.SWITCH, Section.POWER, Section.VALVE)

/** To, czego potrzebuja kafelki oprocz samego kanalu. */
class TileEnv(val settings: Settings, val now: LocalDateTime, val actions: Asking, val ask: (Question) -> Unit, val lamp: (Int) -> Unit, val mode: (Int) -> Unit, val main: Boolean = false, val weather: Weather? = null, val hold: (Int, Int) -> Unit = { _, _ -> }, val menu: ((LayoutCoordinates?, Int) -> Unit)? = null, val details: (Int) -> Unit = {})

/** Sekcje z kafelkami. Uklad jak w SupLans: bramy i termostaty po pol szerokosci, rolety pol, czujniki i swiatla po cwierc. */
@Composable
fun Sections(list: List<ChannelView>, home: Boolean, width: Int, env: TileEnv) {
    val groups = list.groupBy { autoBox(it, home, split = !env.main) }.toSortedMap()
    fun n(s: Section) = groups.entries.sumOf { (k, l) -> if (k.section == s) l.size else 0 }
    val wide = width >= 900
    val small = Section.entries.count { it in SMALL && n(it) > 0 }       // zwarte listy: czujniki, swiatla, wlaczniki, zawory
    val shares = groups.map { (k, l) ->
        val s = k.section
        k to when {
            !home -> if ((s == Section.SHUTTER || s == Section.GATE) && wide) sortShare(groups.size, l.size) else 1f
            s == Section.GATE || s == Section.HVAC ->
                if (wide && n(Section.GATE) in 1..2 && n(Section.HVAC) in 1..2) 0.5f else 1f
            s == Section.SHUTTER -> if (wide && small > 0) 0.5f else 1f
            s in SMALL && wide && small > 1 && n(Section.SHUTTER) > 0 -> 0.25f
            s in SMALL && small > 1 || wide && n(Section.SHUTTER) > 0 -> 0.5f
            else -> 1f
        }
    }
    val rows = ArrayList<List<Pair<AutoBox, Float>>>()
    var row = ArrayList<Pair<AutoBox, Float>>()
    fun flush() {
        val sum = row.sumOf { it.second.toDouble() }.toFloat()
        rows += row.map { it.first to it.second / sum }                  // niepelny wiersz wypelnia cala szerokosc
        row = ArrayList()
    }
    for (p in shares) {
        if (row.sumOf { it.second.toDouble() } + p.second > 1.001) flush()
        row += p
    }
    if (row.isNotEmpty()) flush()

    Column(verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
        for (r in rows) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
            for ((s, share) in r) {
                val w = (width * share).toInt() - (if (share < 1f) GAP else 0) - 40
                Box(Modifier.weight(share).fillMaxHeight()) { SectionCard(s, groups.getValue(s), w, env) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionCard(box: AutoBox, list: List<ChannelView>, inner: Int, env: TileEnv) {
    val s = box.section
    val settings = env.settings
    val actions = env.actions
    Column(Modifier.fillMaxWidth().fillMaxHeight().background(C.Card, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
            val shape = RoundedCornerShape(10.dp)
            // numer boksu jest taki sam jak w ukladzie, ktory powstanie z tej sekcji
            val menu = env.menu?.let { m -> { m(at, box.id) } }
            Box(
                Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { at = it }.ring(shape).clip(shape)
                    .then(if (menu == null) Modifier else Modifier.combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = "menu boksu ${box.title}", onLongClick = menu, onClick = { if (keys) menu() })),
                contentAlignment = Alignment.CenterStart,
            ) { Txt(box.title, T.s16.copy(letterSpacing = T.s16.fontSize / 16), C.Mut, lines = 1) }
            // karta uklada sie sama: przyciski sa tylko tam, gdzie do 0.6.4 bylo "Zamknij wszystkie"
            manyOf(list)?.takeIf { it == Many.SHUTTERS && settings.rollMany }?.let { ManyButtons(it, list, actions, inner < 370) }
        }
        val window = s == Section.SHUTTER && settings.shutterWindow && (settings.shutterHome || !env.main)
        val big = settings.bigTiles && (s == Section.SWITCH || s == Section.POWER || s == Section.VALVE)
        val columns = if (big) (inner / 200).coerceIn(1, 6) else if (window) (inner / 230).coerceIn(1, 5) else if (s == Section.SHUTTER) (if (inner >= 1000) 2 else 1) else if (inner >= 1000) 3 else if (inner >= 480) 2 else 1
        val cell = (inner - (columns - 1) * 12) / columns
        val gap = if (s in SMALL || s == Section.SHUTTER && !window) 10 else 12
        Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
            for (chunk in list.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (v in chunk) key(v.id) {
                    Box(Modifier.weight(1f)) {
                        ChannelCell(v, s, cell, big, window, env)
                    }
                }
                repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Kafelek kanalu w sekcji albo boksie; [cell] = szerokosc komorki. */
@Composable
internal fun ChannelCell(v: ChannelView, s: Section, cell: Int, big: Boolean, window: Boolean, env: TileEnv, rows: Int = 0) {
    val settings = env.settings
    val actions = env.actions
        when (s) {
            Section.GATE -> GateTile(v, cell >= 300, env, rows)
            Section.HVAC -> HvacTile(v, cell - 28, actions, env.details, if (settings.fineStep) 1 else 5, rows) { env.mode(v.id) }
            Section.SHUTTER -> if (window) ShutterTile(v, actions, env.weather, env.details) else if (rows > 0) ShutterGrid(v, cell, rows, actions, env.details) else if (cell < 420) ShutterSmall(v, actions, env.details) else ShutterRow(v, actions, env.details)
            Section.SWITCH, Section.POWER, Section.VALVE -> SwitchTile(v, big, cell < 260, env)
            Section.METER -> if (v.meter?.power != null) MeterTile(v, env.details) else MediaTile(v, env.now, env.details)
            Section.TEMP -> TempTile(v, env.now, env.details)
            Section.SENSOR, Section.COUNTER -> if (big) SensorTile(v, env.now, env.details) else SensorRow(v, cell >= 300, env.now, env.details)
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TileBox(frame: Color? = null, tap: (() -> Unit)? = null, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().then(if (tap == null) Modifier else RoundedCornerShape(16.dp).let { s -> Modifier.ring(s).clip(s).combinedClickable(onLongClick = tap, onClick = tap) }).background(C.Tile, RoundedCornerShape(16.dp)).frame(frame, 16).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) { content() }

/** Kolorowa ramka: urzadzenie wlasnie dziala albo wymaga uwagi. */
private fun Modifier.frame(color: Color?, radius: Int) = if (color == null) this else border(2.dp, color, RoundedCornerShape(radius.dp))

@Composable
private fun KindIcon(v: ChannelView, color: Color, size: Int = 20) {
    // osobny czujnik bramy: ta sama ikona co brama, zamknieta albo otwarta
    val own = LocalOwnIcons.current[v.id]?.let { imageOf(v, it) }
    if (own != null) return OwnIcon(own, v, size + 6)
    val base = LocalTileIcons.current[v.id]?.let { ROOM_ICONS[it]?.value }
    val gate = if (base != null) null else if (v.kind == Kind.READONLY && v.look != null) GateIcons.of(v.look, if (v.event == Event.ON) Gate.OPEN else Gate.CLOSED) else null
    val wide = if (gate != null) size + 10 else size + 2
    Box(Modifier.size(wide.dp, (size + 2).dp).drawWithContent { drawContent(); if (!v.online) drawOffline() }, contentAlignment = Alignment.Center) {
        Icon(base ?: gate ?: Icons.of(v.func), null, Modifier.height(size.dp).widthIn(max = wide.dp), tint = color)
    }
}

/** Obrazek z SUPLA Cloud w swoich kolorach; bez lacznosci wyblakly i z wykrzyknikiem. */
@Composable
private fun OwnIcon(image: ImageBitmap, v: ChannelView, size: Int, away: Boolean = !v.online, describe: String? = null) = Image(
    image, describe, Modifier.size(size.dp).drawWithContent { drawContent(); if (away) drawOffline() else v.locked?.let { drawLock(it) } }, alpha = if (v.online) 1f else 0.45f,
)

private fun stateOf(v: ChannelView) = if (!v.online) "offline" else v.state

/** Brama, furtka albo drzwi: dziala caly kafelek, a pytanie zadaje [Asking]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GateTile(v: ChannelView, roomy: Boolean, env: TileEnv, rows: Int = 0) {
    val op = when {
        v.kind == Kind.LOCK || v.gate == Gate.CLOSED -> Op.A
        v.gate == Gate.OPEN -> Op.B
        else -> Op.HOLD                                      // stan nieznany albo brama w polowie: impuls
    }
    val shape = RoundedCornerShape(16.dp)
    val color = gateColor(v)
    val base = Modifier.fillMaxWidth().ring(shape).clip(shape).background(C.Tile).frame(color.takeIf { it == C.Orange }, 16)
        .combinedClickable(role = Role.Button, onLongClickLabel = "ustawienia: ${v.name}", onLongClick = { env.details(v.id) }) { env.actions.send(op, v.id) }
    if (rows >= 3) return Box(base.padding(12.dp)) {          // wysoki: duza ikona nad nazwa
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GateIcon(v, env.settings.gateLooks[v.id] ?: v.look, if (rows == 3) 72 else 96)
            Txt(v.name, T.s20, if (v.online) C.Fg else C.Mut, lines = if (rows == 3) 1 else 2, align = TextAlign.Center)
        }
        Box(Modifier.align(Alignment.TopEnd)) { BatteryIcon(v.battery) }
    }
    if (rows == 1) return Row(base.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GateIcon(v, env.settings.gateLooks[v.id] ?: v.look, 26)
        Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, Modifier.weight(1f), lines = 2)
        BatteryIcon(v.battery)
    }
    Row(
        base.heightIn(min = 84.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (roomy) 16.dp else 12.dp),
    ) {
        GateIcon(v, env.settings.gateLooks[v.id] ?: v.look, if (roomy) 40 else 32)
        Txt(v.name, T.s20, if (v.online) C.Fg else C.Mut, Modifier.weight(1f), lines = 2)
        BatteryIcon(v.battery)
    }
}

/** Zielona = zamknieta, pomaranczowa = uchylona albo otwarta, szara = panel nie zna polozenia. */
internal fun gateColor(v: ChannelView): Color = when (v.gate) {
    Gate.CLOSED -> C.Green
    Gate.OPEN, Gate.PARTIAL -> C.Orange
    else -> C.Mut
}

/** Ksztalt i kolor zastepuja napis ze stanem; wykrzyknik takze wtedy, gdy milczy sam czujnik. */
@Composable
internal fun GateIcon(v: ChannelView, look: GateLook?, height: Int) {
    val image = LocalTileIcons.current[v.id]?.let { ROOM_ICONS[it]?.value } ?: GateIcons.of(look, v.gate)
    val away = !v.online || v.parts.any { it.role == PartRole.SENSOR && !it.online }
    val own = LocalOwnIcons.current[v.id]?.let { imageOf(v, it) }
    if (own != null) return OwnIcon(own, v, height, away, "${v.name}: ${if (!v.online) "offline" else v.state.ifEmpty { "bez czujnika" }.lowercase()}")
    Box(
        Modifier.size((height * 1.6f).dp, height.dp).semantics { contentDescription = "${v.name}: ${if (!v.online) "offline" else v.state.ifEmpty { "bez czujnika" }.lowercase()}" }
            .drawWithContent { drawContent(); if (away) drawOffline() else v.locked?.let { drawLock(it) } },
        contentAlignment = Alignment.Center,
    ) { Icon(image, null, Modifier.height(height.dp).width((height * image.viewportWidth / image.viewportHeight).dp), tint = gateColor(v)) }
}

@Composable
private fun HvacTile(v: ChannelView, width: Int, actions: Actions, details: (Int) -> Unit = {}, by: Int = 5, rows: Int = 0, onMode: () -> Unit) {
    // zmiany z przyciskow zbieramy przez chwile i wysylamy raz; na ekranie widac je od razu
    var wanted by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(wanted) {
        val w = wanted ?: return@LaunchedEffect
        delay(700)
        actions.send(Op.TEMP, v.id, w)
        delay(8000)                                          // serwer nie potwierdzil: pokaz prawdziwa wartosc
        wanted = null
    }
    LaunchedEffect(v.set.lo) { if (wanted == v.set.lo) wanted = null }
    val active = v.online && v.mode != HvacMode.OFF && v.set.ok
    val shown = wanted ?: v.set.lo
    fun step(d: Int) { wanted = stepSetpoint(v.func, wanted ?: v.set.lo, d) }  // biezacy stan: szybkie dotkniecia sie sumuja

    val tight = width < 250                                  // cztery termostaty obok bram na ekranie glownym
    val color = workColor(v.work)
    if (rows in 1..2) return HvacLow(v, rows, shown.takeIf { active }, color, details, onMode) { step(if (it) by else -by) }
    TileBox(color) {
    Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (v.online) WorkIcon(v.work) else Box(Modifier.drawWithContent { drawContent(); drawOffline() }) { WorkIcon(v.work) }
        Column(Modifier.weight(1f).opens(v, details)) {
            Txt(v.name, T.s20, lines = 1)
            if (v.master != null) Txt("${if (tight) "podrz." else "podrzędny:"} ${v.master}", T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Mut, lines = 1)
        }
        if (!tight) BatteryIcon(v.battery)
        val mode = when (v.mode) {
            HvacMode.OFF -> "Włącz"
            HvacMode.PROGRAM -> "Program"
            HvacMode.MANUAL -> "Ręcznie"
        }
        if (v.online) Btn(
            onMode, Modifier.height(32.dp), mode, label = "zmień tryb termostatu",
            style = T.s16, pad = PaddingValues(horizontal = 9.dp),
        )
    }
    // duza jest temperatura w pokoju; bez termometru zostaje na jej miejscu zadana
    val set = if (active) fmt("%.1f°", shown / 10.0) else "--"
    val temp = v.temp
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(if (temp != null) fmt("%.1f°", temp) else set, if (tight) T.s36.copy(fontSize = 30.sp) else T.s36, color ?: if (v.online) C.Fg else C.Mut, lines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val percent = v.opening?.takeIf { v.work == HvacWork.HEATING || v.work == HvacWork.COOLING }
                val work = if (percent == null) workText(v.work) else if (tight && v.battery != null) "$percent%" else "${workText(v.work)} $percent%"
                Txt(work, T.s16, color ?: C.Mut, Modifier.weight(1f, fill = false), lines = 1)
                if (tight) BatteryIcon(v.battery)
            }
        }
        val button = if (tight) 42 else 50
        Btn({ step(-by) }, Modifier.size(button.dp), "−", label = "chłodniej", style = T.s24, shape = CircleShape, enabled = active, pad = PaddingValues(0.dp))
        Column(Modifier.width(if (tight) 54.dp else 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (temp != null) Txt(set, if (tight) T.s20.copy(fontSize = 18.sp) else T.s24, if (active) C.Fg else C.Mut, lines = 1)
            Txt(if (active) "ustaw" else "", T.s16.copy(fontSize = 14.sp), C.Mut, lines = 1)
        }
        Btn({ step(by) }, Modifier.size(button.dp), "+", label = "cieplej", style = T.s24, shape = CircleShape, enabled = active, pad = PaddingValues(0.dp))
    }
    if (rows != 3) PartLine(v, width, details)
    }
}

/** Niski termostat: w jednym rzedzie temperatura, zadana i przyciski, w dwoch takze tryb. */
@Composable
private fun HvacLow(v: ChannelView, rows: Int, set: Int?, color: Color?, details: (Int) -> Unit, onMode: () -> Unit, step: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(if (rows == 1) 12.dp else 16.dp)
    val base = Modifier.fillMaxWidth().background(C.Tile, shape).frame(color, if (rows == 1) 12 else 16)
    val goal = set?.let { fmt("%.1f°", it / 10.0) } ?: if (!v.online) "offline" else if (v.mode == HvacMode.OFF) "wyłączony" else "--"
    val temp = v.temp?.let { fmt("%.1f°", it) }
    val icon: @Composable () -> Unit = { if (v.online) WorkIcon(v.work) else Box(Modifier.drawWithContent { drawContent(); drawOffline() }) { WorkIcon(v.work) } }
    @Composable fun Key(text: String, label: String, up: Boolean, size: Int) =
        Btn({ step(up) }, Modifier.size(size.dp), text, label = label, style = T.s24, shape = CircleShape, enabled = set != null, pad = PaddingValues(0.dp))
    if (rows == 1) Row(base.padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon()
        Column(Modifier.weight(1f).padding(start = 2.dp).opens(v, details)) {
            Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, lines = 1)
            Txt(if (temp == null) goal else if (set == null) "$temp · $goal" else "$temp → $goal", T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), color ?: C.Mut, lines = 1)
        }
        Key("−", "chłodniej", false, 38)
        Key("+", "cieplej", true, 38)
    }
    else Column(base.padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            icon()
            Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, Modifier.weight(1f).opens(v, details), lines = 1)
            BatteryIcon(v.battery)
            if (v.online) Btn(onMode, Modifier.height(30.dp), when (v.mode) { HvacMode.OFF -> "Włącz"; HvacMode.PROGRAM -> "Program"; HvacMode.MANUAL -> "Ręcznie" }, label = "zmień tryb termostatu", style = T.s16, pad = PaddingValues(horizontal = 9.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(temp ?: goal, T.s36.copy(fontSize = 30.sp), color ?: if (v.online) C.Fg else C.Mut, Modifier.weight(1f), lines = 1)
            Key("−", "chłodniej", false, 42)
            if (temp != null && set != null) Txt(goal, T.s20.copy(fontSize = 18.sp), lines = 1)
            Key("+", "cieplej", true, 42)
        }
    }
}

@Composable
private fun ShutterRow(v: ChannelView, actions: Actions, details: (Int) -> Unit = {}) {
    val p = rememberPosition(v.level)
    val shown = p.shown
    Row(
        Modifier.fillMaxWidth().height(60.dp).background(C.Tile, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!v.online) OfflineMark()
        Txt(v.name, T.s20, if (v.online) C.Fg else C.Mut, Modifier.width((if (v.parts.isEmpty()) 170 else 136).dp - (if (v.online) 0 else 18).dp).opens(v, details), lines = 1)
        PartIcons(v, details)
        BatteryIcon(v.battery)
        Bar(shown, Modifier.weight(1f), v.name, v.online, onMove = { p.drag = it }) {
            p.target = it
            actions.send(Op.SET, v.id, it)
        }
        Txt(if (!v.online) "offline" else shown?.let { "$it%" } ?: "--", T.s16, C.Mut, Modifier.width(if (v.online) 48.dp else 64.dp), lines = 1, align = TextAlign.End)
        ShutterButtons(v, actions)
    }
}

/** Roleta w waskim boksie: nazwa nad przyciskami. */
@Composable
private fun ShutterSmall(v: ChannelView, actions: Actions, details: (Int) -> Unit = {}) = Column(
    Modifier.fillMaxWidth().background(C.Tile, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!v.online) OfflineMark()
        Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, Modifier.weight(1f).opens(v, details), lines = 1)
        PartIcons(v, details)
        BatteryIcon(v.battery)
        Txt(if (!v.online) "offline" else v.level?.let { "$it%" } ?: "--", T.s16, C.Mut, lines = 1)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { ShutterButtons(v, actions, 64) }
}

/** Roleta na siatce: wysokosc wybiera uzytkownik, a suwak pojawia sie, gdy jest na niego miejsce. */
@Composable
private fun ShutterGrid(v: ChannelView, cell: Int, rows: Int, actions: Actions, details: (Int) -> Unit) {
    if (cell >= 420 && rows == 1) return ShutterRow(v, actions, details)
    if (cell < 420 && rows == 2) return ShutterSmall(v, actions, details)
    val p = rememberPosition(v.level)
    val level = if (!v.online) "offline" else p.shown?.let { "$it%" } ?: "--"
    val name = if (v.online) C.Fg else C.Mut
    if (rows == 1) return Row(
        Modifier.fillMaxWidth().background(C.Tile, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!v.online) OfflineMark()
        Column(Modifier.weight(1f).opens(v, details)) {
            Txt(v.name, T.s16, name, lines = 1)
            Txt(level, T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Mut, lines = 1)
        }
        ShutterButtons(v, actions, 40, 38)
    }
    val bar: @Composable (Modifier) -> Unit = { m ->
        Bar(p.shown, m, v.name, v.online, onMove = { p.drag = it }) {
            p.target = it
            actions.send(Op.SET, v.id, it)
        }
    }
    Column(Modifier.fillMaxWidth().background(C.Tile, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!v.online) OfflineMark()
            Txt(v.name, T.s20, name, Modifier.weight(1f).opens(v, details), lines = 1)
            PartIcons(v, details)
            BatteryIcon(v.battery)
            Txt(level, T.s16, C.Mut, lines = 1)
        }
        if (cell >= 420) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            bar(Modifier.weight(1f).padding(end = 6.dp))
            ShutterButtons(v, actions, 64, 48)
        }
        else {
            bar(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { ShutterButtons(v, actions, 68, 52) }
        }
    }
}

/** Czujnik, termometr albo licznik na siatce: wiersz, duzy odczyt albo pelny kafelek. */
@Composable
internal fun MeasureGrid(v: ChannelView, cell: Int, rows: Int, full: Boolean, env: TileEnv) {
    if (rows == 1) SensorRow(v, cell >= 300, env.now, env.details)
    else if (!simple(v)) MeterTile(v, env.details)
    else if (full && rows > 2 && v.meter?.power == null) { if (largeOf(v) == Section.TEMP) TempTile(v, env.now, env.details) else MediaTile(v, env.now, env.details) }
    else ReadingTile(v, env.now, env.details)
}

/** Swiatlo, wlacznik albo zawor: maly wiersz lub duzy kafelek. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwitchTile(v: ChannelView, big: Boolean, tight: Boolean, env: TileEnv) {
    // w zaworach SUPLA wartosc niezerowa oznacza zamkniety, dlatego stan bierzemy ze zdarzenia, a nie z samej wartosci
    val on = v.online && v.event == Event.ON
    val alert = v.valve != ValveAlert.NONE
    val light = v.light
    val level = v.level
    val counter = counterTexts(v)                            // z przypisanego licznika
    val text = when {
        !v.online -> "offline"
        alert -> v.valve.text
        v.kind == Kind.VALVE -> v.state
        on && level != null && level > 0 -> if (tight && !big) "$level%" else "Wł. $level%"
        else -> if (on) "Wł." else "Wył."
    }
    val (color, back) = when {
        alert -> (if (v.valve == ValveAlert.MOTOR) C.Orange else C.Red) to C.LitAlert
        !on -> null to C.Tile
        v.kind == Kind.VALVE -> C.Blue to C.LitWater
        v.func == 970 -> C.Heat to C.Lit
        isPower(v.func) -> C.Green to C.LitPower
        else -> C.Yellow to C.Lit
    }
    val rgb = light?.color
    val glow = if (rgb != null && (light.glow ?: 0) > 0 && rgb != 0) Color(0xFF000000 or rgb.toLong()) else null
    val open = if (light != null) ({ env.lamp(v.id) }) else null
    val hold = open ?: { env.details(v.id) }
    val shape = RoundedCornerShape((if (big) 16 else 12).dp)
    val base = Modifier.fillMaxWidth().ring(shape).clip(shape).background(back).frame(color, if (big) 16 else 12)
        .combinedClickable(role = Role.Button, onLongClick = hold) {
            val warning = if (on || !v.online) "" else valveWarning(v.valve)
            if (warning.isEmpty()) env.actions.send(Op.HOLD, v.id)
            else env.ask(Question("Otworzyć: ${v.name}?", warning, "Otwórz") { env.actions.send(Op.A, v.id, 1) })
        }
    val name = if (v.online) C.Fg else C.Mut
    val flood = v.parts.filter { it.flood && it.active }.joinToString { it.name }
    val lampButton: @Composable () -> Unit = {
        if (open != null) Btn(open, Modifier.size(36.dp), icon = Icons.Sliders, iconSize = 18, label = "ustaw światło: ${v.name}", bg = glow ?: C.Btn, fg = if (glow != null && glow.luminance() > 0.35f) C.Bg else C.Fg, shape = CircleShape, pad = PaddingValues(0.dp))
    }
    if (big) Column(base.height(104.dp).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KindIcon(v, color ?: C.Mut, 22)
            Txt(v.name, T.s16, name, Modifier.weight(1f), lines = 1)
            BatteryIcon(v.battery)
        }
        if (counter.isNotEmpty()) Fitting(counter)
        Row(Modifier.height(if (counter.isEmpty()) 36.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(text, if (alert) T.s20 else T.s24, color ?: C.Mut, Modifier.weight(1f), lines = 1)
            PartIcons(v, env.details)
            lampButton()
        }
    }
    else Row(base.height(50.dp).padding(start = 12.dp, end = if (open != null) 7.dp else 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KindIcon(v, color ?: C.Mut)
        Column(Modifier.weight(1f)) {
            Txt(v.name, T.s16, name, lines = 1)
            if (flood.isNotEmpty()) Txt(if (flood.contains("zalan", ignoreCase = true)) flood else "Zalanie: $flood", T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Red, lines = 1)
            else if (counter.isNotEmpty()) Fitting(counter)
        }
        PartIcons(v, env.details)
        BatteryIcon(v.battery)
        Txt(text, T.s16, color ?: name, lines = 1)
        lampButton()
    }
}

/** Wszystkie wartosci w jednej linii, a gdy sie nie mieszcza, tylko pierwsza. */
@Composable
private fun Fitting(texts: List<String>) = Layout(
    { texts.forEachIndexed { i, t -> Txt(if (i == 0) t else " · $t", T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Mut, lines = 1) } }, Modifier.fillMaxWidth(),
) { items, c ->
    val fits = items.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } <= c.maxWidth
    val shown = (if (fits) items else items.take(1)).map { it.measure(Constraints(maxWidth = c.maxWidth)) }
    val x = shown.sumOf { it.width }
    layout(maxOf(x, c.minWidth), shown.maxOf { it.height }) {
        var at = 0
        for (p in shown) { p.placeRelative(at, 0); at += p.width }
    }
}

fun measureText(v: ChannelView): String =
    listOfNotNull(v.temp?.let { fmt("%.1f °C", it) }, v.hum?.let { fmt("%.0f%%", it) }).joinToString(" · ")

@Composable
private fun SensorRow(v: ChannelView, roomy: Boolean, now: LocalDateTime, details: (Int) -> Unit = {}) {
    val measure = measureText(v)
    val old = v.old
    val power = v.meter?.power
    @Composable fun two(main: String, small: String, color: Color) = Column(horizontalAlignment = Alignment.End) {
        Txt(main, T.s16, color, lines = 1)
        Txt(small, T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Mut, lines = 1)
    }
    // kolor dopiero wtedy, gdy czujnik cos wykryl: zalanie na czerwono, reszta na pomaranczowo
    val active = v.online && v.event == Event.ON
    val color = if (active) (if (v.func == 1000) C.Red else C.Orange) else null
    val sensor = v.event != Event.NONE || !v.online
    val shape = RoundedCornerShape(12.dp)
    val state = v.state.ifEmpty { "--" }
    val tint = color ?: if (!v.online || v.event == Event.OFF) C.Mut else colorOf(v.tone)
    Row(
        Modifier.fillMaxWidth().height(50.dp).background(if (!active) C.Tile else if (v.func == 1000) C.LitAlert else C.Lit, shape).frame(color, 12).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KindIcon(v, tint)
        Column(Modifier.weight(1f).opens(v, details)) {
            Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, lines = 1)
            if (!roomy && sensor && old == null) Txt(state, T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), color ?: C.Mut, lines = 1)
        }
        PartIcons(v, details)
        BatteryIcon(v.battery)
        if (old != null) two(old.state, seenText(old, now), C.Mut)
        else if (power != null) two(powerText(power), v.state + tail(v), C.Fg)
        else if (v.online && measure.isNotEmpty()) Txt(measure, T.s16, lines = 1)
        else if (roomy || !sensor) Txt(state + tail(v), T.s16, tint, lines = 1)
    }
}

/** Duzy czujnik: stan wielkimi literami, wysokosc jak duze swiatlo. */
@Composable
private fun SensorTile(v: ChannelView, now: LocalDateTime, details: (Int) -> Unit) {
    val old = v.old
    val power = v.meter?.power
    val measure = measureText(v)
    val active = v.online && v.event == Event.ON
    val color = if (active) (if (v.func == 1000) C.Red else C.Orange) else null
    val main = if (old != null) old.state else if (power != null) powerText(power) else if (v.online && measure.isNotEmpty()) measure else v.state.ifEmpty { "--" }
    val small = if (old != null) "odczyt ${seenText(old, now)}" else if (power != null) v.state + tail(v) else v.span.let { if (it.isEmpty()) "" else "ostatnie $it" }
    val tint = color ?: if (!v.online || v.event == Event.OFF) C.Mut else colorOf(v.tone)
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 110.dp).ring(shape).clip(shape).combinedClickable(onLongClick = { details(v.id) }, onClick = { details(v.id) })
            .background(if (!active) C.Tile else if (v.func == 1000) C.LitAlert else C.Lit, shape).frame(color, 16).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KindIcon(v, tint, 22)
            Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, Modifier.weight(1f), lines = 1)
            PartIcons(v, details)
            BatteryIcon(v.battery)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(main, T.s24, if (old != null) C.Mut else if (power != null || measure.isNotEmpty()) C.Fg else tint, Modifier.weight(1f), lines = 1)
            if (small.isNotEmpty()) Txt(small, T.s16.copy(fontSize = 13.sp, lineHeight = 15.sp), C.Mut, lines = 1)
        }
    }
}

/** Duzy odczyt na ekranie glownym i wlasnych: cyfry jak na termostacie, a wysokosc jak duze swiatlo. */
@Composable
internal fun ReadingTile(v: ChannelView, now: LocalDateTime, details: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val old = v.old
    val t = v.temp ?: old?.temp
    val h = v.hum ?: old?.hum
    val power = v.meter?.power
    val measure = isMeasure(v.func)
    val main = when {
        measure && t != null -> fmt("%.1f°", t)
        measure && h != null -> fmt("%.0f%%", h)
        power != null -> powerText(power)
        v.online && !measure -> v.state.ifEmpty { "--" }
        else -> old?.state ?: "--"
    }
    val small = when {
        old != null -> "odczyt ${seenText(old, now)}"
        measure && t != null && h != null -> fmt("wilgotność %.0f%%", h)
        measure && t == null && h != null -> "wilgotność"
        power != null -> listOf(v.state + tail(v), v.meter?.phases?.singleOrNull()?.let { phaseText(it, false) } ?: "").filter { it.isNotEmpty() }.joinToString(" · ")
        v.span.isNotEmpty() -> "ostatnie ${v.span}"
        !v.online -> "offline"
        measure -> ""
        else -> funcName(v.func)
    }
    val tint = if (!v.online) C.Mut else if (isPower(v.func) || power != null) C.Yellow else C.Blue
    Column(
        Modifier.fillMaxWidth().heightIn(min = 110.dp).ring(shape).clip(shape).combinedClickable(onLongClick = { details(v.id) }, onClick = { details(v.id) }).background(C.Tile, shape).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KindIcon(v, tint, 18)
            Txt(v.name, T.s16, if (v.online) C.Fg else C.Mut, Modifier.weight(1f), lines = 1)
            BatteryIcon(v.battery)
        }
        Txt(main, T.s36, if (old == null && v.online) C.Fg else C.Mut, lines = 1)
        Txt(small, T.s16.copy(fontSize = 14.sp, lineHeight = 17.sp), C.Mut, lines = 1)
    }
}

private fun tail(v: ChannelView) = if (v.span.isEmpty()) "" else " / ${v.span}"

/** Licznik energii: duza moc, pod nia napiecie i prad (przy trzech fazach kazda osobno) oraz zuzycie. */
@Composable
private fun MeterTile(v: ChannelView, details: (Int) -> Unit) = TileBox(tap = { details(v.id) }) {
    val m = v.meter
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        KindIcon(v, C.Yellow, 22)
        Txt(v.name, T.s20, modifier = Modifier.weight(1f), lines = 1)
    }
    Txt(m?.power?.let { powerText(it) } ?: v.state, T.s36, lines = 1)
    val phases = m?.phases ?: emptyList()
    if (phases.size == 1) Txt(phaseText(phases[0], false), T.s16, C.Mut, lines = 1)
    else for (p in phases) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt("L${p.number}", T.s16, C.Blue, lines = 1)
        Txt(phaseText(p, true), T.s16, C.Mut, lines = 1)
    }
    val given = m?.given
    if (m?.taken != null && given != null && given > 0) {                    // licznik dwukierunkowy, np. przy fotowoltaice
        Txt(if (v.span.isEmpty()) "Pobrana ${fmt("%.2f kWh", m.taken!!)}" else "Pobrana ${v.state} / ${v.span}", T.s16, C.Mut, lines = 1)
        Txt("Oddana ${fmt("%.2f kWh", given)}", T.s16, C.Green, lines = 1)
    } else if (m?.power != null) Txt(v.state + tail(v), T.s16, C.Mut, lines = 1)
}

/** Licznik wody, gazu albo ciepla; gdy milczy, ostatni odczyt z godzina. */
@Composable
private fun MediaTile(v: ChannelView, now: LocalDateTime, details: (Int) -> Unit) = TileBox(tap = { details(v.id) }) {
    val color = when (v.func) {
        330 -> C.Blue
        320 -> C.Orange
        310, 315 -> C.Yellow
        else -> C.Heat
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        KindIcon(v, if (v.online) color else C.Mut, 22)
        Txt(v.name, T.s20, modifier = Modifier.weight(1f), lines = 2)
        BatteryIcon(v.battery, percent = true)
        if (!v.online) Chip("offline", C.Mut)
    }
    val old = v.old
    Txt(if (v.online) v.state else old?.state ?: "--", T.s36, if (v.online) C.Fg else C.Mut, lines = 1)
    Txt(if (!v.online && old != null) "odczyt ${seenText(old, now)}" else if (v.span.isNotEmpty()) "ostatnie ${v.span}" else funcName(v.func), T.s16, C.Mut, lines = 1)
}

@Composable
private fun TempTile(v: ChannelView, now: LocalDateTime, details: (Int) -> Unit) = TileBox(tap = { details(v.id) }) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        KindIcon(v, if (v.online) C.Blue else C.Mut, 22)
        Txt(v.name, T.s20, modifier = Modifier.weight(1f), lines = 2)
        BatteryIcon(v.battery, percent = true)
        if (!v.online) Chip("offline", C.Mut)
    }
    val old = v.old
    val t = v.temp ?: old?.temp
    val h = v.hum ?: old?.hum
    Txt(if (t == null && h != null) fmt("%.0f%%", h) else t?.let { fmt("%.1f °C", it) } ?: "--", T.s36, if (old == null) C.Fg else C.Mut)
    val hum = if (h != null && t != null) fmt("wilgotność %.0f%%", h) else if (h != null) "wilgotność" else ""
    Txt(listOfNotNull(hum.ifEmpty { null }, old?.let { "odczyt ${seenText(it, now)}" }).joinToString(" · "), T.s16, C.Mut)
}
