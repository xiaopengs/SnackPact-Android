package com.snackpact.core.data

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import io.github.jan.supabase.exceptions.BadRequestRestException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.NotFoundRestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.exceptions.UnauthorizedRestException
import kotlinx.coroutines.CancellationException

/**
 * 统一捕获 Supabase / Ktor 异常并映射为语义化 AppError，
 * 避免原始异常信息直接透传到 UI。
 */
internal suspend fun <T> runSupabase(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: UnauthorizedRestException) {
    AppResult.Failure(AppError.Unauthorized(cause = e))
} catch (e: NotFoundRestException) {
    AppResult.Failure(AppError.NotFound())
} catch (e: BadRequestRestException) {
    AppResult.Failure(AppError.Validation(e.message ?: "请求参数有误"))
} catch (e: RestException) {
    when {
        e.message?.contains("invalid_invite_code") == true ->
            AppResult.Failure(AppError.Validation("邀请码无效，请核对后重试"))
        e.message?.contains("already_bound") == true ->
            AppResult.Failure(AppError.Conflict("你已绑定搭档，请先解绑后再操作"))
        e.message?.contains("partner_already_bound") == true ->
            AppResult.Failure(AppError.Conflict("对方已绑定其他搭档"))
        e.message?.contains("forbidden") == true ->
            AppResult.Failure(AppError.Unauthorized("无权访问该搭档的数据"))
        else -> AppResult.Failure(AppError.Conflict(e.message ?: "服务端拒绝了本次操作，请刷新后重试"))
    }
} catch (e: HttpRequestException) {
    AppResult.Failure(AppError.Network(cause = e))
} catch (e: IllegalStateException) {
    if (e.message?.contains("登录") == true) {
        AppResult.Failure(AppError.Unauthorized(cause = e))
    } else {
        AppResult.Failure(AppError.Unknown(e.message ?: "操作失败，请稍后重试", e))
    }
} catch (e: Exception) {
    val message = e.message.orEmpty()
    if (message.contains("timeout", ignoreCase = true) ||
        message.contains("unable to resolve host", ignoreCase = true) ||
        message.contains("failed to connect", ignoreCase = true)
    ) {
        AppResult.Failure(AppError.Network(cause = e))
    } else {
        AppResult.Failure(AppError.Unknown(message.ifBlank { "操作失败，请稍后重试" }, e))
    }
}
