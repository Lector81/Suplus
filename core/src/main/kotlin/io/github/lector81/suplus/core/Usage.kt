package io.github.lector81.suplus.core

import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.util.Base64

/** Dostep do SUPLA Cloud, o ktory panel prosi serwer: haslo na chwile i adres, pod ktorym dziala. Nigdy nie jest zapisywany. */
class CloudToken(val token: String, val url: String, val seconds: Int) {
    override fun toString() = "CloudToken($url)"             // zeby haslo nie trafilo do dziennika

    companion object {
        /** Adres jest zakodowany po ostatniej kropce. Haslo wolno wyslac tylko szyfrowanym polaczeniem. */
        fun of(token: String, seconds: Int): CloudToken? {
            val url = runCatching { URL(String(Base64.getDecoder().decode(token.substringAfterLast('.', "")), Charsets.UTF_8).trim()) }.getOrNull() ?: return null
            if (url.protocol != "https" || url.host.isNullOrEmpty()) return null
            return CloudToken(token, "https://" + url.host + if (url.port > 0) ":${url.port}" else "", seconds)
        }
    }
}

/** Za jaki czas kafelek licznika pokazuje zuzycie. */
enum class Period(val title: String, val tail: String, val hours: Int) {
    TOTAL("Razem", "", 0), DAY("Ostatnie 24 h", "24 h", 24), WEEK("Ostatnie 7 dni", "7 dni", 168), THIS_MONTH("Bieżący miesiąc", "ten mies.", 0), MONTH("Ostatnie 30 dni", "30 dni", 720);

    /** Poczatek okresu w sekundach. Biezacy miesiac zaczyna sie o polnocy pierwszego dnia. */
    fun start(now: Long, zone: ZoneId): Long =
        if (this == THIS_MONTH) Instant.ofEpochSecond(now).atZone(zone).toLocalDate().withDayOfMonth(1).atStartOfDay(zone).toEpochSecond() else now - hours * 3600L
}

/** Licznik, ktorego historie zna SUPLA Cloud: wlasny kanal albo przypisany do wlacznika. */
data class CounterRef(val id: Int, val func: Int, val units: Units?)

fun counterRef(c: SuplaChannel): CounterRef? = if (c.func in setOf(310, 315, 320, 330, 340, 350, 530)) CounterRef(c.id, c.func, c.units) else null

/** Zapis z historii: czas w sekundach i stan licznika w jego jednostce. */
data class Log(val at: Long, val value: Double)

/** value = null: nie da sie policzyc. since = historia zaczyna sie dopiero wtedy, a nie na poczatku okresu. */
data class Span(val value: Double?, val since: Long? = null)

/** Roznica miedzy pierwszym zapisem w okresie a ostatnim. Licznik wyzerowany w tym czasie nie daje wyniku. */
fun spanOf(from: Long, first: Log?, last: Log?): Span {
    if (first == null || last == null || last.at < from) return Span(null)
    val d = last.value - first.value
    return if (d < -1e-6) Span(null) else Span(d.coerceAtLeast(0.0), first.at.takeIf { it - from > 2 * 3600 })
}

/** Kafelek licznika pokazuje zuzycie z okresu zamiast stanu. Bez danych jest kreska, a nie stan, ktory wygladalby jak zuzycie. */
fun withPeriod(v: ChannelView, p: Period, s: Span?): ChannelView {
    val ref = v.meterRef ?: return v
    if (p == Period.TOTAL || !v.online) return v
    val text = s?.value?.let { amountText(ref, it) } ?: "--"
    return if (v.kind == Kind.SWITCH) v.copy(counter = v.counter?.let { "$text / ${p.tail}" }) else v.copy(state = text, span = p.tail)
}

fun amountText(c: CounterRef, v: Double): String = when (c.func) {
    310 -> fmt("%.2f kWh", v)
    350 -> "${fmt("%.0f", v)} ${c.units?.after.orEmpty()}".trim()
    530 -> (c.units?.before ?: "") + fmt("%.${(c.units?.precision ?: 2).coerceIn(0, 4)}f", v) + (c.units?.after ?: "")
    else -> "${fmt("%.3f", v)} ${c.units?.after?.ifEmpty { null } ?: if (c.func == 315) "kWh" else if (c.func == 340) "" else "m³"}".trim()
}
