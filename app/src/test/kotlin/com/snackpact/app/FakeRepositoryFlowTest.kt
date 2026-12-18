package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.FakeSnackLogRepository
import com.snackpact.core.data.FakeSnackPactStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FakeRepositoryFlowTest {
    @Test
    fun `check-in increments quota and undo restores it`() = runTest {
        val store = FakeSnackPactStore()
        val repo = FakeSnackLogRepository(store)
        val before = store.quotaFlow.first().usedCount

        val checkedIn = repo.checkInSnack(store.pairKey, store.monthKey, "烧烤")
        assertThat(checkedIn).isInstanceOf(AppResult.Success::class.java)
        val logId = (checkedIn as AppResult.Success).data.id
        assertThat(store.quotaFlow.first().usedCount).isEqualTo(before + 1)

        val undone = repo.undoSnackLog(logId)
        assertThat(undone).isInstanceOf(AppResult.Success::class.java)
        assertThat(store.quotaFlow.first().usedCount).isEqualTo(before)
    }
}
