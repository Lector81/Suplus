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
        if (intent.hasExtra("siec")) return siec()
        if (intent.hasExtra("nasluch")) return nasluch(context.applicationContext)
        runCatching { (context.applicationContext as SuplusApp).panel.updater.commit(File(context.filesDir, "nowa.apk")) }
            .onFailure { Log.e("Suplus", "proba", it) }
    }

    /** Prawdziwe polaczenia szyfrowane: stary Android nie zna nowszych urzedow certyfikacji. */
    private fun siec() = thread {
        for (h in listOf("autodiscover.supla.org/", "cloud.supla.org/", "api.open-meteo.com/v1/forecast?latitude=52&longitude=17", "geocoding-api.open-meteo.com/v1/search?name=Poznan", "api.github.com/", "github.com/Lector81/Suplus/releases/latest/download/Suplus.apk")) {
            val c = java.net.URL("https://$h").openConnection() as javax.net.ssl.HttpsURLConnection
            runCatching { c.connectTimeout = 15_000; c.readTimeout = 15_000; c.setRequestProperty("Range", "bytes=0-99"); c.responseCode }
                .onSuccess { Log.i("Suplus", "SIEC ok $it ${c.url.host}") }.onFailure { Log.i("Suplus", "SIEC blad $h $it ${it.cause}") }
            c.disconnect()
        }
        val pins = object : io.github.lector81.suplus.core.PinStore {
            override fun get(host: String): String? = null
            override fun set(host: String, pin: String) { Log.i("Suplus", "SIEC serwer $host ${if (pin == "system") "urzad ok" else "wlasny"}") }
        }
        runCatching { io.github.lector81.suplus.core.TlsConnector(pins).open("svr1.supla.org").close() }.onFailure { Log.i("Suplus", "SIEC blad svr1 $it ${it.cause}") }
        Log.i("Suplus", "SIEC koniec")
    }.let { }

    /** Nasluch w osobnym procesie: skrypt go ubija i sprawdza, czy panel zostal. */
    private fun nasluch(app: Context) {
        val w = RemoteWake(app, { Log.i("Suplus", "NASLUCH haslo") }, { Log.i("Suplus", "NASLUCH blad $it") }, { Log.i("Suplus", "NASLUCH padl: $it") })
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
