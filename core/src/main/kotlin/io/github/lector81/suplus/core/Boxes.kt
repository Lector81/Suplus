package io.github.lector81.suplus.core

import kotlin.math.ceil

/** Co moze stac w boksie: kanal, scena, grupa albo wlasny kafelek Suplusa (na razie tylko cisza). */
enum class ItemKind(val mark: Char) { CHANNEL('c'), SCENE('s'), GROUP('g'), OWN('l') }

/** Kafelek ciszy. */
val QUIET_ITEM = BoxItem(ItemKind.OWN, 1)

data class BoxItem(val kind: ItemKind, val id: Int) {
    override fun toString() = "${kind.mark}$id"

    companion object {
        fun parse(s: String): BoxItem? = ItemKind.entries.firstOrNull { it.mark == s.firstOrNull() }?.let { k -> s.drop(1).toIntOrNull()?.let { BoxItem(k, it) } }
    }
}

/** Czy przyciski calego boksu pytaja. Wybor dotyczy jednego rodzaju: gdy w boksie ze swiatlami znajda sie bramy, znow obowiazuja zwykle zasady. */
data class ManyAsk(val kind: Many, val ask: Boolean)

/** Rozmiar kafelka wybrany dla jednego kanalu; brak = jak w boksie. */
enum class TileSize(val mark: Char) { SMALL('m'), BIG('d'), WIDE('s') }

/** Boks na ekranie glownym. Polozenie i wielkosc w polach siatki: 4 kolumny, wiersze bez ograniczenia. */
data class HomeBox(
    val id: Int, val title: String, val x: Int, val y: Int, val w: Int, val h: Int, val items: List<BoxItem> = emptyList(),
    val big: Boolean? = null,                                // kafelki swiatel, wlacznikow i zaworow: duze, male albo (null) jak w ustawieniach
    val window: Boolean? = null,                             // rolety: okno, pasek albo (null) jak w ustawieniach
    val many: Boolean? = null,                               // przyciski dla calego boksu; null = tylko tam, gdzie do 0.6.4 bylo "Zamknij wszystkie"
    val manyAsk: ManyAsk? = null,                            // null = pytanie wedlug zwyklych zasad
    val sizes: Map<BoxItem, TileSize> = emptyMap(),          // rozmiar pojedynczych swiatel, wlacznikow i zaworow
    val spots: Map<BoxItem, Spot> = emptyMap(),              // miejsca kafelkow ulozonych recznie; puste = boks uklada sie sam
) {
    /** Kafelek wysoki; null = jak w boksie. W boksie ulozonym recznie decyduje miejsce kafelka. */
    fun sizeAt(item: BoxItem): TileSize? = spots[item]?.let { if (it.h < 2) TileSize.SMALL else if (it.w > 1) TileSize.WIDE else TileSize.BIG } ?: sizes[item]
    fun asks(m: Many): Boolean? = manyAsk?.takeIf { it.kind == m }?.ask
    val right get() = x + w
    val bottom get() = y + h
    fun hits(o: HomeBox) = id != o.id && x < o.right && o.x < right && y < o.bottom && o.y < bottom
}

/** Uklad boksow. Kazda zmiana oddaje uklad bez nakladania sie i bez calkiem pustych wierszy. */
object Boxes {
    const val COLUMNS = 4
    const val MIN_H = 2
    const val MAX_H = 24
    const val NEW_H = 3

    fun rows(all: List<HomeBox>): Int = all.maxOfOrNull { it.bottom } ?: 0

    private fun fit(b: HomeBox): HomeBox {
        val w = b.w.coerceIn(1, COLUMNS)
        return b.copy(w = w, h = b.h.coerceIn(MIN_H, MAX_H), x = b.x.coerceIn(0, COLUMNS - w), y = b.y.coerceAtLeast(0))
    }

    private fun clean(all: List<HomeBox>) = all.none { a -> all.any { a.hits(it) } } && all.all { it.x >= 0 && it.y >= 0 && it.right <= COLUMNS }

