package io.github.lector81.suplus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.core.Access
import io.github.lector81.suplus.core.Pins

/** Pyta o PIN, gdy jest ustawiony, a potem robi swoje. */
internal val LocalPin = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

/** Blokada ustawien kodem PIN. Sterowanie urzadzeniami nigdy o niego nie pyta. */
internal class PinGate {
    var code = ""
    var open by mutableStateOf(false)
    var waiting by mutableStateOf<List<() -> Unit>>(emptyList())     // co zrobic po podaniu kodu
    var making by mutableStateOf(false)
    var forgot by mutableStateOf(false)
    var wrong by mutableStateOf(0)
    val blocked get() = wrong >= Pins.TRIES
    val shut get() = code.isNotEmpty() && !open

    fun run(f: () -> Unit) { if (shut) waiting = waiting + f else f() }

    fun enter(pin: String) {
        if (blocked) return
        if (!Pins.fits(pin, code)) { wrong++; return }
        pass()
    }

    fun pass() {
        wrong = 0
        open = true
        val list = waiting
        waiting = emptyList()
        list.forEach { it() }
    }
}

/** Zmiana ustawien poza Panelem czeka na PIN. */
internal class Locked(private val direct: Actions, private val gate: PinGate) : Actions by direct {
    override fun change(f: (Settings) -> Settings) = gate.run { direct.change(f) }
    override fun keepLook() = gate.run { direct.keepLook() }
}

@Composable
private fun Frame(wide: Int = 440, content: @Composable () -> Unit) = Column(
    Modifier.width(wide.dp).imePadding().background(C.Card, RoundedCornerShape(28.dp)).keepTaps().verticalScroll(rememberScrollState()).padding(28.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
) { content() }

/** Cztery kropki i klawiatura; dziala tez cyframi z pilota. */
@Composable
private fun PinPad(title: String, note: String, bad: Boolean, on: Boolean, done: (String) -> Unit) {
    var pin by remember(title) { mutableStateOf("") }
    fun add(c: Char) {
        if (!on || pin.length >= Pins.LENGTH) return
        pin += c
        if (pin.length == Pins.LENGTH) { val p = pin; pin = ""; done(p) }
    }
    fun cut() { pin = pin.dropLast(1) }
    Column(
        Modifier.onPreviewKeyEvent { e ->
            val c = e.utf16CodePoint.toChar()
            if (c in '0'..'9') { if (e.type == KeyEventType.KeyDown) add(c); true }
            else if (e.key == Key.Backspace) { if (e.type == KeyEventType.KeyDown) cut(); true } else false
        },
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(title, T.s24)
        Row(Modifier.padding(vertical = 4.dp).semantics { contentDescription = "wpisane cyfry: ${pin.length} z ${Pins.LENGTH}" }, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(Pins.LENGTH) { i -> Box(Modifier.size(20.dp).then(if (i < pin.length) Modifier.background(C.Acc, CircleShape) else Modifier.border(2.dp, C.Mut, CircleShape))) }
        }
        Box(Modifier.heightIn(min = 24.dp), contentAlignment = Alignment.Center) { Txt(note, T.s16, if (bad) C.Orange else C.Mut, align = TextAlign.Center) }
        for (row in listOf("123", "456", "789", " 0<")) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (c in row) when (c) {
                ' ' -> Spacer(Modifier.size(100.dp, 68.dp))
                '<' -> Btn(::cut, Modifier.size(100.dp, 68.dp), icon = Icons.Left, iconSize = 24, label = "usuń cyfrę", bg = C.Card)
                else -> Btn({ add(c) }, Modifier.size(100.dp, 68.dp), c.toString(), style = T.s24, enabled = on, shape = RoundedCornerShape(16.dp))
            }
        }
    }
}

/** Pytanie o PIN: na stronie ustawien albo w oknie nad ekranem. */
@Composable
internal fun PinAsk(gate: PinGate, close: (() -> Unit)?) = Frame {
    PinPad(
        "Podaj kod PIN", if (gate.blocked) "Za dużo prób. Poczekaj 30 sekund." else if (gate.wrong > 0) "Nieprawidłowy kod. Spróbuj jeszcze raz." else "Ustawienia są zabezpieczone.",
        gate.wrong > 0, !gate.blocked, gate::enter,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Btn({ gate.forgot = true }, Modifier.weight(1.4f).height(48.dp), "Nie pamiętam kodu", style = T.s16, bg = C.Card, fg = C.Mut, pad = PaddingValues(horizontal = 4.dp))
        if (close != null) Btn(close, Modifier.weight(1f).height(48.dp), "Anuluj", style = T.s16)
    }
}

