package io.github.lector81.suplus.ui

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
import io.github.lector81.suplus.core.Asks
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
    if (!parts && v.kind == Kind.READONLY) return this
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

/** Okno po przytrzymaniu: wszystko, co jest przypisane do kanalu (pelne nazwy, stany i baterie), i jego ustawienia. */
@Composable
internal fun PartsBox(v: ChannelView, asks: Asks, looks: Map<Int, GateLook>, actions: Asking, close: () -> Unit) = Shade(close) {
    Column(
        Modifier.width(640.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Txt(v.name, T.s24, lines = 2)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (v.kind == Kind.GATE || v.kind == Kind.LOCK) Value("Stan", v.state.ifEmpty { "Bez czujnika położenia" })
        if (v.counter != null || v.parts.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (v.counter != null) {
                val m = v.meter
                Value("Stan licznika", v.counter.orEmpty())
                m?.power?.let { Value("Moc", powerText(it)) }
                val one = m?.phases?.singleOrNull()
                if (one != null) {
                    one.volts?.let { Value("Napięcie", fmt("%.0f V", it)) }
                    one.amps?.let { Value("Natężenie", fmt("%.2f A", it)) }
                } else for (p in m?.phases ?: emptyList()) Value("Faza L${p.number}", phaseText(p, true))
                val given = m?.given
                if (given != null && given > 0) {
                    m.taken?.let { Value("Energia pobrana", fmt("%.2f kWh", it)) }
                    Value("Energia oddana", fmt("%.2f kWh", given))
                }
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
        }
        askOf(v.func)?.let { AskChoice(asks, P.SUBJECT_CHANNEL, v.id, it, actions) }
        if (v.kind == Kind.GATE) LookChoice(v, looks[v.id], actions)
        // gdy kafelek nie pyta, tylko tutaj jest impuls niezalezny od czujnika
        if (v.kind == Kind.GATE && v.online) Btn({ close(); actions.send(Op.HOLD, v.id) }, Modifier.fillMaxWidth().height(52.dp), "Wyślij impuls")
        }
        Btn(close, Modifier.fillMaxWidth().height(60.dp), "Gotowe", style = T.s24)
    }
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
