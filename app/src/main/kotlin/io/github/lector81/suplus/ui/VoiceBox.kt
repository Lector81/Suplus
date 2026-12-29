package io.github.lector81.suplus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.VoiceState
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.VoiceReply
import kotlinx.coroutines.delay

private const val EXAMPLES = "Powiedz na przykład: „zapal światło w salonie”, „zamknij rolety”, „ustaw 21 stopni w sypialni”, „uruchom scenę dobranoc”, „co jest otwarte”."

/** Okno sterowania glosem: sluchanie, wybor kanalu, potwierdzenie albo odpowiedz. Dotkniecie obok zamyka je bez wysylania czegokolwiek. */
@Composable
fun VoiceBox(state: VoiceState, actions: Actions) {
    val reply = (state as? VoiceState.Reply)?.reply
    Shade(actions::closeVoice, step = reply ?: Unit) { VoiceCard(state, reply, actions) }
}

/** Panel czeka na odpowiedz glosem; dotkniecie tez dziala. */
@Composable
private fun Hearing(hint: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(44.dp).pulse(C.Acc, 0.3f).padding(4.dp).background(C.Acc, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Mic, null, Modifier.size(18.dp), tint = C.OnAcc) }
    Txt(hint, T.s16, C.Mut)
}

@Composable
private fun VoiceCard(state: VoiceState, reply: VoiceReply?, actions: Actions) {
    LaunchedEffect(state, reply) {
        if (reply != null) {
            delay(if (reply is VoiceReply.Answer || reply is VoiceReply.Unknown) 12_000 else 30_000)
            actions.closeVoice()
        }
    }
    Column(
        Modifier.width(720.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val heard = (state as? VoiceState.Reply)?.heard.orEmpty()
        val hearing = (state as? VoiceState.Reply)?.listening == true
        if (state is VoiceState.Listening) {
            Box(Modifier.padding(vertical = 10.dp).size(96.dp).pulse(C.Acc, 0.3f).padding(6.dp).background(C.Acc, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Mic, null, Modifier.size(38.dp), tint = C.OnAcc)
            }
            Txt("Słucham...", T.s36)
            Txt(state.text.ifEmpty { EXAMPLES }, T.s20, if (state.text.isEmpty()) C.Mut else C.Fg, align = TextAlign.Center)
            Btn(actions::closeVoice, Modifier.size(220.dp, 60.dp), "Anuluj", style = T.s24)
            return@Column
        }
        if (heard.isNotEmpty()) Txt("„$heard”", T.s20, C.Mut, align = TextAlign.Center)
        when (reply) {
            is VoiceReply.Confirm -> {
                val yes = if ('\n' !in reply.question) "Tak" else if (reply.commands.singleOrNull()?.op == Op.HOLD) "Wyślij impuls" else "Zamknij"
                Txt(reply.question.substringBefore('\n'), T.s24, align = TextAlign.Center)
                if ('\n' in reply.question) Txt(reply.question.substringAfter('\n'), T.s20, C.Mut, align = TextAlign.Center)
                if (hearing) Hearing("Powiedz „tak” albo „nie”.")
                Buttons(actions, yes, "Anuluj") { actions.runVoice(reply.commands) }
            }

            is VoiceReply.Choose -> {
                Txt("Co masz na myśli?", T.s24)
                if (hearing) Hearing("Powiedz nazwę albo „pierwsza”, „druga”...")
                for ((name, r) in reply.options) Btn(
                    { actions.pickVoice(r) }, Modifier.fillMaxWidth().height(60.dp), name,
                )
                Btn(actions::closeVoice, Modifier.size(220.dp, 60.dp), "Anuluj", style = T.s24)
            }

            is VoiceReply.Answer -> {
                Txt(reply.text, T.s24, align = TextAlign.Center)
                Buttons(actions, "Powiedz coś jeszcze") { actions.listen() }
            }

            is VoiceReply.Unknown -> {
                Txt(reply.text, T.s24, C.Orange, align = TextAlign.Center)
                Txt(EXAMPLES, T.s16, C.Mut, align = TextAlign.Center)
                Buttons(actions, "Spróbuj ponownie") { actions.listen() }
            }

            is VoiceReply.Run, null -> Unit
        }
    }
}

@Composable
private fun Buttons(actions: Actions, yes: String, no: String = "Zamknij", onYes: () -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Btn(actions::closeVoice, Modifier.weight(1f).height(64.dp), no, style = T.s24)
        Btn(onYes, Modifier.weight(1f).height(64.dp), yes, style = T.s24, bg = C.Acc, fg = C.OnAcc)
    }
