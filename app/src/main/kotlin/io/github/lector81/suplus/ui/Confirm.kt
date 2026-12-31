package io.github.lector81.suplus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.HALF_OPEN
import io.github.lector81.suplus.core.Ask
import io.github.lector81.suplus.core.Asks
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Event
import io.github.lector81.suplus.core.GroupView
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.P
import io.github.lector81.suplus.core.already
import io.github.lector81.suplus.core.askOf
import io.github.lector81.suplus.core.askOfGroup
import io.github.lector81.suplus.core.fmt
import io.github.lector81.suplus.core.gatePlan
import io.github.lector81.suplus.core.gateText
import io.github.lector81.suplus.core.gatesToMove
import io.github.lector81.suplus.core.Many
import io.github.lector81.suplus.core.groupView
import io.github.lector81.suplus.core.offlineText
import io.github.lector81.suplus.core.valveWarning

/**
 * Polecenia z ekranu przechodza tedy, wiec o potwierdzeniu decyduje jedno miejsce, a nie kazdy kafelek osobno.
 * [direct] wysyla bez pytania: po potwierdzeniu.
 */
class Asking(val direct: Actions, private val ui: UiState, private val ask: (Question) -> Unit) : Actions by direct {
    private val asks get() = ui.settings.asks

    override fun send(op: Op, id: Int, param: Int) {
        val v = ui.channels.firstOrNull { it.id == id }
        val type = v?.let { askOf(it.func) }
        val counts = when {
            v == null || !v.online || op == Op.STOP -> false
            v.kind == Kind.VALVE && param == 1 -> false              // pytanie o zawor po zalaniu juz padlo
            v.kind != Kind.SWITCH || op == Op.HOLD || op == Op.A || op == Op.B -> true
            else -> !v.on || op == Op.SET && param == 0              // sama zmiana jasnosci nie pyta, zapalenie i zgaszenie tak
        }
        if (v == null || type == null || !counts || !asks.touch(P.SUBJECT_CHANNEL, id, type)) direct.send(op, id, param)
        else ask(question(v, op, param))
    }

    private fun question(v: ChannelView, op: Op, param: Int): Question {
        // przelacznik zamieniamy na konkretne polecenie: stan moze sie zmienic, zanim ktos potwierdzi
        val real = if (op != Op.HOLD || v.kind == Kind.GATE) op else if (v.kind == Kind.SWITCH) (if (v.on) Op.B else Op.A) else if (v.event == Event.ON) Op.B else Op.A       // w zaworze wartosc niezerowa oznacza zamkniety, wiec decyduje zdarzenie
        val opens = v.kind == Kind.GATE || v.kind == Kind.LOCK || v.kind == Kind.VALVE || v.kind == Kind.SHUTTER
        val yes = when (real) {
            Op.A -> if (opens) "Otwórz" else "Włącz"
            Op.B -> if (opens) "Zamknij" else "Wyłącz"
            Op.HOLD -> "Wyślij impuls"
            else -> "Ustaw"
        }
        val text = when {
            real == Op.HOLD && v.gate == Gate.PARTIAL -> HALF_OPEN
            real == Op.HOLD -> "Panel nie zna położenia tej bramy. Impuls może ją otworzyć albo zamknąć."
            op == Op.TEMP -> "Ustawić ${fmt("%.1f°", param / 10.0)}?"
            op == Op.PROGRAM -> "Włączyć program tygodniowy?"
            op == Op.MANUAL -> "Przełączyć na tryb ręczny?"
            op == Op.SET && v.kind == Kind.SHUTTER -> "Zamknąć w $param%?"
            op == Op.SET -> "Ustawić jasność $param%?"
            real == Op.A -> if (opens) "Otworzyć?" else "Włączyć?"
            real == Op.B -> if (opens) "Zamknąć?" else "Wyłączyć?"
            else -> "Zmienić ustawienie?"
        }
        val extra = if (v.kind == Kind.GATE && real != Op.HOLD) listOf("Wyślij impuls" to { direct.send(Op.HOLD, v.id) }) else emptyList()
        return Question(v.name, text, yes, extra) { direct.send(real, v.id, param) }
    }

    override fun scene(id: Int, run: Boolean) {
        val s = ui.scenes.firstOrNull { it.id == id }
        if (s == null || !run || !asks.touch(P.SUBJECT_SCENE, id, Ask.SCENE)) direct.scene(id, run)
        else ask(Question(s.name, "Uruchomić scenę?", "Uruchom") { direct.scene(id, true) })
    }

