package io.github.clementgre.inkey.ai

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import androidx.core.content.edit
import io.github.clementgre.inkey.core.UsageLog
import java.time.LocalDate

/** How long the phone's model stays in memory without use. It leaves earlier when Android runs short. */
enum class MemoryMode(val id: String, val label: String, val note: String, internal val idleMs: Long) {
    ALWAYS("always", "Always ready", "Stays loaded and answers at once. Unloads only when Android runs low on memory.", Long.MAX_VALUE),
    BALANCED("balanced", "Balanced", "Unloads after 5 minutes without use. The next answer then waits for it to load.", 300_000),
    SAVE("save", "Save memory", "Unloads after every answer, so each one waits for it to load.", 30_000),
    ;

    companion object {
        /** What a phone sold with 12 GB reports: the system keeps some for itself. */
        private const val PLENTY_BYTES = 10_500_000_000L

        fun of(id: String?) = entries.firstOrNull { it.id == id }

        fun default(context: Context): MemoryMode {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            return if (info.totalMem >= PLENTY_BYTES) ALWAYS else BALANCED
        }
    }
}

/** How much the phone's model ran, for the settings. Only counts and durations. */
object LocalUsage {
    private const val KEY = "usage"

    private fun prefs(context: Context) = context.getSharedPreferences("inkey_ai", Context.MODE_PRIVATE)
    private fun log(context: Context) = UsageLog.load(prefs(context).getString(KEY, null))

    @Synchronized fun add(context: Context, ms: Long) {
        prefs(context).edit { putString(KEY, log(context).add(LocalDate.now().toEpochDay(), 1, ms).save()) }
    }

    fun today(context: Context) = log(context).on(LocalDate.now().toEpochDay())

    fun lastWeek(context: Context) = log(context).lastWeek(LocalDate.now().toEpochDay())

    /** The size of a full battery, worked out from its current charge, or a usual one when the phone won't say. */
    fun batteryWh(context: Context): Double {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return USUAL_WH
        val microAh = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (microAh <= 0 || percent !in 5..100) return USUAL_WH
        return (microAh / 1e6 / percent * 100 * VOLTS).takeIf { it in 5.0..60.0 } ?: USUAL_WH
    }

    private const val VOLTS = 3.85
    private const val USUAL_WH = 17.0
}
