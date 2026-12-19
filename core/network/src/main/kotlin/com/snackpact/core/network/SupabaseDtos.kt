package com.snackpact.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserProfileDto(
    val id: String,
    val nickname: String,
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("partner_id") val partnerId: String? = null,
    @SerialName("pair_key") val pairKey: String? = null
)

@Serializable
data class QuotaDto(
    @SerialName("pair_key") val pairKey: String,
    @SerialName("month_key") val monthKey: String,
    @SerialName("total_quota") val totalQuota: Int,
    @SerialName("used_count") val usedCount: Int,
    @SerialName("warn_threshold") val warnThreshold: Double = 0.80,
    @SerialName("night_reminder_enabled") val nightReminderEnabled: Boolean = true
)

@Serializable
data class SnackLogDto(
    val id: String,
    @SerialName("pair_key") val pairKey: String,
    @SerialName("user_id") val userId: String,
    @SerialName("author_name") val authorName: String,
    val note: String,
    @SerialName("month_key") val monthKey: String,
    @SerialName("is_undone") val isUndone: Boolean = false,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class WeightLogDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("weight_kg") val weightKg: Double,
    @SerialName("recorded_date") val recordedDate: String,
    val note: String = "",
    /** manual / photo_ocr */
    val source: String = "manual"
)
