package com.snackpact.core.domain

/**
 * 手机号 / 短信验证码 / 昵称的纯函数校验规则，供 UI 层前置校验与 Fake 仓储共用。
 */
object AuthValidator {
    private val PHONE_REGEX = Regex("^1\\d{10}$")
    private val OTP_REGEX = Regex("^\\d{6}$")
    private val NICKNAME_REGEX = Regex("^[\\u4e00-\\u9fa5A-Za-z0-9_·\\-]{2,16}$")

    fun normalizePhone(input: String): String = input.filter(Char::isDigit)

    fun isValidPhone(input: String): Boolean = PHONE_REGEX.matches(normalizePhone(input))

    fun isValidOtp(input: String): Boolean = OTP_REGEX.matches(input.trim())

    /** 昵称：2~16 位，支持中文、字母、数字、下划线、间隔号与连字符。 */
    fun isValidNickname(input: String): Boolean = NICKNAME_REGEX.matches(input.trim())

    /** 手机号脱敏展示：138****8000。 */
    fun maskPhone(phone: String?): String {
        val digits = normalizePhone(phone.orEmpty())
        if (digits.length < 7) return "未绑定"
        return digits.take(3) + "****" + digits.takeLast(4)
    }
}
