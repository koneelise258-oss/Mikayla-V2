package com.example.mikayala.util

import com.example.mikayala.data.model.MenstrualCycleInfo
import java.util.TimeZone
import kotlin.math.roundToInt

enum class CyclePhase(val label: String) {
    PERIOD("Règles"),
    FERTILE("Fenêtre fertile"),
    OVULATION("Ovulation estimée"),
    OTHER("Phase calme"),
    LATE("Règles attendues")
}

data class CycleDay(
    val day: Int,
    val phase: CyclePhase,
    val daysToPeriod: Int,
    val daysToOvulation: Int,
    val lateDays: Int
)

object CycleMath {
    private const val DAY = 86_400_000L

    /** Numéro de jour local : pas de décalage à minuit ni au changement d'heure. */
    fun epochDay(ms: Long): Long = (ms + TimeZone.getDefault().getOffset(ms)).floorDiv(DAY)

    fun ovulationDay(length: Int): Int = length - 14

    fun phaseOf(day: Int, length: Int, period: Int): CyclePhase {
        val ovu = ovulationDay(length)
        return when {
            day in 1..period -> CyclePhase.PERIOD
            day == ovu -> CyclePhase.OVULATION
            day in (ovu - 5)..(ovu + 1) -> CyclePhase.FERTILE
            else -> CyclePhase.OTHER
        }
    }

    fun today(info: MenstrualCycleInfo, now: Long = System.currentTimeMillis()): CycleDay {
        val length = info.cycleLengthDays.coerceIn(18, 60)
        val elapsed = (epochDay(now) - epochDay(info.lastPeriodStartDate)).coerceAtLeast(0).toInt()
        val day = elapsed + 1
        if (day > length) return CycleDay(day, CyclePhase.LATE, 0, 0, day - length)
        val toOvu = (ovulationDay(length) - day).let { if (it >= 0) it else it + length }
        return CycleDay(day, phaseOf(day, length, info.periodDurationDays), length - day + 1, toOvu, 0)
    }

    /** Phase d'un jour du calendrier. null = avant les premières règles connues. */
    fun phaseForDate(info: MenstrualCycleInfo, dateMs: Long): CyclePhase? {
        val d = epochDay(dateMs)
        val starts = (info.periodStarts + info.lastPeriodStartDate).map(::epochDay).distinct().sorted()
        val start = starts.lastOrNull { it <= d } ?: return null
        val length = info.cycleLengthDays.coerceIn(18, 60)
        val next = starts.firstOrNull { it > d }
        val raw = (d - start).toInt()
        // Cycle passé réel : pas de répétition. Futur : estimation répétée.
        val day = if (next != null) raw + 1 else raw % length + 1
        return phaseOf(day, length, info.periodDurationDays)
    }

    /** Durée moyenne sur les 6 derniers cycles crédibles. null = pas assez de données. */
    fun averageLength(starts: List<Long>): Int? = starts.map(::epochDay).distinct().sorted()
        .zipWithNext { a, b -> (b - a).toInt() }.filter { it in 18..45 }.takeLast(6)
        .takeIf { it.size >= 2 }?.average()?.roundToInt()
}
