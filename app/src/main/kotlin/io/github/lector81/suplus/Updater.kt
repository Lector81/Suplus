package io.github.lector81.suplus

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import io.github.lector81.suplus.core.compareVersions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val version: String) : UpdateState
    data class Downloading(val version: String, val percent: Int) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Nowe wersje z wydan na GitHubie. Android instaluje aktualizacje tylko wtedy, gdy plik jest podpisany tym samym kluczem co dzialajaca
 * aplikacja, wiec podmieniony plik zostanie odrzucony.
 */
class Updater(private val context: Context, private val store: SettingsStore, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val flow: StateFlow<UpdateState> get() = state

    private class Release(val version: String, val url: String)
    private var found: Release? = null
    private val busy get() = state.value is UpdateState.Checking || state.value is UpdateState.Downloading

    fun check(quiet: Boolean = false) {
        if (busy) return
        state.value = UpdateState.Checking
        scope.launch {
            state.value = try {
                val r = withContext(Dispatchers.IO) { latest() }
                if (r != null && compareVersions(r.version, BuildConfig.VERSION_NAME) > 0) {
                    found = r
                    UpdateState.Available(r.version)
                } else UpdateState.Current
            } catch (e: Exception) {
                if (quiet) UpdateState.Idle else UpdateState.Failed(e.message ?: "Nie udało się sprawdzić wersji.")
            }
        }
    }

    /** Pobiera nowa wersje i prosi Androida o instalacje. Zgode zawsze daje uzytkownik w oknie systemu. */
    fun install() {
        val r = found ?: return check()
        if (busy) return
        state.value = UpdateState.Downloading(r.version, 0)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { commit(download(r)) }
            } catch (e: Exception) {
                Log.w("Suplus", "aktualizacja", e)
                state.value = UpdateState.Failed("Nie udało się pobrać aktualizacji.")
            }
        }
    }

    /** Przekazuje plik systemowi. Podpis sprawdza Android: plik z innym kluczem zostanie odrzucony. */
    fun commit(file: File) {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.path, 0) ?: throw IOException("uszkodzony plik")
        val mine = pm.getPackageInfo(context.packageName, 0)
        if (info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= PackageInfoCompat.getLongVersionCode(mine))
            throw IOException("to nie jest nowsza wersja tej aplikacji")
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val installer = pm.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { s ->
                s.openWrite("Suplus.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    s.fsync(out)
                }
                store.markReopen(true)
                val i = Intent(context, InstallReceiver::class.java)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                s.commit(PendingIntent.getBroadcast(context, id, i, flags).intentSender)
            }
        } catch (e: Exception) {
            store.markReopen(false)
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /** Odpowiedz systemu. Po udanej instalacji Android zamyka stara wersje, wiec tu trafiaja glownie pytania i bledy. */
    fun result(status: Int, confirm: Intent?) {
        val version = found?.version
        val back = if (version != null) UpdateState.Available(version) else UpdateState.Idle
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                state.value = back
                if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else store.markReopen(false)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {         // rezygnacja w oknie systemu
                store.markReopen(false)
                state.value = back
            }

            else -> {
                store.markReopen(false)
                state.value = when {
                    status == PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed("Za mało miejsca na tablecie.")
                    status == PackageInstaller.STATUS_FAILURE_CONFLICT -> UpdateState.Failed("Plik ma inny podpis niż ta aplikacja.")
                    else -> UpdateState.Failed("Android odrzucił instalację (kod $status).")
                }
            }
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "Suplus/" + BuildConfig.VERSION_NAME)
    }

    private fun latest(): Release? {
        val c = open("https://api.github.com/repos/${BuildConfig.REPO}/releases" + if (BuildConfig.BETA) "?per_page=30" else "/latest")
        try {
            when (val code = c.responseCode) {
                200 -> Unit
                404 -> throw IOException("Brak publicznych wydań na GitHubie.")
                else -> throw IOException("GitHub odpowiedział kodem $code.")
            }
            val text = c.inputStream.bufferedReader().use { it.readText() }
            return if (BuildConfig.BETA) newestBeta(text) else release(JSONObject(text))
        } finally {
            c.disconnect()
        }
    }

    private fun release(o: JSONObject): Release? = assetOf(o)?.let { (v, url) -> Release(v, url) }

    /** Wydania sa posortowane od najnowszego, ale o kolejnosci decyduje numer. Zwykle wydania i szkice pomijamy. */
    private fun newestBeta(text: String): Release? = betas(text).maxWithOrNull { a, b -> compareVersions(a.first, b.first) }?.let { (v, url) -> Release(v, url) }

    private fun download(r: Release): File {
        val dir = File(context.cacheDir, "aktualizacja").apply { mkdirs() }
        val file = File(dir, "Suplus.apk")
        val c = open(r.url)
        try {
            if (c.responseCode != 200) throw IOException("kod ${c.responseCode}")
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(65536)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) state.value = UpdateState.Downloading(r.version, (done * 100 / total).toInt())
                    }
                    if (total > 0 && done != total) throw IOException("plik niepełny")
                }
            }
            return file
        } finally {
            c.disconnect()
        }
    }
}

/** Numer i adres pliku tej odmiany aplikacji albo null, gdy wydanie go nie ma. */
internal fun assetOf(o: JSONObject, file: String = BuildConfig.PLIK): Pair<String, String>? {
    val assets = o.getJSONArray("assets")
    for (i in 0 until assets.length()) {
        val a = assets.getJSONObject(i)
        if (a.getString("name") == file) return o.getString("tag_name").removePrefix("v") to a.getString("browser_download_url")
    }
    return null
}

/** Wersje probne z listy wydan GitHuba. */
internal fun betas(text: String, file: String = BuildConfig.PLIK): List<Pair<String, String>> {
    val all = JSONArray(text)
    return (0 until all.length()).map { all.getJSONObject(it) }.filter { it.optBoolean("prerelease") && !it.optBoolean("draft") }.mapNotNull { assetOf(it, file) }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        Log.i("Suplus", "instalacja: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""}")
        val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        (context.applicationContext as SuplusApp).panel.updater.result(status, confirm)
    }
}
