package io.github.lector81.suplus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.NIGHT_STEPS
import io.github.lector81.suplus.core.nightMinutes
import io.github.lector81.suplus.core.nightStep
import kotlin.math.abs
import kotlin.math.roundToInt

private val KNOB = 26.dp

/** Suwak czasu: kropka staje tylko na podpisanych miejscach, a podzialka nie musi byc rowna. */
@Composable
internal fun StepBar(label: String, marks: List<String>, at: Int, text: (Int) -> String, onMove: (Int?) -> Unit, onSet: (Int) -> Unit) {
    var drag by remember { mutableStateOf<Int?>(null) }
    val now = drag ?: at
    val show = { i: Int? -> drag = i; onMove(i) }
    TimeTrack(listOf(now), marks.size - 1, listOf(0 to now), { "$label, ${text(now)}" }, { at }, marks.indices.map { it to marks[it] }, { _, i -> show(i) }) { _, i -> if (i != at) onSet(i) }
}

/** Cisza nocna: pasek biegnie od poludnia do poludnia, wiec noc jest jednym odcinkiem. Gdy „od” stoi za „do”, zaznaczone sa oba konce. */
@Composable
internal fun NightBar(from: Int, to: Int, onMove: (Pair<Int, Int>?) -> Unit, onSet: (Int, Int) -> Unit) {
    var drag by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val saved = nightStep(from) to nightStep(to, end = true)
    val (a, b) = drag ?: saved
    fun with(knob: Int, i: Int): Pair<Int, Int>? = (if (knob == 0) i to saved.second else saved.first to i).takeIf { nightMinutes(it.first) != nightMinutes(it.second) }
    fun show(p: Pair<Int, Int>?) { drag = p; onMove(p?.let { nightMinutes(it.first) to nightMinutes(it.second) }) }
    val hour = { i: Int -> nightMinutes(i).let { "${it / 60}:%02d".format(it % 60) } }
    TimeTrack(
        listOf(a, b), NIGHT_STEPS, if (a < b) listOf(a to b) else listOf(0 to b, a to NIGHT_STEPS), { k -> if (k == 0) "cisza od ${hour(a)}" else "cisza do ${hour(b)}" },
        { k -> if (k == 0) saved.first else saved.second }, (0..NIGHT_STEPS step 6).map { it to hour(it) },
        { k, i -> if (i == null) show(null) else with(k, i)?.let(::show) },
    ) { k, i -> with(k, i)?.let { onSet(nightMinutes(it.first), nightMinutes(it.second)) } }
}

/** Pasek z jedna albo dwiema kropkami. Palec lapie blizsza kropke, pilot ustawia kazda osobno. */
@Composable
private fun TimeTrack(
    knobs: List<Int>, last: Int, filled: List<Pair<Int, Int>>, describe: (Int) -> String, value: (Int) -> Int, labels: List<Pair<Int, String>>,
    onMove: (Int, Int?) -> Unit, onSet: (Int, Int) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val wide = maxWidth - KNOB
    fun x(i: Int): Dp = wide * (i / last.toFloat())
    val places by rememberUpdatedState(knobs)
    val move by rememberUpdatedState(onMove)
    val set by rememberUpdatedState(onSet)
    Column {
        Box(
            Modifier.fillMaxWidth().height(44.dp)
                .pointerInput(last) {
                    fun at(px: Float) = ((px - KNOB.toPx() / 2) * last / (size.width - KNOB.toPx())).roundToInt().coerceIn(0, last)
                    fun near(i: Int) = places.indices.minBy { abs(places[it] - i) }
                    detectTapGestures { p -> at(p.x).let { set(near(it), it) } }
                }
                .pointerInput(last) {
                    fun at(px: Float) = ((px - KNOB.toPx() / 2) * last / (size.width - KNOB.toPx())).roundToInt().coerceIn(0, last)
                    var knob = 0
                    var step = 0
                    detectHorizontalDragGestures(
                        onDragStart = { p -> step = at(p.x); knob = places.indices.minBy { abs(places[it] - step) }; move(knob, step) },
                        onDragCancel = { move(knob, null) },
                        onDragEnd = { move(knob, null); set(knob, step) },
                    ) { ch, _ -> ch.consume(); step = at(ch.position.x); move(knob, step) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.offset(x = KNOB / 2).width(wide).height(8.dp).background(C.Btn, CircleShape))
            for ((a, b) in filled) if (b > a) Box(Modifier.offset(x = KNOB / 2 + x(a)).width(x(b) - x(a)).height(8.dp).background(C.Blue, CircleShape))
            for ((k, i) in knobs.withIndex()) Box(
                Modifier.offset(x = x(i)).size(KNOB).adjustable(CircleShape, true, false, { value(k) }, { v -> onMove(k, v) }, { v -> onSet(k, v) }, last, 1)
                    .semantics { contentDescription = describe(k) }.background(C.Fg, CircleShape),
            )
        }
        val every = if (wide / (labels.size - 1) < 58.dp) 2 else 1
        Box(Modifier.fillMaxWidth().height(20.dp)) {
            for ((n, l) in labels.withIndex()) if (n % every == 0) Txt(l.second, T.s16.copy(fontSize = T.s16.fontSize * 0.875f), C.Mut, Modifier.offset(x = x(l.first) + KNOB / 2 - 40.dp).width(80.dp), lines = 1, align = TextAlign.Center)
        }
    }
}
