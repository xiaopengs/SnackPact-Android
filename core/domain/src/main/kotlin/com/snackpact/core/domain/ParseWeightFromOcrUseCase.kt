package com.snackpact.core.domain

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult

/** 从 OCR 文本中解析出的体重结果。 */
data class ParsedWeight(
    val weightKg: Double,
    val rawToken: String
)

/**
 * 解析拍照识别得到的文本，提取体重（kg）。
 *
 * 设计考虑：
 * - 体重秤屏幕多为七段数码管，Tesseract 容易把数字认成形近字母（O/0、I/l/1、S/5、B/8 等），先做归一化；
 * - 同时兼容小数分隔符「.」与「,」、单位 kg / KG / 公斤 / 斤（斤按 2 斤 = 1 kg 换算）；
 * - 只接受 20 ~ 250 kg 的合理区间，多候选时优先带小数、且带单位权重的结果，避免把日期、温度当体重。
 */
class ParseWeightFromOcrUseCase {

    operator fun invoke(rawText: String): AppResult<ParsedWeight> {
        if (rawText.isBlank()) {
            return AppResult.Failure(AppError.Validation("未识别到文字，请重拍清晰的照片或手动输入体重"))
        }
        val normalized = normalize(rawText)
        val candidates = TOKEN_REGEX.findAll(normalized)
            .mapNotNull { match -> toCandidate(match.value, normalized, match.range.last + 1) }
            .filter { it.weightKg in MIN_WEIGHT..MAX_WEIGHT }
            .toList()

        if (candidates.isEmpty()) {
            return AppResult.Failure(
                AppError.Validation("未识别到有效体重（需在 20 ~ 250 kg 之间），请重拍或手动输入")
            )
        }
        val best = candidates.maxByOrNull { it.score }!!
        return AppResult.Success(ParsedWeight(weightKg = best.weightKg, rawToken = best.rawToken))
    }

    private data class Candidate(
        val weightKg: Double,
        val rawToken: String,
        val rawUnit: String,
        val score: Int
    )

    private fun toCandidate(token: String, context: String, endIndex: Int): Candidate? {
        val cleaned = token.trim().trimEnd('.', ',')
        if (cleaned.isEmpty()) return null
        val decimalNormalized = normalizeDecimal(cleaned) ?: return null
        val base = decimalNormalized.toDoubleOrNull() ?: return null
        if (!base.isFinite()) return null

        val unitWindow = context.substring(endIndex, (endIndex + 4).coerceAtMost(context.length)).trimStart().lowercase()
        val isJin = unitWindow.startsWith("斤")
        val weight = if (isJin) base / 2.0 else base
        val hasUnit = unitWindow.startsWith("kg") || unitWindow.startsWith("公斤") || isJin
        val hasDecimal = decimalNormalized.contains('.')

        var score = 0
        if (weight in MIN_WEIGHT..MAX_WEIGHT) score += 10
        if (hasUnit) score += 20
        if (hasDecimal) score += 8
        if (cleaned.length in 4..6) score += 2
        return Candidate(weightKg = round1(weight), rawToken = token, rawUnit = unitWindow.take(2), score = score)
    }

    /** 统一全角字符、常见形近字母与中文单位。 */
    private fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val mapped = when (ch) {
                in '０'..'９' -> ('0' + (ch - '０'))
                '．', '。' -> '.'
                '，' -> ' '
                'Ｏ', 'O', 'o', 'Q', 'D' -> '0'
                'Ｉ', 'I', 'l', '|', 'i', '!' -> '1'
                'Ｚ', 'Z', 'z' -> '2'
                'Ｓ', 'S', 's' -> '5'
                'Ｂ', 'B' -> '8'
                'ｋ', 'Ｋ' -> 'k'
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun normalizeDecimal(token: String): String? {
        val unified = token.replace(',', '.')
        if (unified.count { it == '.' } > 1) return null
        if (!DECIMAL_REGEX.matches(unified)) return null
        return unified
    }

    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0

    companion object {
        const val MIN_WEIGHT = 20.0
        const val MAX_WEIGHT = 250.0

        private val TOKEN_REGEX = Regex("[0-9]+(?:[.,][0-9]+)?")
        private val DECIMAL_REGEX = Regex("^[0-9]+(?:\\.[0-9]+)?$")
    }
}
