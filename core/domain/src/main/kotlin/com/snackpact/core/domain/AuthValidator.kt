package com.snackpact.core.domain

/**
 * 手机号 / 短信验证码的纯函数校验规则，供 UI 层前置校验与 Fake 仓储共用。
 */
object AuthValidator {
    private val PHONE_REGEX = Regex("^1\\d{10}$")
    private val OTP_REGEX = Regex("^\\d{6}$")

    fun normalizePhone(input: String): String = input.filter(Char::isDigit)

    fun isValidPhone(input: String): Boolean = PHONE_REGEX.matches(normalizePhone(input))

    fun isValidOtp(input: String): Boolean = OTP_REGEX.matches(input.trim())
}
