package io.github.lector81.suplus.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import io.github.lector81.suplus.Sky
import io.github.lector81.suplus.Weather

/** Gwiazdy: polozenie w ulamkach szyby i promien w dp. */
private val STARS = listOf(Triple(0.10f, 0.16f, 1.2f), Triple(0.24f, 0.31f, 0.9f), Triple(0.38f, 0.12f, 1.1f), Triple(0.17f, 0.56f, 0.9f), Triple(0.62f, 0.33f, 1f), Triple(0.92f, 0.54f, 1.1f), Triple(0.60f, 0.62f, 0.8f))

/** Krople i platki: polozenie w ulamkach szyby. */
private val DROPS = (0 until 32).map { i -> Offset(0.06f + (i % 8) * 0.125f + (i / 8 % 2) * 0.055f, 0.42f + (i / 8) * 0.14f + (i * 5 % 7) * 0.012f) }

/** Widok za oknem wedlug pogody dla wybranego miasta. Bez pogody zwykly sloneczny dzien. Nic sie nie rusza, zeby nie obciazac tabletu. */
internal fun DrawScope.outside(w: Weather?) {
    val sky = w?.sky ?: Sky.CLEAR
    val day = w?.day ?: true
    val fair = sky == Sky.CLEAR || sky == Sky.PARTLY
    val (top, low) = when {
        !day -> if (fair) 0xFF0E1B30 to 0xFF2B4565 else 0xFF151D27 to 0xFF2E3A48
        fair -> 0xFF4A7291 to 0xFF7B9BB0
        sky == Sky.STORM -> 0xFF36434F to 0xFF56656F
        else -> 0xFF5B6D7B to 0xFF82939F
    }
    drawRect(Brush.verticalGradient(listOf(Color(top), Color(low))))
    if (fair) {
        if (day) drawCircle(Color(0xFFD5CB9A), size.height * 0.09f, Offset(size.width * 0.78f, size.height * 0.24f))
        else {
            for ((x, y, r) in STARS) drawCircle(Color.White, r.dp.toPx(), Offset(size.width * x, size.height * y), alpha = 0.7f)
            moon(size.width * 0.78f, size.height * 0.24f, size.height * 0.11f / 17f, Color(0xFFF4E3A1))
        }
    }
    val light = Color(if (day) 0xFFC9D3DA else 0xFF56636F)
    val grey = Color(if (day) 0xFFB2BEC7 else 0xFF465360)
    when (sky) {
        Sky.CLEAR -> Unit
        Sky.PARTLY -> puff(0.10f, 0.34f, 0.30f, light)
        Sky.CLOUDY -> { puff(0.05f, 0.10f, 0.36f, light); puff(0.54f, 0.24f, 0.36f, grey) }
        Sky.FOG -> for ((i, x) in listOf(0.04f, 0.16f, 0.08f, 0.20f).withIndex()) {
            val y = size.height * (0.44f + 0.11f * i)
            drawLine(Color(if (day) 0xFFE3EAEE else 0xFF8794A0), Offset(size.width * x, y), Offset(size.width * (x + 0.74f), y), size.height * 0.055f, StrokeCap.Round, alpha = 0.5f)
        }
        Sky.RAIN -> { puff(0.05f, 0.06f, 0.36f, grey); puff(0.54f, 0.10f, 0.36f, grey); rain() }
        Sky.SNOW -> { puff(0.54f, 0.06f, 0.36f, light); puff(0.05f, 0.10f, 0.36f, light) }
        Sky.STORM -> {
            val dark = Color(if (day) 0xFF7F8D98 else 0xFF3E4A56)
            puff(0.05f, 0.06f, 0.36f, dark)
            puff(0.54f, 0.08f, 0.38f, dark)
            rain()
            val u = size.height / 100f
            val x = size.width * 0.70f
            drawPath(Path().apply { moveTo(x + 4 * u, 38 * u); lineTo(x - 9 * u, 58 * u); lineTo(x, 58 * u); lineTo(x - 5 * u, 76 * u); lineTo(x + 14 * u, 51 * u); lineTo(x + 4 * u, 51 * u); lineTo(x + 11 * u, 38 * u); close() }, C.Yellow)
        }
    }
    val hill = size.height * 0.80f
    val (near, far) = if (sky == Sky.SNOW) (if (day) 0xFFE0E8ED to 0xFFCBD6DE else 0xFF8495A5 to 0xFF718292) else if (day) 0xFF3E6B4F to 0xFF335A43 else 0xFF1D3A33 to 0xFF17302B
    drawOval(Color(near), Offset(-size.width * 0.2f, hill), Size(size.width * 0.9f, size.height * 0.6f))
    drawOval(Color(far), Offset(size.width * 0.35f, hill + size.height * 0.03f), Size(size.width, size.height * 0.6f))
    if (sky == Sky.SNOW) for ((i, p) in DROPS.withIndex()) drawCircle(Color.White, (if (i % 2 == 0) 1.6f else 2.2f).dp.toPx(), Offset(size.width * p.x, size.height * p.y))
}

private fun DrawScope.rain() {
    for (p in DROPS) {
        val x = size.width * p.x
        val y = size.height * p.y
        drawLine(Color(0xFFBFE0F5), Offset(x, y), Offset(x - 3.dp.toPx(), y + 9.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round, alpha = 0.8f)
    }
}

/** Chmura: lewy gorny rog i szerokosc w ulamkach szyby. */
private fun DrawScope.puff(x: Float, y: Float, w: Float, color: Color) {
    val k = size.width * w / 64f
    translate(size.width * x, size.height * y) { scale(k, k, Offset.Zero) { cloud(color) } }
}
