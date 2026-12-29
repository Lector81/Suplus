package io.github.lector81.suplus.core

import kotlin.math.log10
import kotlin.math.sqrt

/** Co slyszy mikrofon podczas nasluchu. DEAD = same zera: mikrofon jest zajety, wyciszony albo go nie ma. */
enum class Hearing(val title: String) { OFF("Wstrzymany"), DEAD("Nie daje dźwięku"), SILENT("Cisza"), QUIET("Za cicho"), GOOD("Słyszy głos") }

/** Sila dzwieku w decybelach wzgledem najglosniejszego mozliwego; -100 = zupelna cisza. */
fun loudness(samples: ShortArray, n: Int): Double {
    if (n <= 0) return -100.0
    val rms = sqrt((0 until n).sumOf { samples[it].toDouble() * samples[it] } / n) / 32768
    return if (rms <= 0) -100.0 else (20 * log10(rms)).coerceIn(-100.0, 0.0)
}

/** Wzmocnienie z ustawien: 0, 1, 2 = razy 1, 2, 4. Za glosne probki sa obcinane, a nie zawijane. */
fun amplify(samples: ShortArray, n: Int, gain: Int) {
    if (gain > 0) for (i in 0 until n) samples[i] = (samples[i].toInt() shl gain.coerceAtMost(2)).coerceIn(-32768, 32767).toShort()
}

/** Podglad mikrofonu: pasek opada powoli, zeby dalo sie go odczytac. Zawolania „OK Supla” liczone od otwarcia strony. */
data class Mic(val db: Double = -100.0, val hearing: Hearing = Hearing.OFF, val zeros: Int = 0, val heard: Int = 0, val heardAt: Long = 0) {
    /** Dlugosc paska 0..1. */
    val bar: Float get() = part(db)

    fun next(now: Double): Mic {
        val z = if (now <= -100) zeros + 1 else 0
        val top = maxOf(now, db - 3)
        return copy(db = top, zeros = z, hearing = if (z >= DEAD_AFTER) Hearing.DEAD else if (top >= GOOD) Hearing.GOOD else if (top >= VOICE) Hearing.QUIET else Hearing.SILENT)
    }

    companion object {
        const val GOOD = -40.0
        const val VOICE = -52.0
        private const val DEAD_AFTER = 30                    // 3 sekundy
        fun part(db: Double): Float = ((db + 70) / 60).coerceIn(0.0, 1.0).toFloat()
    }
}
