package io.github.lector81.suplus.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Co pokazuje wykres. Zuzycie to slupki, reszta to linia. */
enum class Series(val title: String) { USE("Zużycie"), GIVEN("Oddana"), TEMP("Temperatura"), HUM("Wilgotność"), VALUE("Pomiar") }

/** Zapis z historii: stan licznika albo pomiar, przy czujniku wilgotnosci takze ona, a przy liczniku energii stan energii oddanej
 * i to samo dla kazdej fazy: pobrana i oddana. */
data class Sample(val at: Long, val value: Double?, val hum: Double? = null, val given: Double? = null, val phases: List<Pair<Double?, Double?>> = emptyList())

/** Kanal, ktorego wykres mozna pokazac: licznik, termometr albo termometr przypisany do termostatu. */
fun chartRef(c: SuplaChannel, find: (Int) -> SuplaChannel?): CounterRef? {
    fun own(x: SuplaChannel) = if (x.func in setOf(40, 42, 45, 520)) CounterRef(x.id, x.func, x.units) else counterRef(x)?.takeIf { it.func != 350 }
    return own(c) ?: listOf(c.meterId, c.thermoId).firstNotNullOfOrNull { id -> if (id == 0) null else find(id)?.let(::own) }
}

fun seriesOf(func: Int): List<Series> = when (func) {
    40 -> listOf(Series.TEMP)
    42 -> listOf(Series.HUM)
    45 -> listOf(Series.TEMP, Series.HUM)
    520 -> listOf(Series.VALUE)
    else -> listOf(Series.USE)
}

/** Granice przedzialow w sekundach. Slupki: pelne godziny albo dni wedlug zegara tabletu; linia: co 10 minut, godzine albo 4 godziny. */
fun chartEdges(p: Period, bars: Boolean, now: Long, zone: ZoneId): List<Long> {
    if (bars) {
        val t = Instant.ofEpochSecond(now).atZone(zone)
        if (p == Period.DAY) return t.truncatedTo(ChronoUnit.HOURS).toEpochSecond().let { h -> (-23..1).map { h + it * 3600L } }
        val day = t.toLocalDate()
        return ((if (p == Period.WEEK) -6 else -29)..1).map { day.plusDays(it.toLong()).atStartOfDay(zone).toEpochSecond() }
    }
    val step = if (p == Period.DAY) 600L else if (p == Period.WEEK) 3600L else 4 * 3600L
    val end = (now / step + 1) * step
    val n = (p.hours * 3600L / step).toInt()
    return (-n..0).map { end + it * step }
}

/** Zuzycie w przedzialach. Miedzy zapisami rozklada sie rowno, a cofniecie licznika (zerowanie) jest pomijane. null = brak zapisow. */
fun usePerSlot(samples: List<Sample>, edges: List<Long>): List<Double?> {
    val out = arrayOfNulls<Double>(edges.size - 1)
    val list = samples.filter { it.value != null }
    for ((a, b) in list.zipWithNext()) {
        val d = b.value!! - a.value!!
        if (b.at <= a.at || d < 0) continue
        for (i in out.indices) {
            val part = minOf(b.at, edges[i + 1]) - maxOf(a.at, edges[i])
            if (part > 0) out[i] = (out[i] ?: 0.0) + d * part / (b.at - a.at)
        }
    }
    return out.toList()
}

/** Srednia w przedzialach. Pojedynczy brak zapisu nie przerywa linii: przyjmuje wartosc pomiedzy sasiadami. */
fun avgPerSlot(samples: List<Sample>, edges: List<Long>, pick: (Sample) -> Double?): List<Double?> {
    val sum = DoubleArray(edges.size - 1)
    val n = IntArray(edges.size - 1)
    val step = edges[1] - edges[0]
    for (s in samples) {
        val v = pick(s) ?: continue
        val i = ((s.at - edges[0]).floorDiv(step)).toInt()
        if (i in n.indices) { sum[i] += v; n[i]++ }
    }
    val avg = n.indices.map { if (n[it] == 0) null else sum[it] / n[it] }
    return avg.mapIndexed { i, v -> v ?: avg.getOrNull(i - 1)?.let { a -> avg.getOrNull(i + 1)?.let { b -> (a + b) / 2 } } }
}

/** Okragle wartosci na osi, od dolu do gory. */
fun chartTicks(min: Double, max: Double, zero: Boolean): List<Double> {
    val lo = if (zero) minOf(0.0, min) else min            // energia oddana jest ponizej zera
    val span = maxOf(max - lo, if (zero) 1e-3 else 1.0)
    val raw = span / 4
    val base = 10.0.pow(floor(log10(raw)))
    val step = base * listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * base >= raw * 0.999 }
    val from = floor(lo / step + 1e-9).toLong()
    val to = ceil((lo + span) / step - 1e-9).toLong()
    return (from..to).map { it * step }
}

/** Podpis na osi: tyle miejsc po przecinku, ile wymaga odstep. */
fun tickText(v: Double, step: Double): String {
    val digits = (0..4).first { d -> d == 4 || abs(step * 10.0.pow(d) - Math.round(step * 10.0.pow(d))) < 1e-6 }
    return fmt("%.${digits}f", if (abs(v) < step / 1000) 0.0 else v)
}

fun chartUnit(ref: CounterRef, s: Series): String = when (s) {
    Series.TEMP -> "°C"
    Series.HUM -> "%"
    Series.VALUE -> ref.units?.after?.trim().orEmpty()
    Series.USE, Series.GIVEN -> if (ref.func == 310) "kWh" else ref.units?.after?.trim()?.ifEmpty { null } ?: if (ref.func == 315) "kWh" else if (ref.func == 340) "" else "m³"
}

fun chartValue(ref: CounterRef, s: Series, v: Double): String = when (s) {
    Series.TEMP -> fmt("%.1f °C", v)
    Series.HUM -> fmt("%.0f%%", v)
    Series.VALUE -> (ref.units?.before ?: "") + fmt("%.${(ref.units?.precision ?: 2).coerceIn(0, 4)}f", v) + (ref.units?.after ?: "")
    Series.USE, Series.GIVEN -> amountText(ref, v)
}

private val SHORT = listOf("pn", "wt", "śr", "cz", "pt", "so", "nd")
private fun hour(t: LocalDateTime) = "${t.hour}:" + "%02d".format(t.minute)
fun dayShort(t: LocalDateTime) = "${SHORT[t.dayOfWeek.value - 1]} ${t.dayOfMonth}.${"%02d".format(t.monthValue)}"

/** Przedzial slowami: "dziś 14:00–15:00", "wt 22.12" albo "wczoraj 6:10". */
fun slotText(from: Long, to: Long, p: Period, bars: Boolean, now: LocalDateTime, zone: ZoneId): String {
    fun at(s: Long) = Instant.ofEpochSecond(s).atZone(zone).toLocalDateTime()
    val a = at(from)
    val day = when (a.toLocalDate()) { now.toLocalDate() -> "dziś"; now.toLocalDate().minusDays(1) -> "wczoraj"; else -> dayShort(a) }
    return if (!bars) "$day ${hour(a)}" else if (p == Period.DAY) "$day ${hour(a)}–${hour(at(to))}" else day
}
