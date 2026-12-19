package com.snackpact.core.data

import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.domain.repository.SnackLogRepository
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import com.snackpact.core.network.SnackLogDto
import com.snackpact.core.network.UserProfileDto
import com.snackpact.core.network.WeightLogDto
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 生产环境 Supabase Auth 实现：
 * - 手机号 + 短信验证码（OTP）登录，首次登录自动创建 users 档案；
 * - 绑定/解绑搭档统一走 security definer RPC，避免客户端直接改写 pair_key；
 * - 监听 sessionStatus，登录态变化时刷新 currentUser。
 */
class SupabaseAuthRepository(
    private val client: SupabaseClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : AuthRepository {

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    override val currentUser: Flow<UserProfile?> = _currentUser.asStateFlow()

    init {
        scope.launch {
            runCatching { client.auth.awaitInitialization() }
            refreshProfile()
            client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> refreshProfile()
                    is SessionStatus.NotAuthenticated -> _currentUser.value = null
                    else -> Unit
                }
            }
        }
    }

    override suspend fun sendOtp(phone: String): AppResult<Unit> = runSupabase {
        client.auth.signInWith(OTP) {
            this.phone = phone.toE164()
            createUser = true
        }
    }

    override suspend fun loginWithPhone(phone: String, otp: String): AppResult<UserProfile> =
        runSupabase {
            client.auth.verifyPhoneOtp(
                type = OtpType.Phone.SMS,
                phone = phone.toE164(),
                token = otp.trim()
            )
            val profile = ensureProfile()
            _currentUser.value = profile
            profile
        }

    override suspend fun bindPartner(inviteCode: String): AppResult<UserProfile> =
        runSupabase {
            client.postgrest.rpc(
                function = "bind_partner",
                parameters = buildJsonObject { put("p_invite_code", inviteCode.trim()) }
            ).decodeAs<UserProfileDto>()
            val profile = refreshProfile() ?: error("绑定后未能读取用户档案")
            _currentUser.value = profile
            profile
        }

    override suspend fun unbindPartner(): AppResult<Unit> = runSupabase {
        client.postgrest.rpc(function = "unbind_partner")
        refreshProfile()?.let { _currentUser.value = it }
        Unit
    }

    override suspend fun updateNickname(nickname: String): AppResult<UserProfile> = runSupabase {
        val uid = requireUserId(client)
        client.from("users").update(
            { set("nickname", nickname.trim()) }
        ) {
            filter { eq("id", uid) }
        }
        val profile = refreshProfile() ?: error("更新昵称后未能读取用户档案")
        _currentUser.value = profile
        profile
    }

    override suspend fun deleteAccount(): AppResult<Unit> = runSupabase {
        client.postgrest.rpc(function = "delete_my_account")
        runCatching { client.auth.signOut() }
        _currentUser.value = null
        Unit
    }

    override suspend fun logout() {
        runCatching { client.auth.signOut() }
        _currentUser.value = null
    }

    private suspend fun ensureProfile(): UserProfile {
        val dto = client.postgrest.rpc(
            function = "ensure_user_profile",
            parameters = buildJsonObject { put("p_nickname", "夜宵契约用户") }
        ).decodeAs<UserProfileDto>()
        return toProfile(dto)
    }

    private suspend fun refreshProfile(): UserProfile? {
        val uid = client.auth.currentUserOrNull()?.id ?: run {
            _currentUser.value = null
            return null
        }
        return runCatching {
            val dto = client.from("users")
                .select { filter { eq("id", uid) } }
                .decodeSingleOrNull<UserProfileDto>()
                ?: return@runCatching null
            toProfile(dto)
        }.getOrNull()?.also { _currentUser.value = it }
    }

    private suspend fun toProfile(dto: UserProfileDto): UserProfile {
        val partnerNickname = dto.partnerId?.let { partnerId ->
            runCatching {
                client.from("users")
                    .select { filter { eq("id", partnerId) } }
                    .decodeSingleOrNull<UserProfileDto>()
                    ?.nickname
            }.getOrNull()
        }
        return UserProfile(
            id = dto.id,
            nickname = dto.nickname,
            inviteCode = dto.inviteCode,
            partnerId = dto.partnerId,
            partnerNickname = partnerNickname,
            pairKey = dto.pairKey,
            phone = client.auth.currentUserOrNull()?.phone
        )
    }

    private fun String.toE164(): String {
        val digits = filter(Char::isDigit)
        return if (startsWith("+")) this else "+86$digits"
    }
}

internal fun requireUserId(client: SupabaseClient): String =
    client.auth.currentUserOrNull()?.id ?: error("登录状态已失效，请重新登录")

internal fun snackLogFromDto(dto: SnackLogDto, currentUserId: String): SnackLog {
    val createdMillis = runCatching { java.time.Instant.parse(dto.createdAt).toEpochMilli() }
        .getOrDefault(0L)
    val epochDay = if (createdMillis > 0L) {
        java.time.Instant.ofEpochMilli(createdMillis)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
            .toEpochDay()
    } else {
        java.time.LocalDate.now().toEpochDay()
    }
    val mine = dto.userId == currentUserId
    return SnackLog(
        id = dto.id,
        pairKey = dto.pairKey,
        userId = dto.userId,
        authorName = dto.authorName,
        note = dto.note,
        monthKey = dto.monthKey,
        displayTime = dto.createdAt.take(16).replace("T", " "),
        epochDay = epochDay,
        isMine = mine,
        canUndo = mine && !dto.isUndone,
        isUndone = dto.isUndone,
        createdAtMillis = createdMillis
    )
}

internal fun weightLogFromDto(dto: WeightLogDto): WeightLog = WeightLog(
    id = dto.id,
    userId = dto.userId,
    weightKg = dto.weightKg,
    recordedDate = dto.recordedDate.take(10),
    note = dto.note,
    source = if (dto.source.equals("photo_ocr", ignoreCase = true)) {
        com.snackpact.core.model.WeightSource.PHOTO_OCR
    } else {
        com.snackpact.core.model.WeightSource.MANUAL
    }
)
