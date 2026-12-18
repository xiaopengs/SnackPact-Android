package com.snackpact.core.domain

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult

class ValidateQuotaConfigUseCase {
    operator fun invoke(totalQuota: Int, warnThreshold: Double): AppResult<Pair<Int, Double>> {
        if (totalQuota !in 1..30) {
            return AppResult.Failure(AppError.Validation("每月共享额度需在 1 ~ 30 次之间"))
        }
        if (!warnThreshold.isFinite() || warnThreshold !in 0.5..1.0) {
            return AppResult.Failure(AppError.Validation("预警阈值需在 0.5 ~ 1.0 之间"))
        }
        return AppResult.Success(totalQuota to warnThreshold)
    }
}
