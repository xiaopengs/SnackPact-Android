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
    val pairKey: String? = null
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
        get() = totalQuota - usedCount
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
    val isUndone: Boolean = false
)

data class WeightLog(
    val id: String,
    val userId: String,
    val weightKg: Double,
    val dateLabel: String,
    val note: String = ""
)

data class MilestoneBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean
)
