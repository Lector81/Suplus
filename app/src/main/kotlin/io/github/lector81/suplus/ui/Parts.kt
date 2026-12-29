package io.github.lector81.suplus.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import io.github.lector81.suplus.core.Series
import io.github.lector81.suplus.core.seriesOf
import io.github.lector81.suplus.core.Measure
import io.github.lector81.suplus.core.measuresOf
import io.github.lector81.suplus.core.reorder
import kotlin.math.roundToInt
import io.github.lector81.suplus.core.ItemKind
import io.github.lector81.suplus.core.Boxes
import io.github.lector81.suplus.core.BoxItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import java.time.ZoneId
import java.time.LocalDateTime
import java.time.Instant
import io.github.lector81.suplus.core.funcName
import io.github.lector81.suplus.core.amountText
import io.github.lector81.suplus.core.awayText
import io.github.lector81.suplus.core.Period
import io.github.lector81.suplus.core.CounterRef
import io.github.lector81.suplus.Usage
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.GateLook
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.P
import io.github.lector81.suplus.core.askOf
import io.github.lector81.suplus.core.Part
import io.github.lector81.suplus.core.PartRole
import io.github.lector81.suplus.core.fmt
import io.github.lector81.suplus.core.phaseText
import io.github.lector81.suplus.core.powerText

/** Szary = spokoj, kolor = pracuje, jest otwarte albo alarmuje. */
private fun partColor(p: Part): Color = when {
    !p.online -> C.Mut
    p.role == PartRole.MAIN || p.role == PartRole.AUX -> C.Blue
    !p.active -> C.Mut
    p.role == PartRole.PUMP -> C.Green
    p.role == PartRole.SOURCE -> C.Heat
    p.flood -> C.Red
    else -> C.Orange
}

/** Pomaranczowy wykrzyknik w rogu ikony: brak lacznosci. Obwodka w kolorze kafelka oddziela go od ikony. */
internal fun DrawScope.drawOffline() {
    val u = 1.dp.toPx()
    val x = size.width - 2 * u
    val h = size.height
    drawLine(C.Tile, Offset(x, h - 13 * u), Offset(x, h - u), 7 * u, StrokeCap.Round)
    drawLine(C.Orange, Offset(x, h - 13 * u), Offset(x, h - 6 * u), 3 * u, StrokeCap.Round)
    drawCircle(C.Orange, 1.8f * u, Offset(x, h - 1.5f * u))
}

/** Ten sam wykrzyknik tam, gdzie kafelek nie ma ikony: przy nazwie bramy, rolety i termostatu. */
@Composable
internal fun OfflineMark() = Box(Modifier.size(width = 8.dp, height = 20.dp).semantics { contentDescription = "offline" }.drawWithContent { drawOffline() })

/** Ikona przypisanego kanalu. Zostaje takze w spoczynku, a bez lacznosci ma wykrzyknik. */
@Composable
internal fun PartIcon(p: Part, size: Int = 20) {
    val color = partColor(p)
    Box(
        Modifier.size((size + 2).dp).semantics { contentDescription = "${p.name}: ${p.state.lowercase()}" }.drawWithContent {
            drawContent()
            if (!p.online) drawOffline()
        },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.of(p.func), null, Modifier.height(size.dp).widthIn(max = (size + 2).dp), tint = color) }
}

/** Dotkniecie nazwy otwiera szczegoly, a przytrzymanie takze ustawienia kanalu, ktorym mozna sterowac. Pilot trafia w same ikony. */
internal fun Modifier.opens(v: ChannelView, open: (Int) -> Unit): Modifier {
    val parts = v.parts.isNotEmpty()
    return pointerInput(v.id, parts) { detectTapGestures(onLongPress = { open(v.id) }, onTap = { if (parts) open(v.id) }) }
}

