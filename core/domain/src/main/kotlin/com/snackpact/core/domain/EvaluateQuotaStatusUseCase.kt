package com.snackpact.core.domain

import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SharedQuota

/**
 * 评估共享夜宵额度的三态预警状态：
 * - EXCEEDED: 已用 >= 总额
 * - WARNING: 剩余 == 1 或 已用比例 >= warnThreshold
 * - NORMAL: 其余健康状态
 */
class EvaluateQuotaStatusUseCase {
    operator fun invoke(quota: SharedQuota): QuotaStatus {
        val used = quota.usedCount.coerceAtLeast(0)
        if (quota.totalQuota <= 0 || used >= quota.totalQuota) {
            return QuotaStatus.EXCEEDED
        }
        val remaining = quota.totalQuota - used
        if (remaining <= 1) {
            return QuotaStatus.WARNING
        }
        val threshold = quota.warnThreshold
        if (threshold.isFinite() && threshold < 1.0 && used.toDouble() / quota.totalQuota.toDouble() >= threshold) {
            return QuotaStatus.WARNING
        }
        return QuotaStatus.NORMAL
    }
}
