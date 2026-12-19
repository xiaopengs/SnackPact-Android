package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.domain.BuildWeightTrendUseCase
import com.snackpact.core.domain.TrendDirection
import com.snackpact.core.domain.TrendRange
import com.snackpact.core.model.WeightLog
import org.junit.Test
import java.time.LocalDate

class BuildWeightTrendUseCaseTest {

    private val build = BuildWeightTrendUseCase()
    private val today = LocalDate.of(2026, 12, 18)

    private fun log(id: String, userId: String, kg: Double, daysAgo: Long) =
        WeightLog(id, userId, kg, today.minusDays(daysAgo).toString())

    private val logs = listOf(
        log("a1", "me", 64.0, 40),
        log("a2", "me", 63.4, 20),
        log("a3", "me", 63.2, 10),
        log("a4", "me", 62.6, 2),
        log("a5", "me", 62.8, 0),
        log("b1", "partner", 55.0, 5),
        log("b2", "partner", 54.5, 4),
        log("b3", "partner", 54.4, 1)
    )

    @Test
    fun `series filters owner and sorts by date ascending`() {
        val series = build(logs, "me", TrendRange.ALL, today)
        assertThat(series.points.map { it.date }).isInOrder()
        assertThat(series.points).hasSize(5)
        assertThat(series.recordCount).isEqualTo(5)
        assertThat(series.latestKg).isWithin(1e-6).of(62.8)
        assertThat(series.changeKg!!).isWithin(1e-6).of(-1.2)
        assertThat(series.minKg).isWithin(1e-6).of(62.6)
        assertThat(series.maxKg).isWithin(1e-6).of(64.0)
        assertThat(series.direction).isEqualTo(TrendDirection.DOWN)
    }

    @Test
    fun `range window limits points and recomputes change`() {
        val week = build(logs, "me", TrendRange.SEVEN_DAYS, today)
        // 7 天窗口 = 今天往前 6 天：仅保留 2 天前与今天两条
        assertThat(week.points).hasSize(2)
        assertThat(week.changeKg!!).isWithin(1e-6).of(0.2)
        assertThat(week.direction).isEqualTo(TrendDirection.UP)

        val month = build(logs, "me", TrendRange.THIRTY_DAYS, today)
        assertThat(month.points).hasSize(4)
        assertThat(month.changeKg!!).isWithin(1e-6).of(-0.6)
    }

    @Test
    fun `same day duplicate keeps the last record`() {
        val duplicated = logs + WeightLog("a6", "me", 62.5, today.toString())
        val series = build(duplicated, "me", TrendRange.SEVEN_DAYS, today)
        assertThat(series.points.last().weightKg).isWithin(1e-6).of(62.5)
        assertThat(series.latestKg).isWithin(1e-6).of(62.5)
    }

    @Test
    fun `partner series is isolated and empty owner yields empty series`() {
        val partner = build(logs, "partner", TrendRange.ALL, today)
        assertThat(partner.points).hasSize(3)
        assertThat(partner.changeKg!!).isWithin(1e-6).of(-0.6)
        assertThat(partner.direction).isEqualTo(TrendDirection.DOWN)

        val empty = build(logs, "nobody", TrendRange.ALL, today)
        assertThat(empty.points).isEmpty()
        assertThat(empty.latestKg).isNull()
        assertThat(empty.changeKg).isNull()
    }

    @Test
    fun `flat change within threshold is reported as flat`() {
        val flatLogs = listOf(
            log("f1", "me", 62.0, 3),
            log("f2", "me", 62.04, 0)
        )
        val series = build(flatLogs, "me", TrendRange.ALL, today)
        assertThat(series.direction).isEqualTo(TrendDirection.FLAT)
    }
}
