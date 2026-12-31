package io.github.lector81.suplus.core

/** Nazwa kanalu w SUPLA, ktorym mozna wlaczac cisze. */
const val QUIET_NAME = "Cisza"

/** Kanaly do wyboru w ustawieniach ciszy: tylko wlaczniki o tej nazwie, zeby nikt nie wybral przypadkiem gniazdka. */
fun quietChannels(all: List<ChannelView>): List<ChannelView> = all.filter { (it.func == 130 || it.func == 140) && it.kind == Kind.SWITCH && plain(it.name).trim() == plain(QUIET_NAME) }

/**
 * Cisza: do kiedy panel milczy. Czas liczy panel, a kanal w SUPLA tylko ja wlacza i wylacza, dlatego po kazdej zmianie po jednej stronie druga ma dostac to samo.
 * [until] w milisekundach, 0 = dzwiek wlaczony.
 */
class Quiet(until: Long = 0) {
    var until: Long = until
        private set
    private var last: Boolean? = null                        // ostatni znany stan kanalu
    private var want: Boolean? = null                        // stan, ktory kanal ma dopiero dostac
    private var sent: Boolean? = null                        // wyslane, ale kanal jeszcze nie potwierdzil
    private var sentAt = 0L

    fun on(now: Long) = until > now

    /** Dotkniecie kafelka. */
    fun flip(now: Long, length: Long) {
        until = if (on(now)) 0 else now + length
        want = until > 0
    }

    /** Inny kanal albo jego brak: stan poprzedniego nic juz nie znaczy. Trwajaca cisza przechodzi na nowy kanal. */
    fun relink(now: Long) {
        last = null
        sent = null
        want = true.takeIf { on(now) }
    }

    /** Wolane co sekunde. [channel] = stan przypisanego kanalu, null = nie ma go albo jest offline. Oddaje polecenie dla kanalu albo null. */
    fun tick(now: Long, length: Long, channel: Boolean?): Boolean? {
        if (until in 1..now) {
            until = 0
            want = false
        }
        if (channel == null) return null
        if (sent == channel || now - sentAt > ECHO) sent = null
        want?.let { w ->
            want = null
            last = channel
            if (w == (sent ?: channel)) return null
            sent = w
            sentAt = now
            return w
        }
        if (channel != last) {
            if (!channel) until = 0 else if (!on(now)) until = now + length
            last = channel
        }
        return null
    }

    private companion object { const val ECHO = 5000L }
}

/** "5:12:40", a ponizej godziny "12:40". */
fun leftText(ms: Long): String {
    val s = (ms + 999) / 1000
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
}

/** Czas ciszy na suwaku: do godziny co 15 minut, potem co pol godziny, do 12 godzin. */
val QUIET_TIMES: List<Int> = listOf(15, 30, 45) + (60..720 step 30)

fun lengthText(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} godz."
    else -> "${min / 60} godz. ${min % 60} min"
}
