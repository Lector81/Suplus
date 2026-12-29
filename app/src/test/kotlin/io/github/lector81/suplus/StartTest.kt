package io.github.lector81.suplus

import android.Manifest
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import io.github.lector81.suplus.core.Link
import io.github.lector81.suplus.core.LinkStatus
import io.github.lector81.suplus.core.SuplaChannel
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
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

    /** Trwajacy ruch odklada przygaszenie, ale nie dluzej niz pol godziny. */
    @Test
    fun ruchPodtrzymuje() {
        val panel = (rule.activity.application as SuplusApp).panel
        fun motion(on: Boolean) = rule.runOnUiThread {
            panel.onStatus(LinkStatus(Link.OK))
            panel.onChannels(listOf(SuplaChannel(1, 1010, true, value = if (on) 1 else 0)))
        }
        fun pass(sec: Long) {
            rule.runOnUiThread { ShadowSystemClock.advanceBy(Duration.ofSeconds(sec)) }
            rule.mainClock.advanceTimeBy(sec * 1000)
            rule.waitForIdle()
        }
        rule.runOnUiThread { panel.store.update { it.copy(setupDone = true, dimSec = 15, dimLevel = 10, checkUpdates = false, wakeBy = setOf(1)) } }
        motion(false)
        motion(true)
        rule.waitForIdle()
        repeat(6) { pass(16) }
        assertTrue("ruch trwa", brightness < 0)
        motion(false)
        pass(16)
        pass(16)
        assertEquals("ruch ustal", 0.1f, brightness, 0.001f)
        motion(true)
        rule.waitForIdle()
        assertTrue("nowy ruch rozjasnia", brightness < 0)
        repeat(140) { pass(15) }                                                 // ponad pol godziny
        assertEquals("zaciety czujnik", 0.1f, brightness, 0.001f)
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

    /** Etap zostaje po awarii, znika po zwyklym koncu, a stary watek nie kasuje etapu nowego. */
    @Test
    fun etapPoAwarii() {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("nasluch", android.content.Context.MODE_PRIVATE)
        val g = Guard(app)
        g.step("stary", "nasłuch")
        g.step("nowy", "rozpoznawanie mowy")
        g.done("stary")
        assertEquals("rozpoznawanie mowy", prefs.getString("etap", null))
        g.done("nowy")
        assertEquals(null, prefs.getString("etap", null))
        g.step("a", "nasłuch „OK Supla”")
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 28)
        try {
            assertTrue(Guard(app).report().startsWith("nasłuch „OK Supla” od "))
            assertTrue("zostaje po kolejnym otwarciu", Guard(app).report().startsWith("nasłuch „OK Supla” od "))
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 34)
            prefs.edit().clear().commit()
        }
    }

    /** Usluga rozpoznawania mowy odmawia dostepu: komunikat zamiast zamkniecia aplikacji. */
    @Test
    fun odmowaRozpoznawaniaMowy() {
        val app = rule.activity.application
        shadowOf(app.packageManager).addServiceIfNotPresent(android.content.ComponentName("test", "test.Mowa"))
        shadowOf(app.packageManager).addIntentFilterForService(android.content.ComponentName("test", "test.Mowa"), android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
        val refusing = object : android.content.ContextWrapper(app) {
            override fun getSystemService(name: String): Any? = throw SecurityException("odmowa")
            override fun bindService(i: Intent, c: android.content.ServiceConnection, f: Int): Boolean = throw SecurityException("odmowa")
            override fun getMainExecutor(): java.util.concurrent.Executor = throw SecurityException("odmowa")
            override fun getPackageName(): String = throw SecurityException("odmowa")
        }
        var error = ""
        rule.runOnUiThread { Voice(refusing, Guard(app), {}, {}, { error = it }).start() }
        assertEquals("To urządzenie nie pozwala aplikacjom na rozpoznawanie mowy.", error)
    }

    @Test
    fun zgodaNaOtwieranie() {
        val app = rule.activity.application as SuplusApp
        val store = app.panel.store
        rule.runOnUiThread { store.update { it.copy(setupDone = true, checkUpdates = false, autostart = true, reopen = false) } }
        fun ask(consent: Boolean, change: (io.github.lector81.suplus.Settings) -> io.github.lector81.suplus.Settings) {
            ShadowSettings.setCanDrawOverlays(false)
            rule.runOnUiThread { rule.activity.actions.withOverlay(change) }
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity.action)
            rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            ShadowSettings.setCanDrawOverlays(consent)
            rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
        ask(false) { it.copy(reopen = true) }
        assertEquals(false, store.value.reopen)
        ask(true) { it.copy(reopen = true) }
        assertEquals(true, store.value.reopen)
        assertEquals(false, store.value.autostart)                               // zapisany bez zgody, nie wlacza sie przy okazji
        ask(true) { it.copy(autostart = true) }
        assertEquals(true, store.value.autostart)
    }

    @Test
    fun otwieraniePoAktualizacji() {
        val app = rule.activity.application as SuplusApp
        val store = app.panel.store
        fun opens(action: String): Boolean {
            BootReceiver().onReceive(app, Intent(action))
            return shadowOf(app).nextStartedActivity != null
        }
        assertEquals(false, opens(Intent.ACTION_MY_PACKAGE_REPLACED))            // aktualizacja nie z aplikacji
        store.markReopen(true)
        assertEquals(true, opens(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(false, opens(Intent.ACTION_BOOT_COMPLETED))
        store.update { it.copy(autostart = true, reopen = false) }
        store.markReopen(true)
        assertEquals(false, opens(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(true, opens(Intent.ACTION_BOOT_COMPLETED))
    }
}
