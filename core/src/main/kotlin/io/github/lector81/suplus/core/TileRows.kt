package io.github.lector81.suplus.core

/** Kafelek do ulozenia: [span] = ile pol zajmuje, [tall] = wysoki, [stack] = maly, dwa takie staja jeden pod drugim obok wysokiego. */
class TileSpec<T>(val item: T, val span: Int = 1, val tall: Boolean = false, val stack: Boolean = false)

/** Miejsce w wierszu: jeden kafelek albo dwa male, jeden pod drugim. */
data class TileCell<T>(val items: List<T>, val span: Int = 1)

/** Uklada kafelki roznej wielkosci w wiersze, zawsze po kolei. Male obok wysokich staja parami, zeby nie bylo dziur. */
fun <T> tileRows(list: List<TileSpec<T>>, columns: Int): List<List<TileCell<T>>> {
    val out = ArrayList<List<TileCell<T>>>()
    var row = ArrayList<TileCell<T>>()
    var used = 0
    var tall = false
    fun end() { if (row.isNotEmpty()) out += row; row = ArrayList(); used = 0; tall = false }
    fun put(c: TileCell<T>) { row += c; used += c.span }
    fun wide(t: TileSpec<T>) = t.span.coerceIn(1, columns)
    var i = 0
    while (i < list.size) {
        val t = list[i]
        if (!t.stack) {
            if (used + wide(t) > columns) end()
            put(TileCell(listOf(t.item), wide(t)))
            tall = tall || t.tall
            i++
        } else {
            val run = list.drop(i).takeWhile { it.stack }.map { it.item }
            val free = columns - used
            val next = list.getOrNull(i + run.size)
            val pairs = tall || run.size < free && next != null && next.tall && (run.size + 1) / 2 + wide(next) <= free
            val now = run.take(if (pairs) 2 * free else free)
            for (c in if (pairs) now.chunked(2) else now.map { listOf(it) }) put(TileCell(c))
            i += now.size
        }
        if (used >= columns) end()
    }
    end()
    return out
}
