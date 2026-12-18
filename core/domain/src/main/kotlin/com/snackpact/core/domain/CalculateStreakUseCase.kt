package com.snackpact.core.domain

import com.snackpact.core.model.SnackLog

/**
 * 根据「本人」未撤回的夜宵打卡记录日期，计算截至 todayEpochDay 的连续自律天数：
 * - 若存在最近一次夜宵记录，则自律天数 = today - 最近一次打卡日；
 * - 若从未打卡，则自律天数 = today - 开始追踪日（trackingStartEpochDay），不会多算一天。
 */
class CalculateStreakUseCase {
    operator fun invoke(
        logs: List<SnackLog>,
        todayEpochDay: Long,
        trackingStartEpochDay: Long
    ): Int {
        val lastSnackDay = logs
            .asSequence()
            .filter { it.isMine && !it.isUndone && it.epochDay <= todayEpochDay }
            .maxOfOrNull { it.epochDay }

        val startDay = lastSnackDay ?: trackingStartEpochDay
        return (todayEpochDay - startDay).coerceAtLeast(0L).toInt()
    }
}
