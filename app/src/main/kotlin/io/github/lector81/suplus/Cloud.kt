package io.github.lector81.suplus

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.lector81.suplus.core.ChartKey
import io.github.lector81.suplus.core.Range
import io.github.lector81.suplus.core.Sample
import io.github.lector81.suplus.core.Series
import io.github.lector81.suplus.core.avgPerSlot
import io.github.lector81.suplus.core.chartEdges
import io.github.lector81.suplus.core.seriesOf
import io.github.lector81.suplus.core.usePerMark
import io.github.lector81.suplus.core.usePerSlot
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.CloudToken
import io.github.lector81.suplus.core.CounterRef
import io.github.lector81.suplus.core.Log as Entry
import io.github.lector81.suplus.core.Period
import io.github.lector81.suplus.core.Span
import io.github.lector81.suplus.core.spanOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId

/** Zuzycie z historii w SUPLA Cloud. at = kiedy pobrane (zegar tabletu od startu). */
data class Usage(val spans: Map<Period, Span> = emptyMap(), val at: Long = 0, val error: String = "", val loading: Boolean = false)

/** Zapis historii: energia w setnych tysiecznych kWh dla kazdej fazy, pozostale liczniki maja gotowa wartosc. */
internal fun parseLog(func: Int, o: JSONObject): Entry? {
    val at = o.optLong("date_timestamp", 0)
    fun num(key: String): Double? = if (o.isNull(key)) null else o.optDouble(key).takeIf { !it.isNaN() }
    val v = if (func == 310) (1..3).mapNotNull { num("phase${it}_fae") }.ifEmpty { null }?.let { it.sum() / 100_000 } else num(if (func == 530) "value" else "calculated_value")
    return if (at == 0L || v == null) null else Entry(at, v)
}

/** Wykres: granice przedzialow i wartosci. at = kiedy pobrane (zegar tabletu od startu). */
data class ChartData(val edges: List<Long> = emptyList(), val lines: Map<Series, List<Double?>> = emptyMap(), val phases: Map<Int, Map<Series, List<Double?>>> = emptyMap() /* 1..3, gdy licznik ma kilka faz */, val at: Long = 0, val error: String = "")

internal fun parseSample(func: Int, o: JSONObject): Sample? {
    val at = o.optLong("date_timestamp", 0)
    if (at == 0L) return null
    fun num(key: String): Double? = if (o.isNull(key)) null else o.optDouble(key).takeIf { !it.isNaN() }
    return when (func) {
        40, 42, 45 -> Sample(at, num("temperature")?.takeIf { it > -273 && it < 1000 }, num("humidity")?.takeIf { it in 0.0..100.0 })
        520 -> Sample(at, num("avg_value"))
        310 -> parseLog(func, o)?.let { Sample(it.at, it.value, 
            given = (1..3).mapNotNull { n -> num("phase${n}_rae") }.ifEmpty { null }?.let { l -> l.sum() / 100_000 },
            phases = (1..3).map { n -> num("phase${n}_fae")?.div(100_000) to num("phase${n}_rae")?.div(100_000) }) }
        else -> parseLog(func, o)?.let { Sample(it.at, it.value) }
    }
}

/**
 * SUPLA Cloud: zuzycie licznikow i wlasne ikony. Dostep daje serwer, z ktorym panel jest juz polaczony; haslo do konta nie jest potrzebne.
 * Wszystko jest tylko do odczytu. Metody wolac na glownym watku.
 */
class Cloud(private val dir: File, private val scope: CoroutineScope, private val ask: () -> Unit) {
    private val usageState = MutableStateFlow<Map<Int, Usage>>(emptyMap())
    val usage: StateFlow<Map<Int, Usage>> get() = usageState
    private val iconState = MutableStateFlow<Map<Int, List<ImageBitmap>>>(emptyMap())
    val icons: StateFlow<Map<Int, List<ImageBitmap>>> get() = iconState

