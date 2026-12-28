package io.github.lector81.suplus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Op
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** Polozenie do pokazania: pod palcem, wlasnie wyslane albo prawdziwe. */
@Stable
internal class Position {
    var drag by mutableStateOf<Int?>(null)
    var target by mutableStateOf<Int?>(null)
    var level by mutableStateOf<Int?>(null)
    val shown get() = drag ?: target ?: level
}

@Composable
internal fun rememberPosition(level: Int?): Position {
    val p = remember { Position().apply { this.level = level } }
    LaunchedEffect(level) {
        p.level = level
        p.target = null
    }
    LaunchedEffect(p.target) {
        if (p.target != null) {
            delay(5000)                                      // brak potwierdzenia: pokaz prawdziwe polozenie
            p.target = null
        }
    }
    return p
}

@Composable
internal fun ShutterButtons(v: ChannelView, actions: Actions) {
    for ((icon, op, label) in listOf(Triple(Icons.Up, Op.A, "podnieś"), Triple(Icons.Stop, Op.STOP, "stop"), Triple(Icons.Down, Op.B, "opuść")))
        Btn({ actions.send(op, v.id) }, Modifier.size(44.dp), icon = icon, label = "$label: ${v.name}", enabled = v.online, pad = PaddingValues(0.dp))
}

/** Roleta jako okno, w ktorym przesuwa sie jej dolna krawedz. */
@Composable
internal fun ShutterTile(v: ChannelView, actions: Actions, day: Boolean = true, details: (Int) -> Unit = {}) = TileBox {
    val p = rememberPosition(v.level)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!v.online) OfflineMark()
        Txt(v.name, T.s20, if (v.online) C.Fg else C.Mut, Modifier.weight(1f).opens(v, details), lines = 1)
        PartIcons(v, details)
        BatteryIcon(v.battery)
    }
    ShutterWindow(v, p, day) {
        p.target = it
        actions.send(Op.SET, v.id, it)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(if (!v.online) "offline" else p.shown?.let { "$it%" } ?: "--", T.s16, C.Mut, Modifier.weight(1f), lines = 1)
        ShutterButtons(v, actions)
    }
}

private fun sideways(func: Int) = func == 930 || func == 940   // zaslona i zaluzja pionowa zamykaja sie od bokow

