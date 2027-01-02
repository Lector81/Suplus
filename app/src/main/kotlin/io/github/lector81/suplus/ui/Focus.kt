package io.github.lector81.suplus.ui

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

/** Obwodka wybranego elementu przy sterowaniu pilotem lub klawiatura. Przy dotyku nigdy jej nie widac. */
@Composable
fun Modifier.ring(shape: Shape, color: Color = Color.White): Modifier {
    var focused by remember { mutableStateOf(false) }
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused && keys) {
            val out = 3.dp.toPx()                            // tuz poza krawedzia, zeby odciac sie od kolorowej ramki
            translate(-out, -out) {
                drawOutline(shape.createOutline(Size(size.width + 2 * out, size.height + 2 * out), layoutDirection, this), color, style = Stroke(4.dp.toPx()))
            }
        }
    }
}

private val OK = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter)

/** Podczas ukladania pilot nie moze niczego wlaczyc ani otworzyc. */
fun Modifier.inert() = onPreviewKeyEvent { it.key in OK }.focusProperties { canFocus = false }

/**
 * Ustawianie wartosci 0-[last] pilotem: OK zaczyna (obwodka zielona), strzalki zmieniaja co [by], drugie OK wysyla, Wstecz rezygnuje.
 * Bez tego strzalka przeszlaby do sasiedniego elementu albo przypadkiem ruszyla rolete.
 */
@Composable
fun Modifier.adjustable(shape: Shape, enabled: Boolean, vertical: Boolean, value: () -> Int, onMove: (Int?) -> Unit, onSet: (Int) -> Unit, last: Int = 100, by: Int = 5): Modifier {
    var edit by remember { mutableStateOf<Int?>(null) }
    var from by remember { mutableStateOf(0) }               // wartosc sprzed zmiany: value() idzie juz za suwakiem
    val now by rememberUpdatedState(value)
    val move by rememberUpdatedState(onMove)
    val set by rememberUpdatedState(onSet)
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    fun change(v: Int?) { edit = v; move(v) }
    return this
        .onFocusChanged { if (!it.isFocused && edit != null) change(null) }
        .onKeyEvent { e ->
            val at = edit
            val first = e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0
            when {
                !enabled -> false
                e.key in OK -> {
                    if (first && at == null) { from = now(); change(from) } else if (first && at != null) {
                        change(null)
                        if (at != from) set(at)
                    }
                    true
                }

                at == null -> false
                e.key == Key.Back || e.key == Key.Escape -> {
                    if (e.type == KeyEventType.KeyUp) change(null)
                    true
                }

                e.key == Key.DirectionLeft || e.key == Key.DirectionRight || e.key == Key.DirectionUp || e.key == Key.DirectionDown -> {
                    val more = if (vertical) Key.DirectionDown else Key.DirectionRight
                    val less = if (vertical) Key.DirectionUp else Key.DirectionLeft
                    val step = if (e.key == more) by else if (e.key == less) -by else 0
                    if (e.type == KeyEventType.KeyDown && step != 0) change((at + step).coerceIn(0, last))
                    true
                }

                else -> false
            }
        }
        .ring(shape, if (edit != null) C.Green else Color.White)
        .focusProperties { canFocus = enabled && keys }
        .focusable()
}