    private class Access(val token: CloudToken?, val until: Long)
    private val access = MutableStateFlow<Access?>(null)
    private var job: Job? = null
    private var iconJob: Job? = null
    private var iconAt = NEVER
    private val refused = HashSet<Int>()                     // ikony, ktorych Cloud nie oddal
    private val chartState = MutableStateFlow<Map<ChartKey, ChartData>>(emptyMap())
    val charts: StateFlow<Map<ChartKey, ChartData>> get() = chartState
    private var chartJob: Job? = null
    private var chartFor: ChartKey? = null
    /** Wykres, ktory jest teraz na ekranie. */
    var viewed: Pair<CounterRef, ChartKey>? = null
    /** Licznik z otwartego okna: odswiezany od razu. */
    var watched: Int? = null

    fun onToken(t: CloudToken?) {
        scope.launch { access.value = Access(t, SystemClock.elapsedRealtime() + (t?.seconds ?: 0) * 1000L - 30_000) }
    }

    /** Inne konto: nic z poprzedniego nie moze zostac. */
    fun forget() {
        job?.cancel()
        iconJob?.cancel()
        chartJob?.cancel()
        chartState.value = emptyMap()
        access.value = null
        usageState.value = emptyMap()
        iconState.value = emptyMap()
        refused.clear()
        iconAt = NEVER
        dir.deleteRecursively()
    }

    /** Wolane co sekunde, gdy panel jest polaczony. */
    fun tick(channels: List<ChannelView>, periods: Map<Int, Period>, iconIds: Set<Int>) {
        val now = SystemClock.elapsedRealtime()
        if (job?.isActive != true) {
            val refs = channels.mapNotNull { v -> v.meterRef?.takeIf { v.id == watched || (periods[v.id] ?: Period.TOTAL) != Period.TOTAL }?.let { it to (v.id == watched) } }
            val next = refs.sortedByDescending { it.second }.firstOrNull { (r, open) ->
                val u = usageState.value[r.id]
                u == null || now - u.at > if (u.error.isNotEmpty()) RETRY else if (open) OPEN else REFRESH
            }?.first
            if (next != null) job = scope.launch { load(next) }
        }
        val v = viewed
        if (chartJob?.isActive == true && chartFor != v?.second) chartJob?.cancel()     // uzytkownik przeszedl juz dalej
        if (v != null && chartJob?.isActive != true) {
            val old = chartState.value[v.second]
            // zamkniety okres juz sie nie zmieni
            if (old == null || now - old.at > if (old.error.isNotEmpty()) 30_000 else if (v.second.back > 0 || v.second.range == Range.YEAR) 3600_000 else REFRESH) {
                chartFor = v.second
                chartJob = scope.launch { loadChart(v.first, v.second) }
            }
        }
        val missing = iconIds - iconState.value.keys - refused
        if (missing.isNotEmpty() && iconJob?.isActive != true && now - iconAt > (if (iconAt == NEVER) 0 else 30_000)) {
            iconAt = now
            iconJob = scope.launch { loadIcons(missing) }
        }
    }

    private suspend fun load(r: CounterRef) {
        val old = usageState.value[r.id] ?: Usage()
        usageState.value += r.id to old.copy(loading = true)
        val now = System.currentTimeMillis() / 1000
        val result = try {
            val last = logs(r, "order=DESC&limit=1").firstOrNull()
            val spans = Period.entries.filter { it != Period.TOTAL }.associateWith { p ->
                val from = p.start(now, ZoneId.systemDefault())
                spanOf(from, if (last == null) null else logs(r, "order=ASC&limit=1&afterTimestamp=$from").firstOrNull(), last)
            }
            Usage(spans, SystemClock.elapsedRealtime(), if (last == null) "SUPLA Cloud nie ma historii tego licznika." else "")
        } catch (e: IOException) {
            Log.w("Suplus", "historia", e)
            old.copy(at = SystemClock.elapsedRealtime(), error = "Nie udało się pobrać historii z SUPLA Cloud.", loading = false)
        } catch (e: JSONException) {
            old.copy(at = SystemClock.elapsedRealtime(), error = "SUPLA Cloud odpowiedział nieprawidłowo.", loading = false)
        }
        usageState.value += r.id to result
    }