    /** Wstawia boks w nowe miejsce albo z nowa wielkoscia. Zajete miejsce: zamiana z sasiadem, a gdy sie nie da, reszta schodzi w dol. */
    fun put(all: List<HomeBox>, box: HomeBox): List<HomeBox> {
        val b = fit(box)
        val old = all.firstOrNull { it.id == b.id }
        val rest = all.filter { it.id != b.id }
        val hit = rest.filter { it.hits(b) }
        if (hit.isEmpty()) return tidy(rest + b)
        if (old != null && hit.size == 1 && old.w == b.w && old.h == b.h) {
            val o = hit[0]
            val other = rest - o
            val dx = b.x - old.x
            val dy = b.y - old.y
            val ways = listOfNotNull(
                (o.copy(x = old.x, y = old.y) to b.copy(x = o.x, y = o.y)).takeIf { o.w == b.w && o.h == b.h },
                (o.copy(y = old.y) to b.copy(y = old.y + o.h)).takeIf { dy > 0 },
                (o.copy(y = o.y + b.h) to b.copy(y = o.y)).takeIf { dy < 0 },
                (o.copy(x = old.x) to b.copy(x = old.x + o.w)).takeIf { dx > 0 },
                (o.copy(x = o.x + b.w) to b.copy(x = o.x)).takeIf { dx < 0 },
                o.copy(x = old.x.coerceAtMost(COLUMNS - o.w), y = old.y) to b,
            )
            for ((p, q) in ways) (other + p + q).let { if (clean(it)) return tidy(it) }
        }
        val placed = mutableListOf(b)
        for (r in rest.sortedWith(compareBy({ it.y }, { it.x }))) {
            var c = r
            while (true) c = c.copy(y = placed.filter { it.hits(c) }.maxOfOrNull { it.bottom } ?: break)
            placed += c
        }
        return tidy(placed)
    }

    /** Usuwa wiersze, w ktorych nic nie ma. Kolejnosc listy jest stala, zeby zapis nie zalezal od historii zmian. */
    fun tidy(all: List<HomeBox>): List<HomeBox> {
        val used = BooleanArray(rows(all)).also { u -> for (b in all) for (y in b.y until b.bottom) u[y] = true }
        return all.map { b -> b.copy(y = b.y - (0 until b.y).count { !used[it] }) }.sortedWith(compareBy({ it.y }, { it.x }, { it.id }))
    }

    fun nextId(all: List<HomeBox>) = (all.maxOfOrNull { it.id } ?: 0) + 1

    /** Nowy boks w cwiartce szerokosci, w wolnym miejscu przy wskazanym polu. */
    fun add(all: List<HomeBox>, x: Int, y: Int, title: String): List<HomeBox> {
        val id = nextId(all)
        fun free(at: Int) = all.none { it.hits(HomeBox(id, "", x, at, 1, 1)) }
        var top = y.coerceIn(0, rows(all))
        while (top > 0 && free(top - 1)) top--
        return put(all, HomeBox(id, clip(title), x, top, 1, NEW_H))
    }

    fun remove(all: List<HomeBox>, id: Int) = tidy(all.filter { it.id != id })

    private fun edit(all: List<HomeBox>, id: Int, f: (HomeBox) -> HomeBox) = all.map { if (it.id == id) f(it) else it }
    fun rename(all: List<HomeBox>, id: Int, title: String) = edit(all, id) { it.copy(title = clip(title)) }
    fun items(all: List<HomeBox>, id: Int, items: List<BoxItem>) = edit(all, id) { b -> b.copy(items = items.distinct(), sizes = b.sizes.filterKeys { it in items }, spots = b.spots.filterKeys { it in items }) }
    fun size(all: List<HomeBox>, id: Int, item: BoxItem, size: TileSize?) = edit(all, id) { it.copy(sizes = if (size == null) it.sizes - item else it.sizes + (item to size)) }

    fun has(all: List<HomeBox>, item: BoxItem) = all.any { item in it.items }
    fun take(all: List<HomeBox>, item: BoxItem) = all.map { it.copy(items = it.items - item, sizes = it.sizes - item, spots = it.spots - item) }

    /** Dopisuje pozycje do boksu o tej nazwie, a gdy go nie ma, do nowego na dole. */
    fun give(all: List<HomeBox>, item: BoxItem, title: String): List<HomeBox> {
        val to = all.firstOrNull { it.title.equals(title, ignoreCase = true) }
        return if (to != null) items(all, to.id, to.items + item)
        else all + HomeBox(nextId(all), clip(title), 0, rows(all), 2, NEW_H, listOf(item))
    }

    fun clip(title: String) = title.replace(Regex("[|\\n\\r\\t]"), " ").trim().take(40)

