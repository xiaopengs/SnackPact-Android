package com.snackpact.core.model

enum class QuotaStatus {
    NORMAL,
    WARNING,
    EXCEEDED
}

enum class LogFilter {
    ALL,
    ME,
    PARTNER
}

data class UserProfile(
    val id: String,
    val nickname: String,
    val inviteCode: String,
    val partnerId: String? = null,
    val partnerNickname: String? = null,
    val pairKey: String? = null,
    val phone: String? = null
)

data class SharedQuota(
    val pairKey: String,
    val monthKey: String,
    val totalQuota: Int,
    val usedCount: Int,
    val warnThreshold: Double = 0.80,
    val nightReminderEnabled: Boolean = true
) {
    val remainingCount: Int
        get() = (totalQuota - usedCount).coerceAtLeast(0)

    /** 超出额度的次数（未超限为 0）。 */
    val exceededCount: Int
        get() = (usedCount - totalQuota).coerceAtLeast(0)
}

data class SnackLog(
    val id: String,
    val pairKey: String,
    val userId: String,
    val authorName: String,
    val note: String,
    val monthKey: String,
    val displayTime: String,
    val epochDay: Long,
    val isMine: Boolean,
    val canUndo: Boolean,
    val isUndone: Boolean = false,
    val createdAtMillis: Long = 0L
) {
    /** 具备撤回资格（本人、未撤回）且仍在 10 分钟撤回窗口内。 */
    fun isUndoable(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!canUndo || isUndone || !isMine) return false
        if (createdAtMillis <= 0L) return false
        return nowMillis - createdAtMillis in 0..UNDO_WINDOW_MILLIS
    }

    companion object {
        const val UNDO_WINDOW_MILLIS: Long = 10 * 60 * 1000L
    }
}

/** 体重记录来源：手动填写 / 拍照 OCR 识别。 */
enum class WeightSource {
    MANUAL,
    PHOTO_OCR
}

/**
 * 体重记录：
 * - recordedDate 统一使用 ISO yyyy-MM-dd，便于排序与跨年比较；
 * - userId 表示该条记录归属的人（本人或搭档），双人绑定后彼此可见并实时同步；
 * - source 记录录入方式，拍照识别为 PHOTO_OCR。
 */
data class WeightLog(
    val id: String,
    val userId: String,
    val weightKg: Double,
    val recordedDate: String,
    val note: String = "",
    val source: WeightSource = WeightSource.MANUAL
) {
    val dateLabel: String
        get() = recordedDate.takeLast(5)
}

data class MilestoneBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean
)