/** Nowy PIN, wpisany dwa razy. */
@Composable
internal fun PinMake(save: (String) -> Unit, close: () -> Unit) = Shade(close) {
    var first by remember { mutableStateOf("") }
    var differs by remember { mutableStateOf(false) }
    Frame {
        PinPad(if (first.isEmpty()) "Nowy kod PIN" else "Powtórz kod PIN", if (differs) "Kody były różne. Wpisz nowy od początku." else if (first.isEmpty()) "Wybierz 4 cyfry." else "Wpisz ten sam kod jeszcze raz.", differs, true) { p ->
            if (first.isEmpty()) { first = p; differs = false }
            else if (p == first) save(Pins.make(p))
            else { first = ""; differs = true }
        }
        Btn(close, Modifier.fillMaxWidth().height(48.dp), "Anuluj", style = T.s16)
    }
}

/** Propozycja przy pierwszym wejsciu do ustawien. */
@Composable
internal fun PinOffer(set: () -> Unit, skip: () -> Unit) = Shade(skip) {
    Frame(560) {
        Icons.Lock.let { androidx.compose.material3.Icon(it, null, Modifier.size(44.dp), tint = C.Green) }
        Txt("Bezpieczeństwo", T.s24)
        Txt("Zabezpiecz dostęp do ustawień kodem PIN.", T.s20, align = TextAlign.Center)
        Txt("Światła, bramy i rolety będą działać bez kodu. Kod ustawisz, zmienisz i wyłączysz w System → Kod PIN.", T.s16, C.Mut, align = TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Btn(skip, Modifier.weight(1f).height(60.dp), "Pomiń")
            Btn(set, Modifier.weight(1f).height(60.dp), "Ustaw", bg = C.Acc, fg = C.OnAcc)
        }
    }
}

/** Zapomniany PIN: potwierdzenie danymi z SUPLA Cloud, tak samo jak w SuplaWatch. Ustawienia zostaja. */
@Composable
internal fun PinForgot(actions: Actions, passed: () -> Unit, close: () -> Unit) = Shade(close) {
    var number by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val go = {
        if (!busy) {
            val id = number.trim().toIntOrNull() ?: 0
            if (id <= 0 || password.isEmpty()) error = "Podaj numer i hasło identyfikatora dostępu."
            else {
                busy = true
                error = ""
                actions.checkAccess(id, password) { r -> busy = false; if (r == Access.OK) passed() else error = r.text }
            }
        }
    }
    Column(
        Modifier.width(680.dp).imePadding().background(C.Card, RoundedCornerShape(28.dp)).keepTaps().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Txt("Nowy kod PIN", T.s24)
        Txt("Potwierdź, że to Twój panel. Na telefonie lub komputerze otwórz w SUPLA Cloud „Identyfikatory dostępu” i wybierz ten, z którego korzysta panel.", T.s16)
        Txt("Numer to ostatnia liczba w adresie tej strony: cloud.supla.org/access-identifiers/1234. Hasło jest w ramce Szczegóły, po kliknięciu ikony oka. To nie jest hasło do konta SUPLA.", T.s16, C.Mut)
        Field("Numer identyfikatora dostępu", number, KeyboardType.Number) { number = it.filter(Char::isDigit).take(9) }
        Field("Hasło identyfikatora", password, KeyboardType.Password, go) { password = it.take(32) }
        if (busy) Txt("Sprawdzam w SUPLA...", T.s16, C.Yellow) else if (error.isNotEmpty()) Txt(error, T.s16, C.Orange)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Btn(close, Modifier.weight(1f).height(56.dp), "Anuluj")
            Btn(go, Modifier.weight(1f).height(56.dp), "Sprawdź", bg = C.Acc, fg = C.OnAcc, enabled = !busy)
        }
    }
}

/** System → Kod PIN. */
@Composable
internal fun PinPage(ui: UiState, actions: Actions, make: () -> Unit) = Card("KOD PIN") {
    val on = ui.settings.pin.isNotEmpty()
    Line(if (on) "Ustawienia są zabezpieczone" else "Ustawienia są otwarte", if (on) "Panel zapyta o kod przy wejściu do ustawień i przy zmianie układu albo kafelka." else "Z kodem PIN nikt przypadkiem nie zmieni ustawień ani układu.") {
        if (on) Btn({ actions.change { it.copy(pin = "") } }, Modifier.size(140.dp, 52.dp), "Wyłącz", fg = C.Red)
        Btn(make, Modifier.size(140.dp, 52.dp), if (on) "Zmień" else "Ustaw", bg = if (on) C.Btn else C.Acc, fg = if (on) C.Fg else C.OnAcc)
    }
    Txt("Światła, bramy, rolety i termostaty działają bez kodu. Zapomniany kod zmienisz po potwierdzeniu numerem i hasłem identyfikatora dostępu z SUPLA Cloud.", T.s16, C.Mut)
}