    // ---- zapis ----
    fun write(all: List<HomeBox>): String = all.joinToString("\n") { b -> listOf(b.id, b.x, b.y, b.w, b.h, b.title, b.items.joinToString(","), (when (b.big) { null -> ""; true -> "d"; false -> "m" } + b.sizes.entries.joinToString("") { (i, s) -> ";$i${s.mark}" } + b.spots.entries.joinToString("") { (i, s) -> ";$i@${s.x}.${s.y}.${s.w}.${s.h}" }), when (b.window) { null -> ""; true -> "o"; false -> "p" } + when (b.many) { null -> ""; true -> "g"; false -> "n" } + (b.manyAsk?.let { (if (it.ask) "t" else "x") + it.kind.ordinal } ?: "")).joinToString("|") }

    fun read(text: String): List<HomeBox> {
        val list = text.split('\n').mapNotNull { row ->
            val p = row.split('|')
            val n = p.take(5).mapNotNull { it.toIntOrNull() }
            if (p.size !in 7..9 || n.size != 5) null
            else fit(HomeBox(n[0], p[5], n[1], n[2], n[3], n[4], p[6].split(',').mapNotNull { BoxItem.parse(it) }.distinct(), when (p.getOrNull(7)?.substringBefore(';')) { "d" -> true; "m" -> false; else -> null }, p.getOrElse(8) { "" }.let { if ('o' in it) true else if ('p' in it) false else null }, p.getOrElse(8) { "" }.let { if ('g' in it) true else if ('n' in it) false else null }, p.getOrElse(8) { "" }.let { t -> Regex("([tx])(\\d)").find(t)?.let { r -> Many.entries.getOrNull(r.groupValues[2].toInt())?.let { ManyAsk(it, r.groupValues[1] == "t") } } }, sizesOf(p.getOrElse(7) { "" }), spotsOf(p.getOrElse(7) { "" })))
        }.distinctBy { it.id }
        return if (clean(list)) list else list.fold(emptyList(), ::put)      // uszkodzony zapis: ulozenie od nowa
    }

    /** Rozmiary stoja za srednikiem przy znaku duzych kafelkow. Suplus 0.8.0 pomija wtedy to pole, a boks i tak wczyta. */
    private fun sizesOf(t: String): Map<BoxItem, TileSize> = t.split(';').drop(1).mapNotNull { r ->
        val size = TileSize.entries.firstOrNull { it.mark == r.lastOrNull() } ?: return@mapNotNull null
        BoxItem.parse(r.dropLast(1))?.let { it to size }
    }.toMap()

    /** Miejsca kafelkow. Starszy Suplus pomija te wpisy, bo nie koncza sie litera rozmiaru. */
    private fun spotsOf(t: String): Map<BoxItem, Spot> = t.split(';').drop(1).mapNotNull { r ->
        val n = r.substringAfter('@', "").split('.').mapNotNull { it.toIntOrNull() }
        if (n.size != 4 || n[0] !in 0 until COLUMNS || n[1] !in 0..Spots.MAX_ROWS * 4 || n[2] !in 1..COLUMNS - n[0] || n[3] !in 1..Spots.MAX_ROWS) return@mapNotNull null
        BoxItem.parse(r.substringBefore('@'))?.let { it to Spot(n[0], n[1], n[2], n[3]) }
    }.toMap()

    /** Uklady wielu kart w jednym tekscie. */
    fun writeAll(pages: Map<String, List<HomeBox>>): String = pages.entries.joinToString("\u000c") { (k, l) -> "$k\n${write(l)}" }
    fun readAll(text: String): Map<String, List<HomeBox>> = text.split('\u000c').filter { it.isNotBlank() }.associate { it.substringBefore('\n') to read(it.substringAfter('\n', "")) }

    // ---- uklad domyslny ----
    /** Boks do ulozenia: szerokosc jako czesc ekranu i potrzebna wysokosc w wierszach. */
    class Need(val id: Int, val title: String, val share: Float, val h: Int, val items: List<BoxItem>)

    fun pack(needs: List<Need>): List<HomeBox> {
        val lines = ArrayList<List<Need>>()
        var line = ArrayList<Need>()
        for (n in needs) {
            if (line.isNotEmpty() && line.sumOf { it.share.toDouble() } + n.share > 1.001) { lines += line; line = ArrayList() }
            line += n
        }
        if (line.isNotEmpty()) lines += line
        val out = ArrayList<HomeBox>()
        var y = 0
        for (l in lines) {
            val h = l.maxOf { it.h }.coerceIn(MIN_H, MAX_H)
            var x = 0
            for ((n, w) in l.zip(widths(l.map { it.share }))) { out += HomeBox(n.id, n.title, x, y, w, h, n.items); x += w }
            y += h
        }
        return out
    }

