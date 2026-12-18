package com.snackpact.core.domain

import com.snackpact.core.model.SnackLog

/**
 * 根据「本人」未撤回的夜宵打卡记录日期，计算截至 todayEpochDay 的连续自律天数。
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

        val startDay = if (lastSnackDay != null) lastSnackDay else trackingStartEpochDay - 1
        return (todayEpochDay - startDay).coerceAtLeast(0L).toInt()
    }
}
