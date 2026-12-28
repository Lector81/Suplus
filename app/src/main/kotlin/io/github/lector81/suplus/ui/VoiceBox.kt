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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.VoiceState
import io.github.lector81.suplus.core.VoiceReply
import kotlinx.coroutines.delay

private const val EXAMPLES = "Powiedz na przykład: „zapal światło w salonie”, „zamknij rolety”, „ustaw 21 stopni w sypialni”, „uruchom scenę dobranoc”, „co jest otwarte”."

/** Okno sterowania glosem: sluchanie, wybor kanalu, potwierdzenie albo odpowiedz. Dotkniecie obok zamyka je bez wysylania czegokolwiek. */
@Composable
fun VoiceBox(state: VoiceState, actions: Actions) {
    // wybor jednego z kilku kanalow moze jeszcze wymagac potwierdzenia
    var chosen by remember(state) { mutableStateOf<VoiceReply?>(null) }
    val reply = chosen ?: (state as? VoiceState.Reply)?.reply
    Shade(actions::closeVoice, step = reply ?: Unit) { VoiceCard(state, reply, actions) { chosen = it } }
}

@Composable
private fun VoiceCard(state: VoiceState, reply: VoiceReply?, actions: Actions, choose: (VoiceReply) -> Unit) {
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
                Txt(reply.question, T.s24, align = TextAlign.Center)
                Buttons(actions, "Tak", "Anuluj") { actions.runVoice(reply.commands) }
            }

            is VoiceReply.Choose -> {
                Txt("Co masz na myśli?", T.s24)
                for ((name, r) in reply.options) Btn(
                    { if (r is VoiceReply.Run) actions.runVoice(r.commands) else choose(r) }, Modifier.fillMaxWidth().height(60.dp), name,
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
