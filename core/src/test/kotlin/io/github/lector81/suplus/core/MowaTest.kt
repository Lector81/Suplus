package io.github.lector81.suplus.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MowaTest {
    @Test
    fun znakiNaSlowa() {
        assertEquals("30,2 stopni, powyżej ustawionego progu 30 stopni.", spoken("30,2°, powyżej ustawionego progu 30°."))
        assertEquals("Taras: minus 2,4 stopni", spoken("Taras: -2,4 °C"))
        assertEquals("Zalanie, łazienka. Słaba bateria: 14 procent.", spoken("Zalanie – łazienka. Słaba bateria: 14%."))
        assertEquals("3520 watów, 12,3 kilowatów, 5 kilowatogodzin, 10 minut", spoken("3520 W, 12,3 kW, 5 kWh, 10 min."))
        assertEquals("Wykonać: zgaś światło?", spoken("Wykonać: „zgaś światło”?"))
    }

    @Test
    fun czytaniePowiadomien() {
        val move = Notice(1, 1, 1010, "Garaż", "Wykryto ruch.")
        val flood = Notice(1, 2, 1000, "Pralnia", "Wykryto zalanie.", true)
        assertEquals("Garaż. Wykryto ruch.", readAloud(listOf(move), false))
        assertEquals("", readAloud(listOf(move), true))
        assertEquals("Pralnia. Wykryto zalanie. Dwa nowe powiadomienia.", readAloud(listOf(flood, move), false))
        assertEquals("Pralnia. Wykryto zalanie.", readAloud(listOf(move, flood), true))
    }

    @Test
    fun odpowiedzi() {
        val v = viewsOf(listOf(
            SuplaChannel(1, 140, true, caption = "Salon"), SuplaChannel(2, 110, true, caption = "Roleta kuchnia"), SuplaChannel(3, 420, true, caption = "Sypialnia"),
            SuplaChannel(4, 20, true, caption = "Garaż"), SuplaChannel(5, 140, true, caption = "Hol"), SuplaChannel(6, 140, true, caption = "Ogród"), SuplaChannel(7, 140, true, caption = "Taras"),
        ), emptySet())
        fun say(vararg c: VoiceCommand) = answerTo(c.toList(), v)
        assertEquals("Włączam: Salon.", say(VoiceCommand(Op.A, 1)))
        assertEquals("Zamykam: Roleta kuchnia.", say(VoiceCommand(Op.B, 2)))
        assertEquals("Ustawiam: Roleta kuchnia, zamknięcie 40 procent.", say(VoiceCommand(Op.SET, 2, 40)))
        assertEquals("Ustawiam: Sypialnia, 21 stopni.", say(VoiceCommand(Op.TEMP, 3, 210)))
        assertEquals("Ustawiam: Sypialnia, 21,5 stopni.", say(VoiceCommand(Op.TEMP, 3, 215)))
        assertEquals("Wysyłam impuls: Garaż.", say(VoiceCommand(Op.HOLD, 4)))
        assertEquals("Włączam: Salon, Hol i kolejne, razem 4.", say(VoiceCommand(Op.A, 1), VoiceCommand(Op.A, 5), VoiceCommand(Op.A, 6), VoiceCommand(Op.A, 7)))
        assertEquals("Wszystko już wyłączone.", say(VoiceCommand(Op.B, 1), VoiceCommand(Op.B, 5), VoiceCommand(Op.B, 6), VoiceCommand(Op.B, 7)))
        assertEquals("", say())
    }

    @Test
    fun rodzaje() {
        assertEquals(listOf(NoticeType.GATE, NoticeType.OPENING, NoticeType.MOTION, NoticeType.FLOOD, NoticeType.VALVE, NoticeType.LIGHT, NoticeType.POWER, NoticeType.SENSOR, null, null),
            listOf(20, 230, 1010, 1000, 500, 140, 130, 80, 40, 110).map { noticeType(it) })
        assertEquals(880, Signals.millis(3))
    }
}