    override fun group(op: Op, id: Int, param: Int) {
        val g = ui.groups.firstOrNull { it.id == id }?.let { groupView(it, ui.channels.associateBy { v -> v.id }) }
        val type = g?.let { askOfGroup(it.func) }
        if (g == null || type == null || op == Op.STOP) return direct.group(op, id, param)
        if (!g.online) return direct.say(offlineText(g.name, P.SUBJECT_GROUP))
        val asked = asks.touch(P.SUBJECT_GROUP, id, type)
        if (g.kind == Kind.GATE) return gates(g, asked)
        val warning = if (g.kind == Kind.VALVE && op == Op.A) valveWarning(g.valve) else ""
        if (!asked && warning.isEmpty()) return direct.group(op, id, param)
        val switch = g.kind == Kind.SWITCH || g.kind == Kind.HVAC
        val (what, yes) = when (op) {
            Op.A -> if (switch) "Włączyć" to "Włącz" else "Otworzyć" to "Otwórz"
            Op.B -> if (switch) "Wyłączyć" to "Wyłącz" else "Zamknąć" to "Zamknij"
            Op.PROGRAM -> "Włączyć program" to "Włącz"
            Op.MANUAL -> "Przełączyć na tryb ręczny" to "Przełącz"
            else -> "Wykonać" to "Tak"
        }
        val names = g.members.take(6).joinToString(", ") { it.name } + if (g.members.size > 6) " i ${g.members.size - 6} kolejnych" else ""
        ask(Question(g.name, "$warning $what całą grupę?".trim() + if (names.isEmpty()) "" else "\nW grupie: $names.", yes) { direct.group(op, id, if (warning.isEmpty()) param else 1) })
    }

    /** Okno grupy bram: polecenie dostaja tylko te, ktorych dotyczy. */
    private fun gates(g: GroupView, asked: Boolean) {
        val plan = gatePlan(g)
        fun all(op: Op, list: List<ChannelView>) = list.forEach { direct.send(op, it.id) }
        // bez pytan i bez watpliwosci: wszystkie bramy sa w tym samym polozeniu
        if (!asked && plan.skipped.isEmpty() && plan.open.isEmpty() != plan.closed.isEmpty())
            return if (plan.closed.isEmpty()) all(Op.B, plan.open) else all(Op.A, plan.closed)
        val mixed = plan.open.isNotEmpty() && plan.closed.isNotEmpty() || plan.skipped.isNotEmpty()
        val known = plan.open.isNotEmpty() || plan.closed.isNotEmpty()
        ask(Question(
            g.name,
            when {
                known && plan.skipped.isNotEmpty() -> "„Zamknij” i „Otwórz” pominą: ${plan.skipped.joinToString(", ") { it.name }}. Impuls ruszy wszystkie bramy, każdą w swoją stronę."
                mixed && known -> "Impuls ruszy wszystkie bramy, każdą w swoją stronę."
                !known -> "Panel nie zna położenia tych bram. Impuls może je otworzyć albo zamknąć."
                else -> ""
            },
            "",
            listOfNotNull(
                ("Zamknij otwarte (${plan.open.size})" to { all(Op.B, plan.open) }).takeIf { plan.open.isNotEmpty() },
                ("Otwórz zamknięte (${plan.closed.size})" to { all(Op.A, plan.closed) }).takeIf { plan.closed.isNotEmpty() },
                "Impuls do wszystkich" to { direct.group(Op.HOLD, g.id) },
            ),
            g.members.map { it.name to gateText(it) },
        ) {})
    }

    /** Czy caly boks pyta, gdy nikt tego nie wybral: bramy i przekazniki zawsze, reszta jak w Panelu. */
    fun manyAsks(m: Many, list: List<ChannelView>) = m == Many.GATES || m == Many.POWER || m == Many.SHUTTERS && asks.touch(Ask.SHUTTERS) ||
        list.any { v -> askOf(v.func)?.let { asks.touch(P.SUBJECT_CHANNEL, v.id, it) } == true }