/** Same ikony, np. przy rolecie albo zaworze. */
@Composable
internal fun PartIcons(v: ChannelView, open: (Int) -> Unit) {
    if (v.parts.isEmpty()) return
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.ring(shape).clip(shape).clickable(onClickLabel = "szczegóły: ${v.name}") { open(v.id) }.heightIn(min = 36.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { for (p in v.parts) PartIcon(p) }
}

/** Podpis ikony. less: 0 = pelny, 1 = tylko temperatura, 2 = sama ikona. */
private fun caption(p: Part, less: Int): String? {
    val temp = p.temp?.let { fmt("%.1f°", it) }
    return when {
        less == 2 -> null
        less == 1 -> temp
        p.role == PartRole.SOURCE -> null
        p.role == PartRole.AUX -> "${p.label} ${temp ?: "--"}"
        p.role == PartRole.SENSOR && p.online -> "${p.label} ${p.state.lowercase()}"
        else -> p.label
    }
}

/**
 * Dolna linia termostatu: pompa, zrodlo ciepla, dodatkowy termometr i czujnik. Termometr glowny jest juz na kafelku.
 * Gdy podpisy nie mieszcza sie w jednej linii, zostaja temperatury, a jesli i one sa za dlugie - same ikony.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PartLine(v: ChannelView, width: Int, open: (Int) -> Unit) {
    val parts = v.parts.filter { it.role != PartRole.MAIN }
    if (parts.isEmpty()) return
    val shape = RoundedCornerShape(8.dp)
    val style = T.s16.copy(fontSize = 14.sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val texts = remember(parts, width, density) {
        fun long(less: Int) = parts.sumOf { p -> 20.0 + (caption(p, less)?.let { 5 + with(density) { measurer.measure(it, style, maxLines = 1).size.width.toDp().value.toDouble() } } ?: 0.0) } + (parts.size - 1) * 16 + 6
        val less = (0..1).firstOrNull { long(it) <= width } ?: 2
        parts.map { caption(it, less) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
        FlowRow(
            Modifier.fillMaxWidth().ring(shape).clip(shape).clickable(onClickLabel = "szczegóły: ${v.name}") { open(v.id) }.padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((p, text) in parts.zip(texts)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PartIcon(p, 18)
                if (text != null) Txt(text, style, if (p.active) partColor(p) else if (p.role == PartRole.AUX && p.online) C.Fg else C.Mut, lines = 1)
            }
        }
    }
}

/** Okno po przytrzymaniu: stan i historia, wszystko, co jest przypisane do kanalu (pelne nazwy, stany i baterie), i jego ustawienia. */
@Composable
internal fun HoldBox(v: ChannelView, ui: UiState, page: BoxPage?, actions: Asking, close: () -> Unit) {
    var chart by remember { mutableStateOf(false) }
    Shade({ if (chart) chart = false else close() }, step = chart) {
        val ref = v.chart
        if (chart && ref != null) ChartBox(v, ref, ui, actions) { chart = false } else HoldCard(v, ui, page, actions, close) { chart = true }
    }
}

@Composable
private fun HoldCard(v: ChannelView, ui: UiState, page: BoxPage?, actions: Asking, close: () -> Unit, openChart: () -> Unit) {
    val s = ui.settings
    var moving by remember { mutableStateOf(false) }
    if (moving) {
        val own = ownPage(ui, v)
        return TargetBox(ui, pagesOf(ui).filter { s.pickAny || it.main || it == own }, v, page?.takeIf { p -> Boxes.has(boxesOf(ui, p), BoxItem(ItemKind.CHANNEL, v.id)) }, actions, close)
    }
    DisposableEffect(v.id) {
        if (v.meterRef != null) actions.history(v.id)
        onDispose { actions.history(null) }
    }
    Column(
        Modifier.padding(vertical = 20.dp).width(720.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Txt(v.name, T.s24, lines = 2)
            Txt(listOfNotNull(funcName(v.func), v.room?.name).joinToString(" · "), T.s16, C.Mut, lines = 1)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (v.kind == Kind.GATE || v.kind == Kind.LOCK) Value("Stan", v.state.ifEmpty { "Bez czujnika położenia" })
            else if (v.kind == Kind.READONLY && v.meterRef == null) Value(if (v.online) "Stan" else "Offline", if (v.online) v.state.ifEmpty { "--" } else v.old?.let { "ostatnio ${it.state}" } ?: "--")
            val m = v.meter
            if (v.meterRef == null || v.kind == Kind.SWITCH && v.counter == null) Unit else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val tile = ui.forTile(v)
                val order = measuresOf(tile)
                if (order.size > 1) MeasureOrder(tile, order, actions) else m?.power?.let { Value("Moc", powerText(it)) }
                val one = m?.phases?.singleOrNull()
                if (one != null && order.size > 1) Unit else if (one != null) {
                    one.volts?.let { Value("Napięcie", fmt("%.0f V", it)) }
                    one.amps?.let { Value("Natężenie", fmt("%.2f A", it)) }
                } else for (p in m?.phases ?: emptyList()) Value("Faza L${p.number}", phaseText(p, true))
                m?.given?.takeIf { it > 0 }?.let { Value("Energia oddana", fmt("%.2f kWh", it)) }
                History(v, v.meterRef!!, ui.usage[v.meterRef!!.id], s.periods[v.id] ?: Period.TOTAL, ui.now, actions)
            }
            for (p in v.parts) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PartIcon(p, 24)
                Column(Modifier.weight(1f)) {
                    Txt(p.name, T.s20, lines = 2)
                    Txt(describe(p), T.s16, C.Mut, lines = 1)
                }
                BatteryIcon(p.battery, percent = true)
                Txt(p.state.ifEmpty { "--" }, T.s20, if (p.active) partColor(p) else if (p.online && p.temp != null) C.Fg else C.Mut, lines = 1)
            }
            if (v.chart != null) Btn(openChart, Modifier.fillMaxWidth().height(52.dp), if (seriesOf(v.chart!!.func)[0] == Series.USE) "Wykres zużycia" else "Wykres")
            // gdy kafelek nie pyta, tylko tutaj jest impuls niezalezny od czujnika
            if (v.kind == Kind.GATE && v.online) Btn({ close(); actions.send(Op.HOLD, v.id) }, Modifier.fillMaxWidth().height(52.dp), "Wyślij impuls")
            if (v.kind != Kind.READONLY) askOf(v.func)?.let { AskChoice(s.asks, P.SUBJECT_CHANNEL, v.id, it, actions) }
            if (v.kind == Kind.GATE && v.id !in s.cloudIcons) LookChoice(v, s.gateLooks[v.id], actions)
            if (v.kind != Kind.SHUTTER && v.kind != Kind.HVAC) IconChoice(v, ui, actions)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt("Ustawienia kanału", T.s20)
                ChannelSwitches(v, ui, actions)
                // z karty przenosimy na jej boksy i na Dom; na pozostale karty dopiero po wlaczeniu „Dowolne”
                if (!v.child && page != null && !s.layoutLock) Btn({ moving = true }, Modifier.fillMaxWidth().height(52.dp), "Przenieś do boksu...")
            }
        }
        Btn(close, Modifier.fillMaxWidth().height(56.dp), "Gotowe", style = T.s24, bg = C.Acc, fg = C.OnAcc)
    }
}

