package io.github.lector81.suplus.core

import java.time.Instant
import java.time.LocalDate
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

/** Zakres wykresu: ostatnie godziny, dni albo miesiace. Strzalka wstecz przechodzi na pelne okresy z kalendarza. */
enum class Range(val title: String) { DAY("24 h"), WEEK("7 dni"), MONTH("30 dni"), QUARTER("90 dni"), YEAR("Rok") }

/** Ktory wykres: kanal, zakres i o ile okresow wstecz; 0 = ostatni, liczony do teraz, 1 = poprzedni pelny dzien, tydzien, miesiac, kwartal albo rok. */
data class ChartKey(val id: Int, val range: Range, val back: Int = 0)

/** Pierwszy dzien okresu z kalendarza i pierwszy dzien po nim. */
fun chartDays(r: Range, back: Int, today: LocalDate): Pair<LocalDate, LocalDate> = when (r) {
    Range.DAY -> today.minusDays(back.toLong()).let { it to it.plusDays(1) }
    Range.WEEK -> today.minusDays(today.dayOfWeek.value - 1L).minusWeeks(back.toLong()).let { it to it.plusWeeks(1) }
    Range.MONTH -> today.withDayOfMonth(1).minusMonths(back.toLong()).let { it to it.plusMonths(1) }
    Range.QUARTER -> today.withDayOfMonth(1).minusMonths((today.monthValue - 1) % 3 + 3L * back).let { it to it.plusMonths(3) }
    Range.YEAR -> today.withDayOfYear(1).minusYears(back.toLong()).let { it to it.plusYears(1) }
}

private val MONTH_NAMES = listOf("styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec", "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień")
private val MONTH_SHORT = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru")
fun monthShort(t: LocalDateTime): String = MONTH_SHORT[t.monthValue - 1]

/** Nazwa okresu miedzy strzalkami, np. "wczoraj", "21–27.12.2026", "listopad 2026", "lip–wrz 2026", "2025". */
fun rangeText(r: Range, back: Int, today: LocalDate): String {
    if (back == 0) return if (r == Range.YEAR) "ostatnie 12 mies." else "ostatnie ${r.title}"
    val (a, end) = chartDays(r, back, today)
    val b = end.minusDays(1)
    fun two(n: Int) = "%02d".format(n)
    return when (r) {
        Range.DAY -> if (back == 1) "wczoraj" else "${SHORT[a.dayOfWeek.value - 1]} ${a.dayOfMonth}.${two(a.monthValue)}.${a.year}"
        Range.WEEK -> "${a.dayOfMonth}${if (a.month == b.month) "" else ".${two(a.monthValue)}"}–${b.dayOfMonth}.${two(b.monthValue)}.${b.year}"
        Range.MONTH -> "${MONTH_NAMES[a.monthValue - 1]} ${a.year}"
        Range.QUARTER -> "${MONTH_SHORT[a.monthValue - 1]}–${MONTH_SHORT[b.monthValue - 1]} ${a.year}"
        Range.YEAR -> "${a.year}"
    }
}

/** Granice przedzialow w sekundach. Slupki: pelne godziny, dni albo miesiace wedlug zegara tabletu; linia: od 10 minut do doby. */
fun chartEdges(r: Range, bars: Boolean, now: Long, zone: ZoneId, back: Int = 0): List<Long> {
    val t = Instant.ofEpochSecond(now).atZone(zone)
    val today = t.toLocalDate()
    fun at(d: LocalDate) = d.atStartOfDay(zone).toEpochSecond()
    if (bars && r == Range.YEAR) {
        val first = if (back == 0) today.withDayOfMonth(1).minusMonths(11) else chartDays(r, back, today).first
        return (0L..12L).map { at(first.plusMonths(it)) }
    }
    if (bars && r != Range.DAY || !bars && r == Range.YEAR) {
        val n = when (r) { Range.WEEK -> 7L; Range.MONTH -> 30L; Range.QUARTER -> 90L; else -> 365L }
        val (a, b) = if (back == 0) today.minusDays(n - 1) to today.plusDays(1) else chartDays(r, back, today)
        return (0..ChronoUnit.DAYS.between(a, b)).map { at(a.plusDays(it)) }
    }
    val step = if (bars) 3600L else when (r) { Range.DAY -> 600L; Range.WEEK -> 3600L; Range.MONTH -> 4 * 3600L; else -> 12 * 3600L }
    if (back > 0) {
        val (a, b) = chartDays(r, back, today).let { at(it.first) to at(it.second) }
        return (a until b step step).toList() + b
    }
    val end = if (bars) t.truncatedTo(ChronoUnit.HOURS).toEpochSecond() + step else (now / step + 1) * step
    val n = when (r) { Range.DAY -> 24; Range.WEEK -> 168; Range.MONTH -> 720; else -> 2160 } * 3600L / step
    return (-n..0).map { end + it * step }
}

