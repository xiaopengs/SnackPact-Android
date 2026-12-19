package com.snackpact.core.domain

import com.snackpact.core.model.WeightLog
import java.time.LocalDate
import java.time.format.DateTimeParseException

enum class TrendRange(val label: String, val days: Int?) {
    SEVEN_DAYS("7天", 7),
    THIRTY_DAYS("30天", 30),
    ALL("全部", null)
}

enum class TrendDirection { UP, DOWN, FLAT }

data class WeightPoint(
    val date: String,
    val weightKg: Double
)

/** 单个成员在指定时间窗口内的体重序列与统计。 */
data class WeightSeries(
    val ownerId: String,
    val points: List<WeightPoint> = emptyList(),
    val latestKg: Double? = null,
    val changeKg: Double? = null,
    val minKg: Double? = null,
    val maxKg: Double? = null,
    val direction: TrendDirection = TrendDirection.FLAT,
    val recordCount: Int = 0
) {
    val hasTrend: Boolean get() = points.size >= 2
}

/**
 * 根据体重日志生成变化趋势：
 * - 只统计指定 ownerId 的记录，同一天多次记录取当天最后一条；
 * - 仅保留窗口内的记录并对日期升序排列；
 * - 变化量 = 窗口内最后一条 - 第一条，方向阈值 0.05 kg 以内视为持平。
 */
class BuildWeightTrendUseCase {

    operator fun invoke(
        logs: List<WeightLog>,
        ownerId: String,
        range: TrendRange,
        today: LocalDate = LocalDate.now()
    ): WeightSeries {
        if (ownerId.isBlank()) return WeightSeries(ownerId = ownerId)

        val startDate: LocalDate? = range.days?.let { today.minusDays((it - 1).toLong()) }
        val byDate = LinkedHashMap<String, WeightLog>()
        logs.asSequence()
            .filter { it.userId == ownerId }
            .filter { startDate == null || parseDate(it.recordedDate)?.let { d -> !d.isBefore(startDate) } == true }
            .sortedWith(compareBy<WeightLog> { it.recordedDate }.thenBy { it.id })
            .forEach { byDate[it.recordedDate] = it }

        val points = byDate.values
            .sortedBy { it.recordedDate }
            .map { WeightPoint(date = it.recordedDate, weightKg = it.weightKg) }
        if (points.isEmpty()) return WeightSeries(ownerId = ownerId)

        val latest = points.last().weightKg
        val change = if (points.size >= 2) round2(latest - points.first().weightKg) else null
        val direction = when {
            change == null -> TrendDirection.FLAT
            change > FLAT_EPSILON -> TrendDirection.UP
            change < -FLAT_EPSILON -> TrendDirection.DOWN
            else -> TrendDirection.FLAT
        }
        return WeightSeries(
            ownerId = ownerId,
            points = points,
            latestKg = latest,
            changeKg = change,
            minKg = points.minOf { it.weightKg },
            maxKg = points.maxOf { it.weightKg },
            direction = direction,
            recordCount = points.size
        )
    }

    private fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value)
    } catch (e: DateTimeParseException) {
        null
    }

    private fun round2(value: Double): Double = Math.round(value * 100.0) / 100.0

    companion object {
        private const val FLAT_EPSILON = 0.05
    }
}
