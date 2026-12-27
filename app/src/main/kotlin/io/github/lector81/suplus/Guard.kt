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
class Guard(private val context: Context) {
    private val prefs = context.getSharedPreferences("nasluch", Context.MODE_PRIVATE)

    /** Zapis musi trafic na dysk, zanim biblioteka ruszy. */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun begin() { prefs.edit().putLong("proba", System.currentTimeMillis()).commit() }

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

/** Powod i czas ostatniego zamkniecia, np. "za malo pamieci, 27.12 21:40". Pusty = Android go nie podaje. */
fun exitText(context: Context): String {
    if (Build.VERSION.SDK_INT < 30) return ""
    val e = lastExit(context) ?: return ""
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
    return "$why, ${SimpleDateFormat("d.MM HH:mm", Locale.ROOT).format(Date(e.timestamp))}"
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