/** Numer przedzialu, w ktorym lezy chwila; -1 = poza wykresem. */
private fun slotOf(edges: List<Long>, at: Long): Int = edges.binarySearch(at).let { if (it >= 0) it else -it - 2 }.takeIf { it in 0 until edges.size - 1 } ?: -1

/**
 * Zuzycie w przedzialach, dzielone tak samo jak w aplikacji Supla, zeby liczby byly takie same: przyrost trafia do przedzialu pozniejszego zapisu,
 * a dluzsza przerwa jest dzielona rowno na zapisy co 10 minut. Cofniecie licznika (zerowanie) jest pomijane. null = brak zapisow.
 */
fun usePerSlot(samples: List<Sample>, edges: List<Long>): List<Double?> {
    val out = arrayOfNulls<Double>(edges.size - 1)
    val list = samples.filter { it.value != null }
    for ((a, b) in list.zipWithNext()) {
        val d = b.value!! - a.value!!
        val gap = b.at - a.at
        if (gap <= 0 || d < 0) continue
        val n = if (gap > 2 * LOG_STEP) Math.round(gap.toDouble() / LOG_STEP).toInt() else 1
        for (k in 0 until n) slotOf(edges, b.at - k * LOG_STEP).let { i -> if (i >= 0) out[i] = (out[i] ?: 0.0) + d / n }
    }
    return out.toList()
}
private const val LOG_STEP = 600L                            // SUPLA Cloud zapisuje co 10 minut

/** Zuzycie z samych stanow na granicach: [marks] to ostatni zapis przed kazda granica. Uzywane przy roku, zeby nie pobierac dziesiatek tysiecy zapisow. */
fun usePerMark(marks: List<Sample?>, edges: List<Long>, pick: (Sample) -> Double?): List<Double?> = (0 until edges.size - 1).map { i ->
    val a = marks[i]
    val b = marks[i + 1]
    if (a == null || b == null || b.at < edges[i] || b.at <= a.at) null
    else pick(b)?.let { y -> pick(a)?.let { x -> (y - x).takeIf { it >= 0 } } }
}

/** Srednia w przedzialach. Pojedynczy brak zapisu nie przerywa linii: przyjmuje wartosc pomiedzy sasiadami. */
fun avgPerSlot(samples: List<Sample>, edges: List<Long>, pick: (Sample) -> Double?): List<Double?> {
    val sum = DoubleArray(edges.size - 1)
    val n = IntArray(edges.size - 1)
    for (s in samples) {
        val v = pick(s) ?: continue
        val i = slotOf(edges, s.at)
        if (i >= 0) { sum[i] += v; n[i]++ }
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
fun slotText(from: Long, to: Long, p: Range, bars: Boolean, now: LocalDateTime, zone: ZoneId): String {
    fun at(s: Long) = Instant.ofEpochSecond(s).atZone(zone).toLocalDateTime()
    val a = at(from)
    val day = when (a.toLocalDate()) { now.toLocalDate() -> "dziś"; now.toLocalDate().minusDays(1) -> "wczoraj"; else -> dayShort(a) }
    if (p == Range.YEAR) return if (bars) "${MONTH_NAMES[a.monthValue - 1]} ${a.year}" else "$day"
    return if (!bars) "$day ${hour(a)}" else if (p == Range.DAY) "$day ${hour(a)}–${hour(at(to))}" else day
}
