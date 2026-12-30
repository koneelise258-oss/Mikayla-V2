package com.example.mikayala.util

import com.example.mikayala.data.model.MenstrualCycleInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class CycleMathTest {
    private val dayMs = 86_400_000L

    private fun infoAtDay1(): Pair<MenstrualCycleInfo, Long> {
        val start = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val info = MenstrualCycleInfo(
            lastPeriodStartDate = start,
            cycleLengthDays = 28,
            periodDurationDays = 5,
            isConfigured = true
        )
        return info to start
    }

    @Test
    fun cycle28_day12_fertileWindow() {
        val (info, start) = infoAtDay1()
        val now = start + 11 * dayMs + 12 * 3_600_000L // jour 12
        val result = CycleMath.today(info, now)
        assertEquals(12, result.day)
        assertEquals(CyclePhase.FERTILE, result.phase)
        assertEquals(2, result.daysToOvulation)
        assertEquals(17, result.daysToPeriod)
        assertEquals(0, result.lateDays)
    }

    @Test
    fun cycle28_day14_ovulation() {
        val (info, start) = infoAtDay1()
        val result = CycleMath.today(info, start + 13 * dayMs + 12 * 3_600_000L)
        assertEquals(14, result.day)
        assertEquals(CyclePhase.OVULATION, result.phase)
        assertEquals(0, result.daysToOvulation)
    }

    @Test
    fun cycle28_day28_oneDayToPeriod() {
        val (info, start) = infoAtDay1()
        val result = CycleMath.today(info, start + 27 * dayMs + 12 * 3_600_000L)
        assertEquals(28, result.day)
        assertEquals(1, result.daysToPeriod)
        assertEquals(0, result.lateDays)
    }

    @Test
    fun cycle28_day30_twoDaysLate() {
        val (info, start) = infoAtDay1()
        val result = CycleMath.today(info, start + 29 * dayMs + 12 * 3_600_000L)
        assertEquals(30, result.day)
        assertEquals(CyclePhase.LATE, result.phase)
        assertEquals(2, result.lateDays)
    }

    @Test
    fun averageLength_filtersOutliersAndNeedsAtLeastTwoCycles() {
        val base = 1_767_225_600_000L // 2026-01-01 UTC noon-ish
        assertNull(CycleMath.averageLength(listOf(base, base + 28 * dayMs)))
        val starts = listOf(base, base + 28 * dayMs, base + 58 * dayMs, base + 150 * dayMs)
        assertEquals(29, CycleMath.averageLength(starts))
    }

    @Test
    fun phaseForDate_beforeFirstStartIsNull() {
        val (info, start) = infoAtDay1()
        assertNull(CycleMath.phaseForDate(info, start - 2 * dayMs))
    }
}
