package io.github.lector81.suplus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.colorParam
import kotlinx.coroutines.delay

private val PRESETS = listOf(
    0xFF0000 to "czerwony", 0xFF7A00 to "pomarańczowy", 0xFFD000 to "żółty", 0x00FF00 to "zielony", 0x00E5FF to "turkusowy",
    0x0040FF to "niebieski", 0x9000FF to "fioletowy", 0xFF00A0 to "różowy", 0xFFFFFF to "biały",
)

/** Okno swiatla: jasnosc, barwa bieli i kolor. Kazda zmiana idzie do SUPLA po puszczeniu palca. */
@Composable
fun LampBox(v: ChannelView, actions: Actions, more: () -> Unit, close: () -> Unit) = Shade(close) {
    val light = v.light ?: return@Shade
    Column(
        Modifier.padding(vertical = 16.dp).width(620.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt(v.name, T.s24, modifier = Modifier.weight(1f), lines = 1)
            Btn(more, Modifier.size(48.dp), icon = Icons.Gear, iconSize = 20, label = "ustawienia: ${v.name}", pad = PaddingValues(0.dp))
            Btn({ actions.send(if (v.on) Op.B else Op.A, v.id) }, Modifier.height(48.dp).width(130.dp), if (v.on) "Wyłącz" else "Włącz")
            Btn(close, Modifier.height(48.dp).width(130.dp), "Gotowe", bg = C.Acc, fg = C.OnAcc)
        }
        light.white?.let { Slide("Jasność", it) { p -> actions.send(Op.SET, v.id, p) } }
        light.warmth?.let { Slide("Barwa bieli", it, WARMTH, warmthText(it)) { p -> actions.send(Op.WHITE, v.id, p) } }
        val color = light.color
        val glow = light.glow
        if (color != null && glow != null) {
            var target by remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(color) { target = null }
            LaunchedEffect(target) { if (target != null) { delay(5000); target = null } }
            val shown = target ?: color
            fun pick(rgb: Int) {
                target = rgb
                actions.send(Op.COLOR, v.id, colorParam(rgb, if (glow > 0) glow else 100))   // zgaszony kolor zapala sie na pelna jasnosc
            }
            Spacer(Modifier.height(2.dp))
            ColorField(shown, ::pick)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for ((rgb, name) in PRESETS) Box(
                    Modifier.size(48.dp).background(if (rgb == shown) C.Fg else C.Card, CircleShape).padding(4.dp),
                ) { Btn({ pick(rgb) }, Modifier.size(40.dp), "", label = null, bg = Color(0xFF000000 or rgb.toLong()), shape = CircleShape, describe = "kolor $name") }
            }
            // sam kolor bez zmian; 0 gasi kolor
            Slide("Jasność koloru", glow) { p -> actions.send(Op.COLOR, v.id, colorParam(if (shown == 0) 0xFFFFFF else shown, p)) }
        }
    }
}

private val WARMTH = Brush.horizontalGradient(listOf(Color(0xFFFFB46B), Color(0xFFFFF4E5), Color(0xFFBFD9FF)))
private fun warmthText(v: Int) = if (v < 34) "ciepła" else if (v > 66) "zimna" else "neutralna"

@Composable
private fun Slide(title: String, value: Int, track: Brush? = null, text: String? = null, set: (Int) -> Unit) {
    val p = rememberPosition(value)
    val shown = p.shown ?: 0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Txt(title, T.s16, C.Mut, Modifier.width(120.dp), lines = 1)
        Bar(shown, Modifier.weight(1f), title, onMove = { p.drag = it }, track = track) {
            p.target = it
            set(it)
        }
        Txt(if (text != null) warmthText(shown) else "$shown%", T.s16, modifier = Modifier.width(84.dp), lines = 1, align = TextAlign.End)
    }
}

private fun hsv(rgb: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(0xFF000000.toInt() or rgb, it) }

/** Pole kolorow: w bok odcien, w dol coraz jasniejszy. Jasnosc ustawia osobny suwak, wiec czerni tu nie ma. */
@Composable
private fun ColorField(rgb: Int, onPick: (Int) -> Unit) {
    var drag by remember { mutableStateOf<Offset?>(null) }   // ulamki szerokosci i wysokosci
    val pick by rememberUpdatedState(onPick)
    fun color(o: Offset) = Color.hsv((o.x * 360).coerceIn(0f, 359.9f), 1 - o.y, 1f)
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(14.dp)).semantics { contentDescription = "pole wyboru koloru" }.pointerInput(Unit) {
            awaitEachGesture {
                fun at(o: Offset) = Offset((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                val down = awaitFirstDown()
                down.consume()
                var last = at(down.position)
                try {
                    drag = last
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        last = at(c.position)
                        drag = last
                        if (!c.pressed) {
                            pick(color(last).toArgb() and 0xFFFFFF)
                            break
                        }
                    }
                } finally {
                    drag = null
                }
            }
        },
    ) {
        drawRect(Brush.horizontalGradient((0..6).map { Color.hsv((it * 60f).coerceAtMost(359.9f), 1f, 1f) }))
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0f), Color.White)))
        val h = hsv(rgb)
        val o = drag ?: Offset(h[0] / 360f, 1 - h[1])
        if (rgb == 0 && drag == null) return@Canvas
        val r = 13.dp.toPx()
        val at = Offset((o.x * size.width).coerceIn(r, maxOf(r, size.width - r)), (o.y * size.height).coerceIn(r, maxOf(r, size.height - r)))
        drawCircle(if (drag != null) color(o) else Color(0xFF000000 or rgb.toLong()), r, at)
        drawCircle(Color.Black, r + 1.dp.toPx(), at, style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, r, at, style = Stroke(3.dp.toPx()))
    }
}
