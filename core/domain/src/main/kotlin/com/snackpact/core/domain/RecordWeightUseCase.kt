package com.snackpact.core.domain

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import com.snackpact.core.model.WeightLog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.UUID

/**
 * 体重输入合法性校验：
 * - 体重需为有限数值且位于 20 ~ 250 kg；
 * - 日期接受 MM-DD（自动补全当年）或 ISO yyyy-MM-dd，并校验真实存在（如 02-30 会被拒绝）；
 * - 备注最长 100 字。
 */
class ValidateWeightUseCase(
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) {
    operator fun invoke(weightKg: Double, dateInput: String, note: String): AppResult<WeightLog> {
        if (!weightKg.isFinite() || weightKg < 20.0 || weightKg > 250.0) {
            return AppResult.Failure(AppError.Validation("请输入 20 ~ 250 kg 之间的有效体重"))
        }
        val trimmedNote = note.trim()
        if (trimmedNote.length > MAX_NOTE_LENGTH) {
            return AppResult.Failure(AppError.Validation("备注不能超过 $MAX_NOTE_LENGTH 个字"))
        }
        val isoDate = normalizeDate(dateInput.trim())
            ?: return AppResult.Failure(AppError.Validation("日期格式应为 MM-DD 或 YYYY-MM-DD，且必须是有效日期"))

        return AppResult.Success(
            WeightLog(
                id = "w_${UUID.randomUUID()}",
                userId = "self",
                weightKg = weightKg,
                recordedDate = isoDate,
                note = trimmedNote
            )
        )
    }

    private fun normalizeDate(input: String): String? {
        if (input.isEmpty()) return null
        return try {
            if (input.length == 5) {
                val md = LocalDate.parse(
                    "${todayProvider().year}-$input",
                    DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)
                )
                md.toString()
            } else {
                LocalDate.parse(input, DateTimeFormatter.ISO_LOCAL_DATE).toString()
            }
        } catch (e: DateTimeParseException) {
            null
        }
    }

    companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}
