package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.AuthValidator
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.model.SnackLog
import org.junit.Test
import java.time.LocalDate

class DomainValidationTest {

    private val validateWeight = ValidateWeightUseCase(todayProvider = { LocalDate.of(2026, 12, 18) })
    private val validateQuota = ValidateQuotaConfigUseCase()

    @Test
    fun `weight with MM-DD is normalized to ISO date of current year`() {
        val result = validateWeight(62.4, "12-18", " 睡前称重 ")
        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        val log = (result as AppResult.Success).data
        assertThat(log.recordedDate).isEqualTo("2026-12-18")
        assertThat(log.dateLabel).isEqualTo("12-18")
        assertThat(log.note).isEqualTo("睡前称重")
    }

    @Test
    fun `weight accepts full ISO date and rejects impossible dates`() {
        assertThat(validateWeight(60.0, "2026-02-28", "")).isInstanceOf(AppResult.Success::class.java)
        val bad = validateWeight(60.0, "02-30", "")
        assertThat(bad).isInstanceOf(AppResult.Failure::class.java)
        assertThat((bad as AppResult.Failure).error).isInstanceOf(AppError.Validation::class.java)
        assertThat(validateWeight(60.0, "12/18", "")).isInstanceOf(AppResult.Failure::class.java)
    }

    @Test
    fun `weight rejects out of range non finite and overly long note`() {
        assertThat(validateWeight(19.9, "12-18", "")).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateWeight(250.1, "12-18", "")).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateWeight(Double.NaN, "12-18", "")).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateWeight(Double.POSITIVE_INFINITY, "12-18", "")).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateWeight(60.0, "12-18", "a".repeat(101))).isInstanceOf(AppResult.Failure::class.java)
    }

    @Test
    fun `quota config validates boundaries`() {
        assertThat(validateQuota(1, 0.5)).isInstanceOf(AppResult.Success::class.java)
        assertThat(validateQuota(30, 1.0)).isInstanceOf(AppResult.Success::class.java)
        assertThat(validateQuota(0, 0.8)).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateQuota(31, 0.8)).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateQuota(4, 0.49)).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateQuota(4, 1.01)).isInstanceOf(AppResult.Failure::class.java)
        assertThat(validateQuota(4, Double.NaN)).isInstanceOf(AppResult.Failure::class.java)
    }

    @Test
    fun `auth validator checks phone and otp format`() {
        assertThat(AuthValidator.isValidPhone("13800138000")).isTrue()
        assertThat(AuthValidator.isValidPhone("138-0013-8000")).isTrue()
        assertThat(AuthValidator.isValidPhone("23800138000")).isFalse()
        assertThat(AuthValidator.isValidPhone("1380013800")).isFalse()
        assertThat(AuthValidator.isValidOtp("684210")).isTrue()
        assertThat(AuthValidator.isValidOtp("68421")).isFalse()
        assertThat(AuthValidator.isValidOtp("68421a")).isFalse()
        assertThat(AuthValidator.isValidNickname("阿哲")).isTrue()
        assertThat(AuthValidator.isValidNickname("小橘_2026")).isTrue()
        assertThat(AuthValidator.isValidNickname("x")).isFalse()
        assertThat(AuthValidator.isValidNickname("   ")).isFalse()
        assertThat(AuthValidator.isValidNickname("a".repeat(17))).isFalse()
        assertThat(AuthValidator.isValidNickname("bad name")).isFalse()
        assertThat(AuthValidator.maskPhone("13800138000")).isEqualTo("138****8000")
        assertThat(AuthValidator.maskPhone(null)).isEqualTo("未绑定")
    }

    @Test
    fun `snack log undo is limited to ten minutes window`() {
        val now = 1_000_000_000_000L
        val base = SnackLog(
            id = "s", pairKey = "p", userId = "me", authorName = "我", note = "面",
            monthKey = "2026-12", displayTime = "12-18 22:00", epochDay = 20_000L,
            isMine = true, canUndo = true, createdAtMillis = now - 60_000L
        )
        assertThat(base.isUndoable(now)).isTrue()
        assertThat(base.isUndoable(now + 9 * 60 * 1000L)).isTrue()
        assertThat(base.isUndoable(now + 9 * 60 * 1000L + 1)).isFalse()
        assertThat(base.copy(isMine = false).isUndoable(now)).isFalse()
        assertThat(base.copy(isUndone = true).isUndoable(now)).isFalse()
        assertThat(base.copy(canUndo = false).isUndoable(now)).isFalse()
        assertThat(base.copy(createdAtMillis = 0L).isUndoable(now)).isFalse()
    }
}
