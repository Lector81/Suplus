package io.github.lector81.suplus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.GateLook

/** Wlasne rysunki bram i drzwi w trzech polozeniach: zamkniete, w polowie, otwarte. */
internal object GateIcons {
    private const val W = 64f
    private const val H = 40f
    private val made = HashMap<Pair<GateLook?, Int>, ImageVector>()

    /** look = null: drzwi. Nieznane polozenie i brak lacznosci wygladaja jak zamkniete, rozni je kolor. */
    fun of(look: GateLook?, gate: Gate): ImageVector {
        val step = if (gate == Gate.OPEN) 2 else if (gate == Gate.PARTIAL) 1 else 0
        return made.getOrPut(look to step) { if (look == null) image(40f, door(step)) else image(if (look == GateLook.WICKET) 40f else W, when (look) { GateLook.GARAGE -> garage(step); GateLook.SLIDING -> sliding(step); GateLook.WING -> wings(step); GateLook.BARRIER -> barrier(step); GateLook.WICKET -> wicket(step) }) }
    }

    private fun image(w: Float, path: String): ImageVector =
        ImageVector.Builder("Brama", (24 * w / H).dp, 24.dp, w, H).addPath(addPathNodes(path), PathFillType.NonZero, fill = SolidColor(Color.White)).build()

    /** Prostokat przyciety do rysunku: przesunieta brama wychodzi poza prawy slupek. */
    private fun rect(x: Float, y: Float, w: Float, h: Float): String {
        val right = minOf(x + w, W)
        return if (right - x < 1f) "" else "M$x ${y}H${right}V${y + h}H${x}Z"
    }

    private const val POSTS = "M4 6H9V38H4ZM55 6H60V38H55Z"

    private fun garage(step: Int): String {
        val slats = if (step == 0) listOf(20f, 25f, 30f, 35f) else if (step == 1) listOf(20f, 25f) else listOf(20f)
        return "M8 38V14L32 3L56 14V38H50V18H14V38Z" + slats.joinToString("") { rect(16f, it, 32f, if (step == 2) 2f else 3f) }
    }

    private fun sliding(step: Int): String {
        val x = 11f + listOf(0f, 20f, 38f)[step]
        return POSTS + "M4 36.5H60V38H4Z" + rect(x, 12f, 42f, 3f) + rect(x, 31f, 42f, 3f) + (0..6).joinToString("") { rect(x + it * 6.5f, 12f, 3f, 22f) }
    }

    /** Skrzydla otwieraja sie do srodka: im bardziej otwarte, tym wezsze. */
    private fun wings(step: Int): String {
        val w = listOf(19.5f, 12f, 5f)[step]
        val k = listOf(0f, 4f, 6f)[step]
        val bars = 4 - step
        val out = StringBuilder(POSTS)
        for (right in listOf(false, true)) {
            fun x(t: Float) = if (right) 53f - w * t else 11f + w * t
            fun top(t: Float) = 12f + k * t
            fun low(t: Float) = 34f - k * t
            val b = if (w > 8) 1.3f else 1f
            // obie poprzeczki i sztachety kreslone w te sama strone, zeby na zlaczeniach nie powstaly dziury
            fun quad(x0: Float, a0: Float, b0: Float, x1: Float, a1: Float, b1: Float) = if (x0 < x1) "M$x0 ${a0}L$x1 ${a1}L$x1 ${b1}L$x0 ${b0}Z" else "M$x1 ${a1}L$x0 ${a0}L$x0 ${b0}L$x1 ${b1}Z"
            out.append(quad(x(0f), top(0f), top(0f) + 3, x(1f), top(1f), top(1f) + 3)).append(quad(x(0f), low(0f) - 3, low(0f), x(1f), low(1f) - 3, low(1f)))
            for (i in 0 until bars) {
                val t = i / (bars - 1f)
                out.append(quad(x(t) - b, top(t), low(t), x(t) + b, top(t), low(t)))
            }
        }
        return out.toString()
    }

    /** Ramie szlabanu z jasnymi i ciemnymi polami, obrocone wokol slupka. */
    private fun barrier(step: Int): String {
        val a = Math.toRadians(listOf(0.0, 38.0, 78.0)[step])
        val cos = Math.cos(a).toFloat()
        val sin = Math.sin(a).toFloat()
        val long = if (step == 2) 28f else 46f
        val k = if (step == 1) 0.9f else 1f                       // uniesione ramie ma zmiescic sie w rysunku
        fun p(u: Float, v: Float) = "${14f + (u * cos + v * sin) * k} ${30f + (-u * sin + v * cos) * k}"
        fun bar(u0: Float, u1: Float, v0: Float, v1: Float) = "M${p(u0, v0)}L${p(u1, v0)}L${p(u1, v1)}L${p(u0, v1)}Z"
        val out = StringBuilder("M8 25H16V38H8ZM5 36H19V38.5H5Z")
        out.append(bar(0f, long, -3f, -1.6f)).append(bar(0f, long, 1.6f, 3f)).append(bar(long - 1.4f, long, -3f, 3f))
        var u = 6f
        while (u + 5 < long) { out.append(bar(u, u + 5, -3f, 3f)); u += 11f }
        return out.toString()
    }

    /** Furtka: jedno skrzydlo ze sztachetami miedzy slupkami, zawias po lewej. */
    private fun wicket(step: Int): String {
        val w = listOf(18f, 12f, 6f)[step]
        val k = listOf(0f, 3f, 5f)[step]
        val bars = 4 - step
        val b = if (step == 2) 1f else 1.3f
        fun x(t: Float) = 11f + w * t
        fun quad(x0: Float, a0: Float, b0: Float, x1: Float, a1: Float, b1: Float) = "M$x0 ${a0}L$x1 ${a1}L$x1 ${b1}L$x0 ${b0}Z"
        val out = StringBuilder("M4 6H9V38H4ZM31 6H36V38H31Z")
        out.append(quad(x(0f), 12f, 15f, x(1f), 12f + k, 15f + k)).append(quad(x(0f), 31f, 34f, x(1f), 31f - k, 34f - k))
        for (i in 0 until bars) (i / (bars - 1f)).let { t -> out.append(quad(x(t) - b, 12f + k * t, 34f - k * t, x(t) + b, 12f + k * t, 34f - k * t)) }
        return out.toString()
    }

    private fun door(step: Int): String {
        val frame = "M8 3H32V38H29V6H11V38H8ZM4 36H36V38H4Z"
        return frame + when (step) {
            0 -> "M13 8H27V36H13ZM23 21V24H25V21Z"                  // klamka jest dziura: przeciwny kierunek kreslenia
            1 -> "M11 6L22 9V38L11 36Z"
            else -> "M11 6L16 9V39L11 36Z"
        }
    }
}
