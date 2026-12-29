package io.github.lector81.suplus.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.Notice
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private fun timeOf(n: Notice): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(n.at), ZoneId.systemDefault())

internal fun unread(ui: UiState): Int = ui.notices.count { it.at > ui.settings.noticesSeen }

/** Rozchodzacy sie krag za okragla ikona. Czytany tylko przy rysowaniu, wiec nie przebudowuje ekranu. */
@Composable
internal fun Modifier.pulse(color: Color, grow: Float = 0.22f): Modifier {
    val k = rememberInfiniteTransition(label = "puls").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "puls")
    return drawBehind { drawCircle(color.copy(alpha = 0.55f - 0.3f * k.value), size.minDimension / 2 * (1f + grow * k.value)) }
}

/** Dzwonek: zielony, a przy nieprzeczytanych powiadomieniach czerwony, pulsujacy i z liczba. */
@Composable
internal fun Bell(ui: UiState, onClick: () -> Unit) {
    val n = unread(ui)
    Box {
        val ring = if (n > 0 && !ui.asleep) Modifier.size(68.dp).pulse(C.Red) else Modifier.size(68.dp).border(4.dp, (if (n > 0) C.Red else C.Acc).copy(alpha = 0.3f), CircleShape)
        Btn(onClick, ring.padding(4.dp), icon = Icons.Bell, iconSize = 26, label = if (n > 0) "Powiadomienia, nowe: $n" else "Powiadomienia",
            bg = if (n > 0) Color(0xFFD93B3B) else C.Acc, fg = if (n > 0) Color.White else C.OnAcc, shape = CircleShape)
        if (n > 0) Box(Modifier.align(Alignment.TopEnd).heightIn(min = 26.dp).widthIn(min = 26.dp).background(Color.White, CircleShape).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Txt(if (n > 99) "99+" else "$n", T.s16, Color(0xFFB3261E), lines = 1)
        }
    }
}

@Composable
internal fun NoticeRow(n: Notice, now: LocalDateTime, fresh: Boolean, days: Boolean = true) {
    val shape = RoundedCornerShape(14.dp)
    val color = if (n.alarm) C.Red else if (fresh) C.Orange else C.Mut
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(if (n.alarm) C.LitAlert else C.Tile, shape).then(if (fresh) Modifier.border(2.dp, color, shape) else Modifier).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.of(n.func), null, Modifier.size(26.dp), tint = color)
        Column(Modifier.weight(1f)) {
            Txt(n.title, T.s20, lines = 1)
            Txt(n.text, T.s16, C.Mut, lines = 2)
        }
        val at = timeOf(n)
        val hour = "%d:%02d".format(at.hour, at.minute)
        Txt(when (at.toLocalDate()) {
            now.toLocalDate() -> hour
            now.toLocalDate().minusDays(1) -> if (days) "wczoraj $hour" else hour
            else -> if (days) "%d.%02d, %s".format(at.dayOfMonth, at.monthValue, hour) else hour
        }, T.s16, C.Mut, lines = 1)
    }
}

/** Okienko z nowym powiadomieniem. Zwykle znika samo, alarm czeka na dotkniecie. */
@Composable
internal fun NoticePopup(ui: UiState, open: () -> Unit) {
    var shown by remember { mutableStateOf<Notice?>(null) }
    LaunchedEffect(ui.popup.first) {
        shown = ui.popup.second
        if (shown?.alarm == false) {
            delay(8000)
            shown = null
        }
    }
    val n = shown
    if (n == null || n.at <= ui.settings.noticesSeen) return
    Box(Modifier.fillMaxSize().padding(top = 122.dp, end = 24.dp), contentAlignment = Alignment.TopEnd) {
        Row(Modifier.width(700.dp).background(C.Card, RoundedCornerShape(18.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { NoticeRow(n, ui.now, fresh = true) }
            Btn({ shown = null; open() }, Modifier.height(64.dp), "Pokaż", style = T.s16, pad = PaddingValues(horizontal = 14.dp))
            Btn({ shown = null }, Modifier.size(52.dp, 64.dp), icon = Icons.Close, label = "zamknij powiadomienie")
        }
    }
}

/** Ostatnie powiadomienia po dotknieciu dzwonka. seen = do kiedy byly przeczytane przed otwarciem. */
@Composable
internal fun NoticeBox(ui: UiState, seen: Long, actions: Actions, all: () -> Unit, close: () -> Unit) = Shade(close) {
    Column(Modifier.width(760.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val list = ui.notices.filter { it.at > ui.settings.noticesCleared }.take(30)
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("Powiadomienia", T.s24, modifier = Modifier.weight(1f))
            // sprzata tylko te liste; pelna historia zostaje w Panel -> Powiadomienia
            if (list.isNotEmpty()) Btn({ actions.change { it.copy(noticesCleared = list.first().at) } }, Modifier.height(44.dp), "Wyczyść listę", style = T.s16)
        }
        if (list.isEmpty() && ui.notices.isNotEmpty()) Txt("Lista jest pusta. Wcześniejsze powiadomienia znajdziesz w całej historii.", T.s20, C.Mut)
        if (ui.notices.isEmpty()) Txt("Nie ma jeszcze żadnych powiadomień. W Panel → Wygląd → Kanały wybierzesz, o czym panel ma powiadamiać.", T.s20, C.Mut)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { NoticeRow(it, ui.now, it.at > seen) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Btn(all, Modifier.weight(1f).height(52.dp), "Cała historia i ustawienia", style = T.s16)
            Btn(close, Modifier.weight(1f).height(52.dp), "Zamknij", style = T.s16, bg = C.Acc, fg = C.OnAcc)
        }
    }
}

internal fun dayTitle(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "DZISIAJ"
    today.minusDays(1) -> "WCZORAJ"
    else -> "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}${if (day.year != today.year) " ${day.year}" else ""}".uppercase()
}

internal fun byDay(list: List<Notice>): List<Pair<LocalDate, List<Notice>>> = list.groupBy { timeOf(it).toLocalDate() }.toList()
