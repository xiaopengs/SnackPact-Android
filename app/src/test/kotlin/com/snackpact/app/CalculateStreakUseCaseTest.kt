package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.model.SnackLog
import org.junit.Test

class CalculateStreakUseCaseTest {
    private val useCase = CalculateStreakUseCase()

    private fun log(day: Long, isMine: Boolean, undone: Boolean = false) = SnackLog(
        id = "l_$day",
        pairKey = "p",
        userId = if (isMine) "me" else "partner",
        authorName = "tester",
        note = "test",
        monthKey = "2026-12",
        displayTime = "12-01 23:00",
        epochDay = day,
        isMine = isMine,
        canUndo = isMine,
        isUndone = undone
    )

    @Test
    fun `ignores partner logs and undone logs when computing personal streak`() {
        val today = 20_000L
        val logs = listOf(
            log(today - 7, isMine = true),
            log(today - 1, isMine = false),
            log(today, isMine = true, undone = true)
        )
        assertThat(useCase(logs, todayEpochDay = today, trackingStartEpochDay = today - 14)).isEqualTo(7)
    }

    @Test
    fun `returns zero when user ate snack today`() {
        val today = 20_000L
        assertThat(useCase(listOf(log(today, isMine = true)), today, today - 14)).isEqualTo(0)
    }
}
