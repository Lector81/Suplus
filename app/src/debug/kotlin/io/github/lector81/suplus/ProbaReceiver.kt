package io.github.lector81.suplus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File
import kotlin.concurrent.thread

/** Instaluje files/nowa.apk tak samo jak przycisk Aktualizuj. */
class ProbaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val wav = intent.getStringExtra("wav")
        if (wav != null) return proba(context, wav)
        if (intent.hasExtra("nasluch")) return nasluch(context.applicationContext)
        runCatching { (context.applicationContext as SuplusApp).panel.updater.commit(File(context.filesDir, "nowa.apk")) }
            .onFailure { Log.e("Suplus", "proba", it) }
    }

    /** Nasluch w osobnym procesie: skrypt go ubija i sprawdza, czy panel zostal. */
    private fun nasluch(app: Context) {
        val w = RemoteWake(app, { Log.i("Suplus", "NASLUCH haslo") }, {}, { Log.i("Suplus", "NASLUCH blad $it") }, { Log.i("Suplus", "NASLUCH padl: $it") })
        w.start()
        keep = w
    }
    private companion object { var keep: Wake? = null }

    /** Podaje wykrywaczowi hasla nagranie zamiast mikrofonu i zapisuje wynik w logu. */
    private fun proba(context: Context, name: String) = thread {
        runCatching {
            val b = File(context.filesDir, name).readBytes()
            val s = ShortArray((b.size - 44) / 2) { ((b[44 + 2 * it].toInt() and 255) or (b[45 + 2 * it].toInt() shl 8)).toShort() }
            val d = WakeWord.Detector(context.assets)
            var hits = 0
            val t = System.nanoTime()
            for (at in s.indices step 1600) if (d.feed(s.copyOfRange(at, minOf(at + 1600, s.size)), minOf(1600, s.size - at))) hits++
            val load = (System.nanoTime() - t) / 1e7 / (s.size / 16000.0)
            d.release()
            Log.i("Suplus", "HASLO $name trafien=$hits obciazenie=${load.toInt()}%")
        }.onFailure { Log.e("Suplus", "HASLO $name blad", it) }
        Unit
    }.let { }
}