    /** Caly boks naraz: jedno pytanie zamiast osobnego przy kazdym kanale. [asked]: wybor z okna "Steruj grupa". */
    fun many(m: Many, list: List<ChannelView>, on: Boolean, asked: Boolean? = null) {
        val live = list.filter { it.online }
        if (live.isEmpty()) return direct.say("Wszystko w tym boksie jest offline.")
        if (m == Many.GATES) return manyGates(list, on, asked != false)
        // zawor zamkniety po zalaniu otwiera sie tylko pojedynczo, po ostrzezeniu
        val go = if (m == Many.VALVES && on) live.filter { valveWarning(it.valve).isEmpty() } else live
        if (go.isEmpty()) return direct.say("Te zawory zamknęły się po alarmie. Otwórz je pojedynczo.")
        val left = if (go.size < live.size) " Pominięte po alarmie: ${(live - go.toSet()).joinToString(", ") { it.name }}." else ""
        // na ekranie zostaje komunikat o ostatnim kanale, wiec te, ktore juz sa w tym stanie, ida pierwsze
        val op = if (on) Op.A else Op.B
        val run = { go.sortedBy { already(it, op) == null }.forEach { direct.send(op, it.id) } }
        if (asked == false) {
            run()
            return if (left.isEmpty()) Unit else direct.say(left.trim())
        }
        val what = when (m) {
            Many.SHUTTERS -> if (on) "Otworzyć wszystkie rolety w tym boksie" else "Zamknąć wszystkie rolety w tym boksie"
            Many.VALVES -> if (on) "Otworzyć wszystkie zawory w tym boksie" else "Zamknąć wszystkie zawory w tym boksie"
            Many.LIGHTS -> if (on) "Włączyć wszystkie światła w tym boksie" else "Wyłączyć wszystkie światła w tym boksie"
            else -> if (on) "Włączyć wszystko w tym boksie" else "Wyłączyć wszystko w tym boksie"
        }
        if (asked == true || left.isNotEmpty() || manyAsks(m, go)) ask(Question("$what (${go.size})?", names(go) + left, if (on) m.on else m.off) { run() }) else run()
    }

    private fun names(list: List<ChannelView>) = list.take(6).joinToString(", ") { it.name } + (if (list.size > 6) " i ${list.size - 6} kolejnych" else "") + "."

    private fun manyGates(list: List<ChannelView>, open: Boolean, asked: Boolean) {
        val go = gatesToMove(list, open)
        val done = list.filter { it.online && it.gate == if (open) Gate.OPEN else Gate.CLOSED }
        val unsure = list - go.toSet() - done.toSet()
        val skipped = if (unsure.isEmpty()) "" else "Pominięte, bo panel nie jest pewny ich położenia: ${names(unsure)}"
        if (go.isEmpty()) return direct.say(if (unsure.isEmpty()) (if (open) "Wszystkie bramy są już otwarte." else "Wszystkie bramy są już zamknięte.") else skipped)
        val run = { go.forEach { direct.send(if (open) Op.A else Op.B, it.id) } }
        if (!asked) {
            run()
            return if (skipped.isEmpty()) Unit else direct.say(skipped)
        }
        ask(Question("${if (open) "Otworzyć" else "Zamknąć"} bramy (${go.size})?", skipped, if (open) "Otwórz" else "Zamknij", rows = list.map { it.name to gateText(it) }) { run() })
    }
}

private fun asksText(on: Boolean) = if (on) "pyta" else "nie pyta"

/** Wyjatek dla jednego kanalu, grupy albo sceny. */
@Composable
internal fun AskChoice(asks: Asks, subject: Int, id: Int, type: Ask, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val own = asks.own[subject to id]
    Txt("Potwierdzenie", T.s20)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((value, name) in listOf(null to "Jak w Panelu", true to "Zawsze pytaj", false to "Nie pytaj")) Btn(
            { actions.change { it.copy(asks = it.asks.withOwn(subject, id, value)) } }, Modifier.weight(1f).height(52.dp), name, style = T.s16,
            bg = if (own == value) C.Acc else C.Btn, fg = if (own == value) C.OnAcc else C.Fg, pad = PaddingValues(horizontal = 6.dp),
        )
    }
    Txt(
        when (own) {
            null -> "Teraz: dotyk ${asksText(asks.touch(type))}, głos ${asksText(asks.voice(type))}. Zmienisz to w Panel → Sterowanie."
            true -> "Pyta przed każdym poleceniem, dotykiem i głosem."
            false -> "Wykonuje od razu, dotykiem i głosem." + if (type == Ask.VALVE || type == Ask.GROUP_RISKY) " Po zalaniu i przy niepewnym stanie panel i tak zapyta." else ""
        },
        T.s16, C.Mut,
    )
}

/** Okno po przytrzymaniu sceny albo grupy. */
@Composable
internal fun AskBox(name: String, asks: Asks, subject: Int, id: Int, type: Ask, actions: Actions, close: () -> Unit) = Shade(close) {
    Column(Modifier.width(640.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Txt(name, T.s24, lines = 2)
        AskChoice(asks, subject, id, type, actions)
        Btn(close, Modifier.fillMaxWidth().height(60.dp), "Gotowe", style = T.s24)
    }
}
