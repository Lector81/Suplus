package io.github.lector81.suplus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.Hearing
import io.github.lector81.suplus.core.Mic
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Podglad mikrofonu na stronie Glos: czy slychac glos i czy panel rozpoznaje „OK Supla”. */
@Composable
internal fun MicCard(ui: UiState, actions: Actions) = Card("MIKROFON") {
    DisposableEffect(Unit) {
        actions.watchMic(true)
        onDispose { actions.watchMic(false) }
    }
    MicLevel(ui)
    val gain = ui.settings.wakeGain
    Line("Wzmocnienie", "Włącz, gdy przy zwykłej mowie widać „Za cicho”. Wzmacnia też szum.") {
        for ((i, name) in listOf("Brak", "2×", "4×").withIndex()) Btn(
            { actions.change { it.copy(wakeGain = i) } }, Modifier.height(48.dp), name, style = T.s16, label = "wzmocnienie: $name",
            bg = if (i == gain) C.Acc else C.Btn, fg = if (i == gain) C.OnAcc else C.Fg, pad = PaddingValues(horizontal = 18.dp),
        )
    }
    Txt("Pasek działa, gdy ta strona jest otwarta. Dźwięk nie jest zapisywany ani wysyłany.", T.s16, C.Mut)
}

/** Osobno, zeby 10 razy na sekunde odswiezal sie tylko pasek, a nie cala strona. */
@Composable
private fun MicLevel(ui: UiState) {
    val m by ui.mic.collectAsState()
    val color = when (m.hearing) { Hearing.GOOD -> C.Green; Hearing.QUIET, Hearing.DEAD -> C.Orange; else -> C.Mut }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("Siła głosu", T.s20, modifier = Modifier.weight(1f), lines = 1)
            Txt(m.hearing.title, T.s20, color, lines = 1)
        }
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            val h = 24.dp.toPx()
            val top = (size.height - h) / 2
            val r = CornerRadius(6.dp.toPx())
            drawRoundRect(C.Btn, Offset(0f, top), Size(size.width, h), r)
            if (m.bar > 0) drawRoundRect(color, Offset(0f, top), Size(maxOf(size.width * m.bar, 12.dp.toPx()), h), r)
            val x = size.width * Mic.part(Mic.GOOD)
            drawLine(C.Fg, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
        }
        Txt(
            when (m.hearing) {
                Hearing.DEAD -> "Mikrofon nie daje żadnego dźwięku. Może być zajęty przez inną aplikację albo wyciszony, a w telewizorze bywa tylko w pilocie."
                Hearing.OFF -> "Mikrofon jest teraz wolny, bo panel mówi, słucha polecenia albo dopiero włącza nasłuch."
                else -> "Biała kreska: od tego poziomu głos jest zwykle dość głośny dla „OK Supla”."
            },
            T.s16, if (m.hearing == Hearing.DEAD) C.Orange else C.Mut,
        )
        Txt(
            if (m.heard == 0) "Powiedz „OK Supla”. Tu pojawi się, ile razy panel to usłyszał."
            else "Usłyszano „OK Supla”: ${m.heard} ${if (m.heard == 1) "raz" else "razy"}, ostatnio o ${Instant.ofEpochMilli(m.heardAt).atZone(ZoneId.systemDefault()).format(CLOCK)}",
            T.s20, if (m.heard == 0) C.Mut else C.Fg, lines = 2,
        )
    }
}

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
