package io.github.lector81.suplus

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Bateria tabletu; plugged = dostaje prad. guard = co robi ochrona baterii, puste = wylaczona. */
data class TabletBattery(val level: Int, val plugged: Boolean, val guard: String = "")

/** null = urzadzenie bez baterii, np. telewizor. */
fun readBattery(context: Context): TabletBattery? {
    val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    if (!i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) || level < 0 || scale <= 0) return null
    return TabletBattery(level * 100 / scale, i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
}
