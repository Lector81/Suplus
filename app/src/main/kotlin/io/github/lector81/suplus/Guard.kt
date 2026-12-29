package io.github.lector81.suplus

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pilnuje pierwszych chwil nasluchu "OK Supla". Rozpoznawanie dziala w bibliotece natywnej, a jej awarii nie da sie przechwycic:
 * zamyka cala aplikacje. Znacznik zostaje wtedy w pamieci i przy nastepnym otwarciu wiadomo, co sie stalo.
 */
class Guard(private val context: Context, file: String = "nasluch") {
    private val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)

    /** Zapis musi trafic na dysk, zanim biblioteka ruszy. */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun begin() { prefs.edit().putLong("proba", System.currentTimeMillis()).commit() }

    private var owner: Any? = null

    /** Etap pracy z mikrofonem. Zostaje w pamieci tylko wtedy, gdy aplikacja padnie w jego trakcie. */
    @android.annotation.SuppressLint("ApplySharedPref")
    @Synchronized fun step(who: Any, what: String) {
        owner = who
        prefs.edit().putString("etap", what).putLong("etapOd", System.currentTimeMillis()).commit()
    }

    /** Koniec pracy; nie rusza etapu, ktory zaczal juz ktos inny. */
    @Synchronized fun done(who: Any) {
        if (owner !== who) return
        owner = null
        prefs.edit().remove("etap").remove("etapOd").apply()
    }

    /** Powod ostatniego zamkniecia do pokazania w Stanie. Wolac raz, przy starcie. */
    fun report(): String {
        val step = prefs.getString("etap", null)
        val at = prefs.getLong("etapOd", 0)
        prefs.edit().remove("etap").remove("etapOd").apply()
        if (Build.VERSION.SDK_INT >= 30) {
            val e = lastExit(context) ?: return ""
            return exitText(e) + if (step != null && e.timestamp >= at && e.reason in CRASHES) ". Etap: $step" else ""
        }
        // starszy Android nie podaje powodu: zostaje ostatni zapamietany etap
        if (step != null) prefs.edit().putString("ostatnio", "$step od ${clock(at)} (awaria albo brak prądu)").apply()
        return prefs.getString("ostatnio", "").orEmpty()
    }

    fun end() { if (prefs.contains("proba")) prefs.edit().remove("proba").putInt("ile", 0).apply() }

    /**
     * Czy poprzednim razem aplikacja padla podczas proby. Android 11+ podaje powod zamkniecia. Na starszych nie da sie odroznic awarii
     * od braku pradu, dlatego liczy sie dopiero druga taka proba z rzedu.
     */
    fun failed(): Boolean {
        val at = prefs.getLong("proba", 0)
        if (at == 0L) return false
        val count = prefs.getInt("ile", 0) + 1
        val crash = if (Build.VERSION.SDK_INT >= 30) lastExit(context)?.let { it.timestamp >= at && it.reason in CRASHES } == true else count >= 2
        prefs.edit().remove("proba").putInt("ile", if (crash) 0 else count).apply()
        return crash
    }

    companion object {
        const val TRIAL = 30_000L
    }
}

@get:RequiresApi(30)
private val CRASHES
    get() = setOf(
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
    )

@RequiresApi(30)
private fun lastExit(context: Context): ApplicationExitInfo? =
    runCatching { context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() }.getOrNull()

private fun clock(at: Long) = SimpleDateFormat("d.MM HH:mm", Locale.ROOT).format(Date(at))

/** Powod i czas ostatniego zamkniecia, np. "za malo pamieci, 27.12 21:40". */
@RequiresApi(30)
private fun exitText(e: ApplicationExitInfo): String {
    val why = when (e.reason) {
        ApplicationExitInfo.REASON_CRASH -> "błąd aplikacji"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "błąd biblioteki"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "za mało pamięci"
        ApplicationExitInfo.REASON_ANR -> "aplikacja nie odpowiadała"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "za duże obciążenie"
        ApplicationExitInfo.REASON_SIGNALED -> "zamknięta przez system"
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "przez użytkownika albo aktualizację"
        else -> "zwykłe (kod ${e.reason})"
    }
    return "$why, ${clock(e.timestamp)}"
}

/** Falsz tylko wtedy, gdy ani opis urzadzenia, ani lista wejsc dzwieku nie zawiera mikrofonu, np. w projektorze. */
fun hasMicrophone(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ||
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).any {
            it.type in setOf(
                AudioDeviceInfo.TYPE_BUILTIN_MIC, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            )
        }
