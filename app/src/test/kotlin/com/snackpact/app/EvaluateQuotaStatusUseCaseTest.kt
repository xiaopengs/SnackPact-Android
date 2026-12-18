package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SharedQuota
import org.junit.Test

class EvaluateQuotaStatusUseCaseTest {
    private val useCase = EvaluateQuotaStatusUseCase()

    private fun quota(total: Int, used: Int, threshold: Double = 0.80) =
        SharedQuota("pair", "2026-12", totalQuota = total, usedCount = used, warnThreshold = threshold)

    @Test
    fun `returns NORMAL when remaining is plenty`() {
        assertThat(useCase(quota(4, 1))).isEqualTo(QuotaStatus.NORMAL)
    }

    @Test
    fun `returns WARNING when only 1 quota remains`() {
        assertThat(useCase(quota(4, 3))).isEqualTo(QuotaStatus.WARNING)
    }

    @Test
    fun `returns WARNING when used ratio meets threshold`() {
        assertThat(useCase(quota(10, 8))).isEqualTo(QuotaStatus.WARNING)
    }

    @Test
    fun `returns EXCEEDED when used reaches or surpasses total`() {
        assertThat(useCase(quota(4, 4))).isEqualTo(QuotaStatus.EXCEEDED)
        assertThat(useCase(quota(4, 5))).isEqualTo(QuotaStatus.EXCEEDED)
        assertThat(useCase(quota(0, 0))).isEqualTo(QuotaStatus.EXCEEDED)
    }

    @Test
    fun `treats negative used count as zero and ignores invalid threshold`() {
        assertThat(useCase(quota(4, -2))).isEqualTo(QuotaStatus.NORMAL)
        assertThat(useCase(quota(10, 8, threshold = Double.NaN))).isEqualTo(QuotaStatus.NORMAL)
        assertThat(useCase(quota(10, 9, threshold = 1.0))).isEqualTo(QuotaStatus.WARNING)
    }

    @Test
    fun `remaining count is clamped at zero when exceeded`() {
        val q = quota(4, 6)
        assertThat(q.remainingCount).isEqualTo(0)
        assertThat(q.exceededCount).isEqualTo(2)
    }
}
