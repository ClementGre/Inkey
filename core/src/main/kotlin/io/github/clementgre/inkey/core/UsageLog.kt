package io.github.clementgre.inkey.core

/** How much a model ran, day by day, over the last [KEPT_DAYS] days. Days are counted from 1970. */
class UsageLog private constructor(private val days: Map<Long, Usage>) {
    data class Usage(val runs: Int = 0, val ms: Long = 0) {
        operator fun plus(other: Usage) = Usage(runs + other.runs, ms + other.ms)

        /** A rough share of a full battery of [batteryWh], if the chip draws [watts] while it computes. */
        fun batteryPercent(batteryWh: Double, watts: Double = WATTS): Double = ms / 3_600_000.0 * watts / batteryWh * 100
    }

    fun add(today: Long, runs: Int, ms: Long): UsageLog =
        UsageLog((days + (today to on(today) + Usage(runs, ms))).filterKeys { it in today - KEPT_DAYS + 1..today })

    fun on(day: Long) = days[day] ?: Usage()

    fun lastWeek(today: Long) = days.filterKeys { it in today - KEPT_DAYS + 1..today }.values.fold(Usage(), Usage::plus)

    fun save() = days.entries.joinToString(";") { (day, u) -> "$day,${u.runs},${u.ms}" }

    companion object {
        const val KEPT_DAYS = 7

        /** An assumption, not a measure: what a recent phone's chip draws at full load. */
        const val WATTS = 5.0

        fun load(saved: String?) = UsageLog(
            saved.orEmpty().split(';').mapNotNull { entry ->
                val (day, runs, ms) = entry.split(',').takeIf { it.size == 3 } ?: return@mapNotNull null
                (day.toLongOrNull() ?: return@mapNotNull null) to Usage(runs.toIntOrNull() ?: 0, ms.toLongOrNull() ?: 0)
            }.toMap(),
        )
    }
}
