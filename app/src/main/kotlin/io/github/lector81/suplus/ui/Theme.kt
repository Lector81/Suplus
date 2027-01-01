package io.github.lector81.suplus.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lector81.suplus.R
import io.github.lector81.suplus.core.Tone

/** Kolory z ui.cpp w SupLans */
object C {
    val Bg = Color(0xFF0F1418)
    val Side = Color(0xFF151C21)
    val Card = Color(0xFF18222A)
    val Tile = Color(0xFF1F2A33)
    val Btn = Color(0xFF2A363E)
    val Line = Color(0xFF243038)
    val Fg = Color(0xFFE8EDF1)
    val Mut = Color(0xFF9AA7B1)
    val Acc = Color(0xFF1FA463)
    val OnAcc = Color(0xFF06140C)
    val Green = Color(0xFF3DDC84)
    val Orange = Color(0xFFFFB547)
    val Red = Color(0xFFFF6B6B)
    val Blue = Color(0xFF7CC4FF)
    val Yellow = Color(0xFFFFD36B)
    val Heat = Color(0xFFFF9E6B)
    val Lit = Color(0xFF3A3317)
    val LitPower = Color(0xFF17352A)
    val LitWater = Color(0xFF1B3242)
    val LitAlert = Color(0xFF3D2227)
    val Quiet = Color(0xFFB8A6FF)
    val LitQuiet = Color(0xFF2A2645)
    val QuietRing = Color(0xFF443D6B)
    val TabOff = Color(0xFF8B98A3)
}

fun colorOf(t: Tone): Color = when (t) {
    Tone.GREEN -> C.Green
    Tone.RED -> C.Red
    Tone.ORANGE -> C.Orange
    Tone.YELLOW -> C.Yellow
    Tone.CYAN -> C.Blue
    Tone.GREY -> C.Mut
}

private val Montserrat = FontFamily(Font(R.font.montserrat_medium, FontWeight.Medium), Font(R.font.montserrat_semibold, FontWeight.SemiBold))

object T {
    private fun s(size: Int, w: FontWeight) = TextStyle(fontFamily = Montserrat, fontSize = size.sp, fontWeight = w, lineHeight = (size * 1.2f).sp)
    val s16 = s(16, FontWeight.Medium)
    val s20 = s(20, FontWeight.Medium)
    val s24 = s(24, FontWeight.SemiBold)
    val s36 = s(36, FontWeight.SemiBold)
    val s60 = s(60, FontWeight.SemiBold)
}

@Composable
fun Txt(
    text: String, style: TextStyle, color: Color = C.Fg, modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE, align: TextAlign? = null,
) = Text(text, modifier, color = color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Btn(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    iconSize: Int = 18,
    label: String? = text,
    style: TextStyle = T.s20,
    bg: Color = C.Btn,
    fg: Color = C.Fg,
    shape: Shape = RoundedCornerShape(12.dp),
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    pad: PaddingValues = PaddingValues(horizontal = 12.dp),
    describe: String? = if (text == null) label else null,
) {
    val color = if (enabled) fg else fg.copy(alpha = 0.4f)
    Box(
        modifier.ring(shape).clip(shape).background(bg)
            .combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = onLongClick, onClickLabel = label)
            .semantics { if (describe != null) contentDescription = describe }
            .padding(pad),
        contentAlignment = Alignment.Center,
    ) {
        if (!text.isNullOrEmpty()) Txt(text, style, color, lines = 1)
        if (icon != null) Icon(icon, null, Modifier.size(iconSize.dp), tint = color)
    }
}

@Composable
fun Chip(text: String, color: Color) {
    if (text.isNotEmpty()) Txt(text, T.s16, color, Modifier.background(C.Line, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), lines = 1)
}

/** Pasek polozenia: przeciagniecie albo dotkniecie ustawia wartosc, wysylana po puszczeniu palca. */
@Composable
fun Bar(value: Int?, modifier: Modifier, label: String, enabled: Boolean = true, onMove: (Int?) -> Unit = {}, track: Brush? = null, onSet: (Int) -> Unit) {
    var drag by remember { mutableStateOf<Int?>(null) }
    var remote by remember { mutableStateOf(false) }         // wartosc zmienia pilot
    val set by rememberUpdatedState(onSet)
    val move by rememberUpdatedState(onMove)
    val touch = if (!enabled) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { set((it.x * 100 / size.width).toInt().coerceIn(0, 100)) } }
        .pointerInput(Unit) {
            var last = 0
            detectHorizontalDragGestures(
                onDragStart = { last = (it.x * 100 / size.width).toInt().coerceIn(0, 100); drag = last; move(last) },
                onDragCancel = { drag = null; move(null) },
                onDragEnd = { drag = null; move(null); set(last) },
            ) { ch, _ -> ch.consume(); last = (ch.position.x * 100 / size.width).toInt().coerceIn(0, 100); drag = last; move(last) }
        }
    val v = drag ?: value ?: 0
    val keys = Modifier.adjustable(RoundedCornerShape(12.dp), enabled, false, { value ?: 0 }, { remote = it != null; onMove(it) }, onSet)
    Box(modifier.height(44.dp).then(keys).semantics { contentDescription = "$label, $v%" }.then(touch), contentAlignment = Alignment.CenterStart) {
        // kazdy suwak w aplikacji wyglada tak samo: cienki pasek i kropka w miejscu wartosci
        val up = if (remote) Modifier.offset(y = (-6).dp) else Modifier          // miejsce na podpowiedz pod kropka
        val known = drag != null || value != null
        if (track != null) Box(up.fillMaxWidth().height(8.dp).background(track, CircleShape))
        else {
            Box(up.fillMaxWidth().height(8.dp).background(C.Btn, CircleShape))
            if (v > 0) Box(up.fillMaxWidth(v / 100f).height(8.dp).background(C.Blue, CircleShape))
        }
        if (known) Box(up.fillMaxWidth(), contentAlignment = BiasAlignment(v / 50f - 1, 0f)) { Box(Modifier.size(26.dp).background(if (enabled) C.Fg else C.Mut, CircleShape)) }
        // bez drugiego OK zmiana przepada, wiec podpowiadamy, co nacisnac
        if (remote) BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Txt(if (maxWidth >= 200.dp) "OK zapisuje, Wstecz anuluje" else "OK zapisuje", T.s16.copy(fontSize = 11.sp, lineHeight = 12.sp), C.Green, lines = 1)
        }
    }
}

@Composable
fun Toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.width(60.dp).height(34.dp).ring(CircleShape).clip(CircleShape).background(if (on) C.Acc else C.Btn)
            .toggleable(on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }.padding(4.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(26.dp).background(C.Fg, CircleShape)) }
}
