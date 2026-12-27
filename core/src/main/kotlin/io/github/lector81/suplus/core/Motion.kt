package io.github.lector81.suplus.core

import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Ruch w obrazie z kamery. Obraz jest dzielony na pola, a z kazdego zostaje tylko srednia jasnosc, porownywana z tlem.
 * Zmiana jasnosci calego obrazu (ekspozycja, chmury) sie nie liczy. level: 0 = mala czulosc, 1 = srednia, 2 = duza.
 */
class Motion(level: Int) {
    private val limit = doubleArrayOf(18.0, 12.0, 8.0)[level.coerceIn(0, 2)]
    private val fields = intArrayOf(20, 12, 7)[level.coerceIn(0, 2)]
    private var back: DoubleArray? = null
    private var frames = 0
    private var hits = 0

    fun reset() {
        back = null
        frames = 0
        hits = 0
    }

    /** true = ktos sie poruszyl. Pierwsze klatki ustalaja tlo, bo kamera dopiero dobiera ekspozycje. */
    fun feed(cells: IntArray): Boolean {
        val b = back ?: return false.also { back = DoubleArray(cells.size) { cells[it].toDouble() } }
        val gain = cells.indices.map { (cells[it] + 10) / (b[it] + 10) }.sorted()[cells.size / 2]
        val moved = cells.indices.count { abs(cells[it] + 10 - (b[it] + 10) * gain) > limit }
        val warm = ++frames > WARM
        val speed = if (warm) 0.1 else 0.5
        for (i in b.indices) b[i] += (cells[i] - b[i]) * speed
        hits = if (warm && moved >= fields) hits + 1 else 0
        return hits >= 2                                     // pojedyncza klatka to za malo
    }

    companion object {
        const val COLS = 16
        const val ROWS = 12
        const val WARM = 12

        /** Srednia jasnosc pol obrazu. y = plaszczyzna jasnosci, stride = bajty w wierszu. */
        fun cells(y: ByteBuffer, width: Int, height: Int, stride: Int): IntArray = IntArray(COLS * ROWS) { n ->
            val col = n % COLS
            val row = n / COLS
            var sum = 0
            var count = 0
            for (py in row * height / ROWS until (row + 1) * height / ROWS step 2) for (px in col * width / COLS until (col + 1) * width / COLS step 2) {
                sum += y.get(py * stride + px).toInt() and 255
                count++
            }
            if (count == 0) 0 else sum / count
        }
    }
}