    /** Oddana tylko wtedy, gdy cos oddano: bez fotowoltaiki wykres zostaje zwykly. */
    private fun energy(slots: ((Sample) -> Double?) -> List<Double?>, taken: (Sample) -> Double?, given: (Sample) -> Double?): Map<Series, List<Double?>> {
        val back = slots(given)
        return mapOf(Series.USE to slots(taken)) + if (back.any { (it ?: 0.0) >= 0.005 }) mapOf(Series.GIVEN to back) else emptyMap()
    }

    /** Wszystkie zapisy od [from] do [to], stronami. */
    private suspend fun samples(r: CounterRef, from: Long, to: Long, pages: Int): List<Sample> {
        val all = ArrayList<Sample>()
        var after = from
        for (page in 1..pages) {
            val text = get("/api/3/channels/${r.id}/measurement-logs?order=ASC&limit=$PAGE&afterTimestamp=$after&beforeTimestamp=$to")
            val rows = withContext(Dispatchers.Default) { JSONArray(text).let { a -> (0 until a.length()).mapNotNull { parseSample(r.func, a.getJSONObject(it)) } to a.length() } }
            all += rows.first
            if (rows.second < PAGE || rows.first.isEmpty()) break
            after = rows.first.last().at
        }
        return all
    }

    private suspend fun one(r: CounterRef, query: String): Sample? =
        JSONArray(get("/api/3/channels/${r.id}/measurement-logs?limit=1&$query")).let { a -> if (a.length() == 0) null else parseSample(r.func, a.getJSONObject(0)) }

    /** Ostatni zapis przed kazda granica; przed poczatkiem historii pierwszy zapis w ogole. */
    private suspend fun marks(r: CounterRef, edges: List<Long>): List<Sample?> {
        val list = edges.map { e -> one(r, "order=DESC&beforeTimestamp=$e") }
        val i = list.indexOfLast { it == null }
        if (i < 0 || i == list.size - 1) return list
        return list.toMutableList().also { it[i] = one(r, "order=ASC") }
    }

    private suspend fun loadChart(r: CounterRef, key: ChartKey) {
        val kinds = seriesOf(r.func)
        val bars = kinds[0] == Series.USE
        val now = System.currentTimeMillis() / 1000
        val edges = chartEdges(key.range, bars, now, ZoneId.systemDefault(), key.back)
        val result = try {
            val slots: ((Sample) -> Double?) -> List<Double?>
            if (bars && key.range == Range.YEAR) {
                val m = marks(r, edges)
                slots = { pick -> usePerMark(m, edges, pick) }
            } else {
                // stan licznika sprzed pierwszego slupka
                val all = samples(r, edges.first() - if (bars) 2 * 3600 else 1, edges.last(), if (key.range == Range.YEAR) 12 else 4)
                slots = { pick -> if (bars) usePerSlot(all.map { Sample(it.at, pick(it)) }, edges) else avgPerSlot(all, edges, pick) }
            }
            val lines = withContext(Dispatchers.Default) {
                if (bars) energy(slots, { it.value }, { it.given }) else kinds.associateWith { k -> slots { if (k == Series.HUM) it.hum else it.value } }
            }
            val phases = withContext(Dispatchers.Default) {
                if (!bars) emptyMap() else (1..3).associateWith { n -> energy(slots, { it.phases.getOrNull(n - 1)?.first }, { it.phases.getOrNull(n - 1)?.second }) }.filterValues { l -> l.values.any { v -> v.any { (it ?: 0.0) > 0 } } }
            }
            ChartData(edges, lines, if (phases.size > 1) phases else emptyMap(), SystemClock.elapsedRealtime())
        } catch (e: IOException) {
            Log.w("Suplus", "wykres", e)
            (chartState.value[key] ?: ChartData()).copy(at = SystemClock.elapsedRealtime(), error = "Nie udało się pobrać historii z SUPLA Cloud.")
        } catch (e: JSONException) {
            (chartState.value[key] ?: ChartData()).copy(at = SystemClock.elapsedRealtime(), error = "SUPLA Cloud odpowiedział nieprawidłowo.")
        }
        chartState.value = (chartState.value - key).entries.toList().takeLast(11).associate { it.key to it.value } + (key to result)
    }

