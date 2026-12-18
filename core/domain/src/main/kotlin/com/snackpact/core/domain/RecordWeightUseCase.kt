package com.snackpact.core.domain

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import com.snackpact.core.model.WeightLog

/**
 * 体重输入合法性校验（20 ~ 250 kg）。
 */
class ValidateWeightUseCase {
    operator fun invoke(weightKg: Double, dateLabel: String, note: String): AppResult<WeightLog> {
        if (weightKg.isNaN() || weightKg < 20.0 || weightKg > 250.0) {
            return AppResult.Failure(AppError.Validation("请输入 20 ~ 250 kg 之间的有效体重"))
        }
        if (dateLabel.isBlank()) {
            return AppResult.Failure(AppError.Validation("日期不能为空"))
        }
        return AppResult.Success(
            WeightLog(
                id = "w_${System.currentTimeMillis()}",
                userId = "self",
                weightKg = weightKg,
                dateLabel = dateLabel.trim(),
                note = note.trim()
            )
        )
    }
}
