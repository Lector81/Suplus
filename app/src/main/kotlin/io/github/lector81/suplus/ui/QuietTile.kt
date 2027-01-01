package io.github.lector81.suplus.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.QUIET_NAME
import io.github.lector81.suplus.core.leftText
import io.github.lector81.suplus.core.lengthText
import java.time.Instant
import java.time.ZoneId

internal const val QUIET_BIG = 132
internal const val QUIET_SMALL = 50

/** Czym jest okno po przytrzymaniu kafelka ciszy; obok P.SUBJECT_*. */
internal const val SUBJECT_QUIET = 99

/** Ile milisekund ciszy zostalo; 0 = dzwiek gra. */
internal fun quietLeft(ui: UiState): Long = (ui.quietUntil - ui.now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).coerceAtLeast(0)

/** Kafelek ciszy: dotkniecie wycisza Suplusa na ustawiony czas, drugie wlacza dzwiek. Pierscien ubywa razem z czasem. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuietTile(ui: UiState, env: TileEnv, big: Boolean, narrow: Boolean = false) {
    val left = quietLeft(ui)
    val on = left > 0
    val shape = RoundedCornerShape(if (big) 16.dp else 12.dp)
    val length = lengthText(ui.settings.quietMin)
    Row(
        Modifier.fillMaxWidth().height((if (big) QUIET_BIG else QUIET_SMALL).dp).ring(shape).clip(shape).background(if (on) C.LitQuiet else C.Tile).then(if (on) Modifier.border(2.dp, C.Quiet, shape) else Modifier)
            .combinedClickable(role = Role.Button, onClickLabel = if (on) "włącz dźwięk" else "wycisz na $length", onLongClickLabel = "przenieś", onLongClick = { env.hold(SUBJECT_QUIET, 0) }) { env.actions.quiet() }
            .semantics { contentDescription = if (on) "cisza, zostało ${leftText(left)}" else "cisza: dźwięk włączony" }
            .padding(horizontal = if (big && !narrow) 18.dp else if (big) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (big && !narrow) 18.dp else if (big) 12.dp else 10.dp),
    ) {
        Dial(on, left / (ui.settings.quietMin * 60_000f), if (big && narrow) 64 else if (big) 96 else 34)
        if (big && narrow) Column(Modifier.weight(1f)) {
            Txt(QUIET_NAME, T.s20, lines = 1)
            if (on) {
                Txt(leftText(left), T.s24, C.Quiet, lines = 1)
                Txt("do " + Instant.ofEpochMilli(ui.quietUntil).atZone(ZoneId.systemDefault()).let { "${it.hour}:" + "%02d".format(it.minute) }, T.s16, C.Mut, lines = 1)
            } else Txt("Dźwięk włączony", T.s16, C.Mut, lines = 2)
        }
        else if (big) Column(Modifier.weight(1f)) {
            Txt(QUIET_NAME, T.s20, lines = 1)
            Txt(if (on) leftText(left) else "Dźwięk włączony", if (on) T.s36 else T.s24, if (on) C.Quiet else C.Fg, lines = 1)
            Txt(if (on) "Dźwięk wróci o " + Instant.ofEpochMilli(ui.quietUntil).atZone(ZoneId.systemDefault()).let { "${it.hour}:" + "%02d".format(it.minute) } else "Dotknij, aby wyciszyć na $length", T.s16, C.Mut, lines = 1)
        }
        else {
            Txt(QUIET_NAME, T.s16, modifier = Modifier.weight(1f), lines = 1)
            if (on) Txt(leftText(left), T.s16, C.Quiet, Modifier.padding(end = 6.dp), lines = 1)
        }
    }
}

/** Glosnik w pierscieniu: zielony, gdy dzwiek gra, fioletowy i ubywajacy podczas ciszy. */
@Composable
private fun Dial(on: Boolean, part: Float, size: Int) = Box(
    Modifier.size(size.dp).drawBehind {
        val w = (if (size > 50) 7.dp else 4.dp).toPx()
        val box = Size(this.size.width - w, this.size.height - w)
        drawArc(if (on) C.QuietRing else C.Green, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
        if (on) drawArc(C.Quiet, -90f, 360f * part.coerceIn(0.01f, 1f), false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
    },
    contentAlignment = Alignment.Center,
) {
    val icon = if (on) Icons.Mute else Icons.Loud
    val high = size * 0.38f
    Icon(icon, null, Modifier.size((high * icon.viewportWidth / icon.viewportHeight).dp, high.dp), tint = if (on) C.Quiet else C.Green)
}