    /** Dzieli 4 kolumny proporcjonalnie, kazdemu co najmniej jedna. */
    private fun widths(shares: List<Float>): List<Int> {
        val sum = shares.sum()
        val exact = shares.map { it / sum * COLUMNS }
        val w = exact.map { it.toInt().coerceAtLeast(1) }.toMutableList()
        while (w.sum() < COLUMNS) w.indices.maxByOrNull { exact[it] - w[it] }!!.let { w[it]++ }
        return w
    }

    /** Ile wierszy siatki zajmie tresc o tej wysokosci. */
    fun rowsFor(content: Int): Int = ceil((content + CHROME) / PITCH.toFloat()).toInt().coerceIn(MIN_H, MAX_H)
    /** Wiersz siatki z odstepem oraz to, czego w boksie nie zajmuje tresc: marginesy, tytul i odstep miedzy boksami. */
    const val PITCH = 80
    const val CHROME = 90
}

// ---------------- Lewy pasek ----------------
/** Kolejnosc zakladek ustawiona przez uzytkownika. Nowe zakladki dochodza na koncu. */
fun <I> sideOrdered(all: List<I>, order: List<String>, key: (I) -> String): List<I> {
    if (order.isEmpty()) return all
    val at = order.withIndex().associate { (i, k) -> k to i }
    return all.sortedBy { at[key(it)] ?: Int.MAX_VALUE }
}

private val ROOM_WORDS = listOf(
    "wc" to "toilet", "toalet" to "toilet", "ubikacj" to "toilet", "prysznic" to "shower", "lazienk" to "bath", "kapiel" to "bath", "pralni" to "soap", "suszarni" to "shirt",
    "garderob" to "shirt", "szaf" to "shirt", "kuchni" to "utensils", "jadalni" to "utensils", "spizar" to "box", "sypialn" to "bed", "goscinn" to "bed", "dzieci" to "baby", "dziec" to "baby",
    "salon" to "couch", "pokoj dzienny" to "couch", "garaz" to "warehouse", "wiata" to "car", "podjazd" to "car", "parking" to "car", "ogrod" to "tree", "dzialk" to "tree", "szklarni" to "seedling",
    "trawnik" to "seedling", "taras" to "beach", "balkon" to "beach", "basen" to "swim", "sauna" to "hot", "schod" to "stairs", "klatk" to "stairs", "pietr" to "stairs", "parter" to "house", "strych" to "house",
    "poddasz" to "house", "piwnic" to "box", "magazyn" to "box", "sklad" to "box", "komork" to "box", "kotlown" to "fire", "piec" to "fire", "komin" to "fire", "wejsci" to "door", "przedpok" to "door",
    "wiatrolap" to "door", "korytarz" to "door", "hol" to "door", "hall" to "door", "biur" to "computer", "gabinet" to "computer", "bibliot" to "book", "nauk" to "book", "silowni" to "dumbbell",
    "warsztat" to "tools", "techniczn" to "tools", "kino" to "film", "tv" to "tv", "telewiz" to "tv", "gier" to "gamepad", "gracz" to "gamepad", "muzy" to "music", "bar" to "wine", "winni" to "wine", "kawiarn" to "mug",
    "pies" to "paw", "psa" to "paw", "stajni" to "paw", "obor" to "tractor", "stodol" to "tractor", "kurnik" to "tractor", "hala" to "industry", "zewnatrz" to "tree", "solar" to "solar", "fotowolt" to "solar",
    "brama" to "warehouse", "furtk" to "door", "alarm" to "shield", "kamer" to "camera", "chlodni" to "snow", "mieszkani" to "building", "dom" to "house", "pokoj" to "bed",
)

/** Ikona pomieszczenia dobrana po nazwie. Krotkie slowa musza zaczynac wyraz, zeby "bar" nie trafil w "barwy". */
fun roomIcon(name: String): String {
    val text = plain(name)
    val words = text.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    return ROOM_WORDS.firstOrNull { (w, _) -> if (' ' in w) w in text else if (w.length <= 4) words.any { it == w || w.length == 4 && it.startsWith(w) || w == "hol" && it == "holu" } else words.any { it.startsWith(w) } }?.second ?: "location"
}
