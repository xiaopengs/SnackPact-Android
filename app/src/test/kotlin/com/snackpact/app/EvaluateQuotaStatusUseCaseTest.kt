package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SharedQuota
import org.junit.Test

class EvaluateQuotaStatusUseCaseTest {
    private val useCase = EvaluateQuotaStatusUseCase()

    @Test
    fun `returns NORMAL when remaining is plenty`() {
        val quota = SharedQuota("pair", "2026-12", totalQuota = 4, usedCount = 1, warnThreshold = 0.80)
        assertThat(useCase(quota)).isEqualTo(QuotaStatus.NORMAL)
    }

    @Test
    fun `returns WARNING when only 1 quota remains`() {
        val quota = SharedQuota("pair", "2026-12", totalQuota = 4, usedCount = 3, warnThreshold = 0.80)
        assertThat(useCase(quota)).isEqualTo(QuotaStatus.WARNING)
    }

    @Test
    fun `returns WARNING when used ratio meets threshold`() {
        val quota = SharedQuota("pair", "2026-12", totalQuota = 10, usedCount = 8, warnThreshold = 0.80)
        assertThat(useCase(quota)).isEqualTo(QuotaStatus.WARNING)
    }

    @Test
    fun `returns EXCEEDED when used reaches or surpasses total`() {
        val atLimit = SharedQuota("pair", "2026-12", totalQuota = 4, usedCount = 4)
        val overLimit = SharedQuota("pair", "2026-12", totalQuota = 4, usedCount = 5)
        assertThat(useCase(atLimit)).isEqualTo(QuotaStatus.EXCEEDED)
        assertThat(useCase(overLimit)).isEqualTo(QuotaStatus.EXCEEDED)
    }
}
