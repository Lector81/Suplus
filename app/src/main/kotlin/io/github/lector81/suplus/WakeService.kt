package io.github.lector81.suplus

import android.app.ActivityManager
import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import android.util.Log

/** Nasluch hasla "OK Supla": w tym samym procesie co panel albo w osobnym. */
interface Wake {
    val running: Boolean
    /** Po [stop] mikrofon zwalnia sie dopiero po chwili. */
    val slow: Boolean get() = false
    /** Podawaj sile dzwieku co 0,1 s (podglad w ustawieniach). */
    var meter: Boolean
    /** Wzmocnienie: 0, 1, 2 = razy 1, 2, 4. */
    var gain: Int
    fun start()
    fun stop()
}

/**
 * Nasluch w osobnym procesie. Biblioteka rozpoznawania potrafi na niektorych urzadzeniach (np. telewizorach) zamknac cala aplikacje;
 * tutaj pada tylko ten proces, a panel zostaje na ekranie.
 */
class WakeService : Service() {
    private var client: Messenger? = null
    private val guard by lazy { Guard(this, STEPS) }
    private val wake: WakeWord by lazy { WakeWord(assets, guard, onHeard = { stopWake(); tell(HEARD) }, onLevel = { tell(LEVEL, (it * 10).toInt()) }, onError = { tell(FAILED) }) }
    private val inbox = Messenger(Handler(Looper.getMainLooper()) { m ->
        client = m.replyTo
        wake.gain = m.arg1
        wake.meter = m.arg2 != 0
        if (m.what == START) wake.start() else if (m.what == STOP) stopWake()
        true
    })

    private fun stopWake() { wake.stop() }
    private fun tell(what: Int, value: Int = 0) { try { client?.send(Message.obtain(null, what, value, 0)) } catch (e: RemoteException) { stopWake() } }

    override fun onBind(intent: Intent?): IBinder = inbox.binder
    override fun onUnbind(intent: Intent?): Boolean {
        stopWake()
        return false
    }

    override fun onDestroy() {
        stopWake()
        super.onDestroy()
        Process.killProcess(Process.myPid())                 // nic tu wiecej nie dziala, a pamiec przyda sie panelowi
    }

    companion object {
        const val START = 1
        const val STOP = 2
        const val HEARD = 3
        const val FAILED = 4
        const val LEVEL = 5
        const val TUNE = 6                                   // zmiana wzmocnienia albo podgladu w trakcie nasluchu
        const val STEPS = "nasluch-osobno"
    }
}

/** Panel po drugiej stronie [WakeService]. onLost = proces nasluchu padl, z nazwa etapu. Metody wolac na glownym watku. */
class RemoteWake(private val context: Context, private val onHeard: () -> Unit, private val onLevel: (Double) -> Unit, private val onError: (String) -> Unit, private val onLost: (String) -> Unit) : Wake {
    private var link: Link? = null
    override val running get() = link != null
    override val slow get() = true
    override var meter = false
        set(v) { field = v; link?.send(WakeService.TUNE) }
    override var gain = 0
        set(v) { if (v != field) { field = v; link?.send(WakeService.TUNE) } }

    private inner class Link : ServiceConnection {
        private var service: Messenger? = null
        private val answers = Messenger(Handler(Looper.getMainLooper()) { m ->
            if (link === this && m.what == WakeService.LEVEL) onLevel(m.arg1 / 10.0)
            else if (link === this) {
                stop()
                if (m.what == WakeService.HEARD) onHeard() else onError("Nasłuch hasła „OK Supla” nie działa na tym urządzeniu.")
            }
            true
        })

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = Messenger(binder)
            if (link === this) send(WakeService.START) else runCatching { context.unbindService(this) }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (link !== this) return
            link = null
            runCatching { context.unbindService(this) }
            @Suppress("DEPRECATION") val step = context.getSharedPreferences(WakeService.STEPS, Context.MODE_PRIVATE or Context.MODE_MULTI_PROCESS).getString("etap", "").orEmpty()
            Log.w("Suplus", "nasluch padl: $step")
            onLost(step)
        }

        fun send(what: Int) { try { service?.send(Message.obtain(null, what, gain, if (meter) 1 else 0).also { it.replyTo = answers }) } catch (e: RemoteException) { Log.w("Suplus", "nasluch", e) } }
    }

    override fun start() {
        if (link != null) return
        val l = Link()
        link = l
        // od Androida 11 mikrofon w usludze wymaga przekazania jej uprawnien ekranu
        val flags = Context.BIND_AUTO_CREATE or if (Build.VERSION.SDK_INT >= 29) Context.BIND_INCLUDE_CAPABILITIES else 0
        if (!context.bindService(Intent(context, WakeService::class.java), l, flags)) {
            link = null
            onError("Nasłuch hasła „OK Supla” nie działa na tym urządzeniu.")
        }
    }

    override fun stop() {
        val l = link ?: return
        link = null
        l.send(WakeService.STOP)
        runCatching { context.unbindService(l) }
    }
}

fun isTelevision(context: Context) = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/** Czy to proces panelu, a nie nasluchu. */
fun isMainProcess(app: Application): Boolean {
    val name = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
    else app.getSystemService(ActivityManager::class.java).runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName
    return name == null || !name.endsWith(":nasluch")
}