/** Pomiary gniazdka z licznikiem: przeciaganie albo strzalki (pilot) zmieniaja kolejnosc na kafelku. */
@Composable
private fun MeasureOrder(v: ChannelView, list: List<Pair<Measure, String>>, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    fun save(l: List<Measure>) = actions.change { s ->
        val all = reorder(v.measures, l)
        s.copy(measures = if (all == Measure.entries.toList()) s.measures - v.id else s.measures + (v.id to all))
    }
    val now by rememberUpdatedState(list.map { it.first })
    val store by rememberUpdatedState(::save)
    var held by remember { mutableStateOf<Measure?>(null) }
    var shift by remember { mutableStateOf(0f) }
    val pitch = with(LocalDensity.current) { 56.dp.toPx() }
    Txt("Na kafelku · przeciągnij za uchwyt, aby zmienić kolejność", T.s16, C.Mut)
    list.forEachIndexed { n, (m, value) ->
        key(m) {
            val lift = held == m
            val shape = RoundedCornerShape(12.dp)
            fun swap(d: Int) = save(list.map { it.first }.toMutableList().apply { add(n + d, removeAt(n)) })
            Row(
                Modifier.fillMaxWidth().zIndex(if (lift) 1f else 0f).graphicsLayer { translationY = if (lift) shift else 0f }.background(C.Btn, shape)
                    .then(if (lift) Modifier.border(2.dp, C.Green, shape) else Modifier).height(48.dp).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "przeciągnij: ${m.title}" }.pointerInput(m) {
                        detectDragGestures(onDragStart = { held = m; shift = 0f }, onDragEnd = { held = null }, onDragCancel = { held = null }) { ch, by ->
                            ch.consume()
                            shift += by.y
                            val at = now.indexOf(m)
                            val to = (at + (shift / pitch).roundToInt()).coerceIn(0, now.size - 1)
                            if (at >= 0 && to != at) { shift -= (to - at) * pitch; store(now.toMutableList().apply { add(to, removeAt(at)) }) }
                        }
                    }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.UpDown, null, Modifier.size(20.dp), tint = C.Mut)
                    Txt(m.title, T.s20, C.Mut, Modifier.weight(1f), lines = 1)
                    Txt(value, T.s20, lines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Btn({ swap(-1) }, Modifier.size(44.dp), icon = Icons.Up, label = "wyżej: ${m.title}", enabled = n > 0, pad = PaddingValues(0.dp))
                Btn({ swap(1) }, Modifier.size(44.dp), icon = Icons.Down, label = "niżej: ${m.title}", enabled = n < list.size - 1, pad = PaddingValues(0.dp))
            }
        }
    }
    Txt("Gdy na kafelku brakuje miejsca, widać tylko pierwszą wartość.", T.s16, C.Mut)
}