@Composable
private fun ShutterWindow(v: ChannelView, p: Position, day: Boolean, onSet: (Int) -> Unit) {
    val side = sideways(v.func)
    val set by rememberUpdatedState(onSet)
    val touch = if (!v.online) Modifier else Modifier.pointerInput(side) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val length = if (side) size.width / 2f else size.height.toFloat()
            val mirror = side && down.position.x > length
            fun along(o: Offset) = if (!side) o.y else if (mirror) size.width - o.x else o.x
            val from = p.shown ?: 0
            val start = along(down.position)
            // reaguje tylko zlapana krawedz; dotkniecie w innym miejscu przewija strone i nie rusza rolety
            if (abs(start - length * from / 100) > 36.dp.toPx()) return@awaitEachGesture
            down.consume()
            var last: Int? = null
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) {
                        last?.let { if (it != from) set(it) }
                        break
                    }
                    val d = along(c.position) - start
                    if (last == null && abs(d) < viewConfiguration.touchSlop) continue
                    val n = (from + d / length * 100).roundToInt()
                    last = if (n < 3) 0 else if (n > 97) 100 else n
                    p.drag = last
                }
            } finally {
                p.drag = null
            }
        }
    }
    val shown = p.shown
    Canvas(
        Modifier.fillMaxWidth().height(160.dp)
            .adjustable(RoundedCornerShape(10.dp), v.online, !side, { p.target ?: p.level ?: 0 }, { p.drag = it }, onSet).clip(RoundedCornerShape(10.dp)).then(touch).semantics {
            contentDescription = "${v.name}, ${shown?.let { "zamknięte w $it%" } ?: "położenie nieznane"}"
            if (shown != null) progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 0f..100f)
            if (v.online) setProgress { set(it.roundToInt().coerceIn(0, 100)); true }
        },
    ) {
        val dim = if (v.online) 1f else 0.4f
        backdrop(v.func, dim, day)
        cover(v.func, (shown ?: 0) / 100f, dim)
        if (v.online) handles(side, (shown ?: 0) / 100f)
        drawRoundRect(Color(0xFF3A4852), size = size, cornerRadius = CornerRadius(10.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
    }
}

/** Gwiazdy za oknem: polozenie w ulamkach szyby i promien w dp. */
private val STARS = listOf(Triple(0.10f, 0.16f, 1.2f), Triple(0.24f, 0.31f, 0.9f), Triple(0.38f, 0.12f, 1.1f), Triple(0.17f, 0.56f, 0.9f), Triple(0.62f, 0.33f, 1f), Triple(0.92f, 0.54f, 1.1f), Triple(0.60f, 0.62f, 0.8f))

/** To, co widac za roleta: szyba, a dla ekranu i bramy ciemne tlo. Dzien albo noc wedlug pogody dla wybranego miasta. */
private fun DrawScope.backdrop(func: Int, dim: Float, day: Boolean) {
    if (func == 920 || func == 950) {
        drawRect(Color(0xFF11181D))
        return
    }
    drawRect(Brush.verticalGradient(if (day) listOf(Color(0xFF5B8DB3), Color(0xFF9CC3DB)) else listOf(Color(0xFF0E1B30), Color(0xFF2B4565))), alpha = (if (day) 0.75f else 1f) * dim)
    if (day) drawCircle(Color(0xFFF4E3A1), size.height * 0.09f, Offset(size.width * 0.78f, size.height * 0.24f), alpha = 0.8f * dim)
    else {
        for ((x, y, r) in STARS) drawCircle(Color.White, r.dp.toPx(), Offset(size.width * x, size.height * y), alpha = 0.7f * dim)
        moon(size.width * 0.78f, size.height * 0.24f, size.height * 0.11f / 17f, Color(0xFFF4E3A1), dim)
    }
    val hill = size.height * 0.80f
    drawOval(Color(if (day) 0xFF3E6B4F else 0xFF1D3A33), Offset(-size.width * 0.2f, hill), Size(size.width * 0.9f, size.height * 0.6f), alpha = dim)
    drawOval(Color(if (day) 0xFF335A43 else 0xFF17302B), Offset(size.width * 0.35f, hill + size.height * 0.03f), Size(size.width, size.height * 0.6f), alpha = dim)
    val bar = 5.dp.toPx()
    drawRect(Color(0xFF3A4852), Offset(size.width / 2 - bar / 2, 0f), Size(bar, size.height))
    if (func != 910) drawRect(Color(0xFF3A4852), Offset(0f, size.height * 0.42f), Size(size.width, bar * 0.8f))
}

private fun DrawScope.cover(func: Int, level: Float, dim: Float) {
    val light = Color(0xFFC3CDD4)
    val dark = Color(0xFF8E9BA5)
    if (sideways(func)) {
        val w = size.width / 2 * level
        val fold = (if (func == 940) 13 else 9).dp.toPx()
        val gap = if (func == 940) 2.dp.toPx() else 0f
        for (right in listOf(false, true)) clipRect(if (right) size.width - w else 0f, 0f, if (right) size.width else w, size.height) {
            var i = 0
            while (i * fold < w) {                           // faldy przesuwaja sie razem z krawedzia
                val x = if (right) size.width - w + i * fold else w - (i + 1) * fold
                drawRect(if (func == 940 || i % 2 == 0) light else dark, Offset(x, 0f), Size(fold - gap, size.height), alpha = dim)
                i++
            }
        }
        return
    }
    val h = size.height * level
    if (h <= 0f) return
    clipRect(0f, 0f, size.width, h) {
        when (func) {
            920 -> drawRect(Color(0xFFE9EEF1), alpha = dim)
            910 -> {
                val stripe = size.width / 9
                for (i in 0 until 9) drawRect(if (i % 2 == 0) Color(0xFFE2A15B) else Color(0xFFF0E3D0), Offset(i * stripe, 0f), Size(stripe + 1, h), alpha = dim)
            }
            else -> {
                val slat = (if (func == 950) 30 else if (func == 900) 15 else 11).dp.toPx()
                val gap = (if (func == 900) 3 else 1).dp.toPx()
                if (func != 900) drawRect(dark, alpha = dim)
                var y = h
                while (y > 0) {                              // listwy przesuwaja sie razem z dolna krawedzia
                    drawRect(Brush.verticalGradient(listOf(light, Color(0xFFABB7C0)), y - slat, y - gap), Offset(0f, y - slat), Size(size.width, slat - gap), alpha = dim)
                    y -= slat
                }
            }
        }
    }
}

/** Uchwyt na krawedzi, za ktory lapie sie palcem. */
private fun DrawScope.handles(side: Boolean, level: Float) {
    val long = 46.dp.toPx()
    val thick = 10.dp.toPx()
    val line = 3.dp.toPx()
    val r = CornerRadius(thick / 2)
    if (side) {
        val edge = size.width / 2 * level
        val x = edge.coerceIn(thick, size.width / 2 - thick * 0.6f)
        for (at in listOf(x, size.width - x)) {
            drawRect(C.Acc, Offset(at - line / 2, 0f), Size(line, size.height))
            drawRoundRect(C.Acc, Offset(at - thick / 2, center.y - long / 2), Size(thick, long), r)
        }
    } else {
        val y = (size.height * level).coerceIn(thick, size.height - thick)
        drawRect(C.Acc, Offset(0f, y - line / 2), Size(size.width, line))
        drawRoundRect(C.Acc, Offset(center.x - long / 2, y - thick / 2), Size(long, thick), r)
    }
}
