package io.github.lector81.suplus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lector81.suplus.TabletBattery

/** Ponizej tylu procent bateria bez ladowarki jest pomaranczowa. */
private const val LOW = 20

/** Obcina puste miejsce, ktore kroj zostawia nad i pod tekstem. */
private fun Modifier.cut(top: Dp, bottom: Dp) = layout { m, c ->
    val p = m.measure(c)
    layout(p.width, (p.height - (top + bottom).roundToPx()).coerceAtLeast(0)) { p.place(0, -top.roundToPx()) }
}

/** Bateria i godzina w jednej linii, a pod godzina na srodku dzien i data. */
@Composable
internal fun ClockBox(ui: UiState, onBattery: () -> Unit) = Row(Modifier.cut(8.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val b = ui.battery
    if (b != null && ui.settings.showBattery) BatteryIcon(b, onBattery)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val line = T.s16.copy(fontSize = 19.sp, lineHeight = 24.sp)
        Txt("%02d:%02d".format(ui.now.hour, ui.now.minute), T.s60, modifier = Modifier.cut(12.dp, 10.dp), lines = 1)
        Txt(DAYS[ui.now.dayOfWeek.value - 1], line, lines = 1)
        Txt("${ui.now.dayOfMonth} ${MONTHS[ui.now.monthValue - 1]}", line, C.Mut, lines = 1)
    }
}

@Composable
private fun BatteryIcon(b: TabletBattery, click: () -> Unit) {
    val low = b.level < LOW && !b.plugged
    Column(
        Modifier.width(40.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "ustawienia baterii", onClick = click)
            .clearAndSetSemantics { contentDescription = "Bateria tabletu ${b.level}%" + if (b.plugged) ", podłączona do prądu" else if (low) ", słaba" else "" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Canvas(Modifier.size(28.dp, 46.dp)) {
            val u = 1.dp.toPx()
            val cap = 4 * u
            drawRoundRect(C.Mut, Offset(size.width * 0.3f, 0f), Size(size.width * 0.4f, cap + u), CornerRadius(u))
            drawRoundRect(C.Mut, Offset(1.25f * u, cap + 1.25f * u), Size(size.width - 2.5f * u, size.height - cap - 2.5f * u), CornerRadius(4 * u), style = Stroke(2.5f * u))
            val room = size.height - cap - 9 * u
            val h = (room * b.level / 100f).coerceIn(2 * u, maxOf(2 * u, room))           // przy starcie okno bywa jeszcze bez wysokosci
            drawRoundRect(if (low) C.Orange else C.Green, Offset(4.5f * u, size.height - 4.5f * u - h), Size(size.width - 9 * u, h), CornerRadius(1.5f * u))
            if (b.plugged) {
                val s = 10 * u
                val x = size.width / 2
                val y = (size.height + cap) / 2
                val bolt = Path().apply {
                    listOf(0.25f to -1f, -0.65f to 0.2f, -0.05f to 0.2f, -0.25f to 1f, 0.65f to -0.2f, 0.05f to -0.2f).forEachIndexed { i, (dx, dy) -> if (i == 0) moveTo(x + dx * s, y + dy * s) else lineTo(x + dx * s, y + dy * s) }
                    close()
                }
                drawPath(bolt, C.Bg, style = Stroke(3 * u, join = StrokeJoin.Round))
                drawPath(bolt, Color.White)
            }
        }
        Txt("${b.level}%", T.s16, if (low) C.Orange else C.Mut, lines = 1)
    }
}
