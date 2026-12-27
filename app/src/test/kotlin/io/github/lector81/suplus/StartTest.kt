package io.github.lector81.suplus

import android.Manifest
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uruchamia cala aplikacje (bez konta, wiec bez sieci) i sprawdza przygaszanie ekranu. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class StartTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val brightness get() = rule.activity.window.attributes.screenBrightness

    private fun touch(x: Float, y: Float) = rule.runOnUiThread {
        val t = SystemClock.uptimeMillis()
        for ((i, a) in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).withIndex()) {
            val e = MotionEvent.obtain(t, t + i * 50, a, x, y, 0)
            rule.activity.dispatchTouchEvent(e)
            e.recycle()
        }
    }

    @Test
    fun startIPrzygaszanie() {
        rule.onNodeWithText("Połącz").assertIsDisplayed()                         // pierwsze uruchomienie: formularz konta
        val store = (rule.activity.application as SuplusApp).panel.store
        rule.runOnUiThread { store.update { it.copy(setupDone = true, dimSec = 15, dimLevel = 10, checkUpdates = false) } }
        rule.waitForIdle()
        rule.onNodeWithText("Dom").assertIsDisplayed()
        assertTrue(brightness < 0)                                               // jasnosc jak w tablecie

        rule.mainClock.advanceTimeBy(14_000)
        rule.waitForIdle()
        assertTrue("za wczesnie", brightness < 0)
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(0.1f, brightness, 0.001f)

        touch(48f, 44f)                                                          // logo = ustawienia: pierwszy dotyk tylko rozjasnia
        rule.waitForIdle()
        assertTrue(brightness < 0)
        rule.onNodeWithText("STAN PANELU").assertDoesNotExist()
        touch(48f, 44f)
        rule.waitForIdle()
        rule.onNodeWithText("STAN PANELU").assertIsDisplayed()

        rule.runOnUiThread { store.update { it.copy(dimSec = 0) } }              // "nigdy"
        rule.mainClock.advanceTimeBy(4_000_000)
        rule.waitForIdle()
        assertTrue(brightness < 0)
    }

    @Test
    fun mikrofonWolnyPozaEkranem() {
        val panel = (rule.activity.application as SuplusApp).panel
        shadowOf(rule.activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        rule.runOnUiThread {
            panel.store.update { it.copy(wakeWord = true) }
            panel.front(true)
            assertTrue("nasluch na ekranie", panel.listeningForWakeWord)
            panel.front(false)
            assertTrue("mikrofon zwolniony", !panel.listeningForWakeWord)
            panel.front(true)
            assertTrue("nasluch po powrocie", panel.listeningForWakeWord)
            panel.store.update { it.copy(wakeWord = false) }
        }
        rule.waitForIdle()
        rule.runOnUiThread { assertTrue("wylaczony w ustawieniach", !panel.listeningForWakeWord) }
    }
}