/** Stan licznika i zuzycie z historii SUPLA Cloud. Wybrany wiersz widac na kafelku. */
@Composable
private fun History(v: ChannelView, ref: CounterRef, u: Usage?, chosen: Period, now: LocalDateTime, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Txt("Zużycie · zaznaczone widać na kafelku", T.s16, C.Mut)
    val total = if (v.kind == Kind.SWITCH) v.counter else v.state.ifEmpty { null }
    for (p in Period.entries) {
        val span = u?.spans?.get(p)
        val on = p == chosen
        val shape = RoundedCornerShape(12.dp)
        Row(
            Modifier.fillMaxWidth().ring(shape).clip(shape).background(if (on) C.Acc else C.Btn)
                .clickable(role = Role.RadioButton) { actions.change { it.copy(periods = if (p == Period.TOTAL) it.periods - v.id else it.periods + (v.id to p)) } }.height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val fg = if (on) C.OnAcc else C.Fg
            Txt(p.title, T.s20, fg, lines = 1)
            Txt(span?.since?.let { "od ${awayText(LocalDateTime.ofInstant(Instant.ofEpochSecond(it), ZoneId.systemDefault()), now)}" }.orEmpty(), T.s16, if (on) C.OnAcc else C.Mut, Modifier.weight(1f), lines = 1)
            Txt(if (p == Period.TOTAL) total ?: "--" else span?.value?.let { amountText(ref, it) } ?: if (u == null || u.loading && u.spans.isEmpty()) "..." else "--", T.s20, fg, lines = 1)
        }
    }
    Txt(u?.error?.ifEmpty { null } ?: "Historię zapisuje SUPLA Cloud co 10 minut.", T.s16, if (u?.error.isNullOrEmpty()) C.Mut else C.Orange)
}

/** Ikona Suplusa albo wlasna, wgrana do SUPLA Cloud. */
@Composable
private fun IconChoice(v: ChannelView, ui: UiState, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val on = v.id in ui.settings.cloudIcons
    Txt("Ikona", T.s20)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((cloud, name) in listOf(false to "Standardowa Suplus", true to "Z SUPLA Cloud")) Btn(
            { actions.change { it.copy(cloudIcons = if (cloud) it.cloudIcons + v.id else it.cloudIcons - v.id) } }, Modifier.weight(1f).height(52.dp), name, style = T.s16,
            bg = if (on == cloud) C.Acc else C.Btn, fg = if (on == cloud) C.OnAcc else C.Fg, enabled = !cloud || v.userIcon != 0 || on,
        )
    }
    Txt(
        if (v.userIcon == 0) "Ten kanał nie ma w SUPLA Cloud własnej ikony. Wgraj ją tam w ustawieniach kanału, a tu będzie można ją wybrać."
        else if (on && ui.icons[v.userIcon] == null) "Pobieram ikonę z SUPLA Cloud. Do tego czasu widać standardową."
        else "Własna ikona zmienia tylko wygląd kafelka. Sterowanie zostaje bez zmian.",
        T.s16, C.Mut,
    )
}

/** Rodzaj bramy na ikonie; sterowania nie zmienia. */
@Composable
private fun LookChoice(v: ChannelView, own: GateLook?, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Txt("Rodzaj bramy", T.s20)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(12.dp)
        for (x in listOf<GateLook?>(null) + (GateLook.entries - GateLook.WICKET)) {
            val fg = if (own == x) C.OnAcc else C.Fg
            Column(
                Modifier.weight(if (x == GateLook.WING) 1.35f else 1f).height(76.dp).ring(shape).clip(shape).background(if (own == x) C.Acc else C.Btn)
                    .clickable(role = Role.Button) { actions.change { it.copy(gateLooks = if (x == null) it.gateLooks - v.id else it.gateLooks + (v.id to x)) } }.padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(GateIcons.of(x ?: v.look, Gate.CLOSED), null, Modifier.size(45.dp, 28.dp), tint = fg)
                Txt(x?.title ?: "Jak w SUPLA", T.s16.copy(fontSize = 13.sp), fg, lines = 1)
            }
        }
    }
}

@Composable
private fun Value(name: String, value: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Txt(name, T.s20, C.Mut, Modifier.weight(1f), lines = 1)
    Txt(value, T.s20, lines = 1)
}

private fun describe(p: Part): String = when (p.role) {
    PartRole.MAIN -> "Termometr główny"
    PartRole.AUX -> "Termometr dodatkowy: ${p.label.lowercase()}"
    PartRole.PUMP -> "Pompa"
    PartRole.SOURCE -> "Źródło ciepła lub chłodu"
    PartRole.SENSOR -> if (p.flood) "Czujnik zalania" else if (p.func == 990) "Czujnik poziomu" else if (p.label == "Czujnik") "Czujnik" else "Czujnik otwarcia"
}
