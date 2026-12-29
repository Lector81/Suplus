package io.github.lector81.suplus.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Event
import io.github.lector81.suplus.core.Gate
import io.github.lector81.suplus.core.Kind

/** Kanaly, ktore maja pokazywac wlasna ikone z SUPLA Cloud, i ich obrazki. */
internal val LocalOwnIcons = staticCompositionLocalOf<Map<Int, List<ImageBitmap>>> { emptyMap() }

/** Kanaly z ikona z bazy Suplus: nazwa z [ROOM_ICONS]. */
internal val LocalTileIcons = staticCompositionLocalOf<Map<Int, String>> { emptyMap() }

internal fun ownIcons(ui: UiState): Map<Int, List<ImageBitmap>> =
    if (ui.settings.cloudIcons.isEmpty()) emptyMap()
    else ui.channels.filter { it.id in ui.settings.cloudIcons }.mapNotNull { v -> ui.icons[v.userIcon]?.takeIf { it.isNotEmpty() }?.let { v.id to it } }.toMap()

/** Ktory obrazek pasuje do stanu. Kolejnosc jest taka jak w SUPLA Cloud. */
internal fun imageOf(v: ChannelView, list: List<ImageBitmap>): ImageBitmap? {
    val n = when {
        v.kind == Kind.GATE -> if (v.gate == Gate.PARTIAL) 2 else if (v.gate == Gate.OPEN) 0 else 1
        v.func == 200 || v.func == 205 -> (if ((v.light?.white ?: 0) > 0) 1 else 0) + if ((v.light?.glow ?: 0) > 0) 2 else 0
        v.func == 45 -> 1                                    // pierwszy obrazek jest dla wilgotnosci
        v.kind == Kind.LOCK -> if (v.gate == Gate.CLOSED) 1 else 0
        v.kind == Kind.VALVE || v.kind == Kind.SHUTTER || v.look != null || isOpening(v.func) -> if (v.event == Event.OFF) 1 else 0
        else -> if (v.event == Event.ON) 1 else 0
    }
    return list.getOrNull(n) ?: list.firstOrNull()
}

private fun isOpening(func: Int) = func in setOf(50, 60, 70, 100, 120, 125, 230)