    private suspend fun logs(r: CounterRef, query: String): List<Entry> {
        val a = JSONArray(get("/api/3/channels/${r.id}/measurement-logs?$query"))
        return (0 until a.length()).mapNotNull { parseLog(r.func, a.getJSONObject(it)) }
    }

    /** Ikony zostaja na tablecie, zeby byly widoczne takze bez internetu. */
    private suspend fun loadIcons(ids: Set<Int>) {
        val saved = withContext(Dispatchers.IO) { ids.associateWith { id -> dir.listFiles { f -> f.name.startsWith("$id-") }.orEmpty().sortedBy { it.name }.mapNotNull { decode(it.readBytes()) } } }.filterValues { it.isNotEmpty() }
        iconState.value += saved
        val rest = ids - saved.keys
        if (rest.isEmpty()) return
        try {
            for (part in rest.chunked(20)) {
                val a = JSONArray(get("/api/3/user-icons?ids=${part.joinToString(",")}&include=images"))
                val got = withContext(Dispatchers.IO) {
                    (0 until a.length()).map { a.getJSONObject(it) }.associate { o ->
                        val id = o.getInt("id")
                        val raw = o.optJSONArray("images")?.let { l -> (0 until l.length()).map { Base64.decode(l.getString(it), Base64.DEFAULT) } }.orEmpty()
                        dir.mkdirs()
                        id to raw.mapIndexedNotNull { i, b -> decode(b)?.also { File(dir, "$id-$i").writeBytes(b) } }
                    }.filterValues { it.isNotEmpty() }
                }
                iconState.value += got
                refused += part - got.keys
            }
        } catch (e: IOException) {
            Log.w("Suplus", "ikony", e)
        } catch (e: JSONException) {
            Log.w("Suplus", "ikony", e)
        } catch (e: IllegalArgumentException) {              // uszkodzony obrazek
            refused += rest
        }
    }

    private fun decode(b: ByteArray): ImageBitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, size)
        if (size.outWidth !in 1..2048 || size.outHeight !in 1..2048) return null
        return BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
    }

    /** Dostep z serwera SUPLA, wazny przez jakis czas. */
    private suspend fun token(): CloudToken {
        access.value?.takeIf { it.token != null && SystemClock.elapsedRealtime() < it.until }?.let { return it.token!! }
        access.value = null
        ask()
        return withTimeoutOrNull(10_000) { access.first { it != null } }?.token ?: throw IOException("serwer nie dał dostępu do SUPLA Cloud")
    }

    private suspend fun get(path: String): String {
        repeat(2) {
            val t = token()
            val (code, text) = withContext(Dispatchers.IO) { fetch(t, path) }
            if (code == 200) return text
            if (code != 401) throw IOException("kod $code")
            access.value = null                              // dostep wygasl wczesniej: popros o nowy
        }
        throw IOException("kod 401")
    }

    private fun fetch(t: CloudToken, path: String): Pair<Int, String> {
        val c = URL(t.url + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false                // dostep nie moze trafic pod inny adres
            c.setRequestProperty("Authorization", "Bearer ${t.token}")
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "Suplus/" + BuildConfig.VERSION_NAME)
            val code = c.responseCode
            return code to if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val PAGE = 5000
        const val NEVER = -10_000_000L
        const val OPEN = 2 * 60_000L
        const val REFRESH = 10 * 60_000L                     // SUPLA zapisuje licznik co 10 minut
        const val RETRY = 5 * 60_000L
    }
}
