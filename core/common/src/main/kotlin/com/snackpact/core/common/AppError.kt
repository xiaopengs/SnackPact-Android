package com.snackpact.core.common

/**
 * 通用可复用的应用级错误语义模型。
 * 将底层异常（网络超时、Supabase Auth/Postgrest 异常、校验失败等）归一化，避免向 UI 泄漏实现细节。
 */
sealed class AppError(open val message: String, open val cause: Throwable? = null) {
    data class Network(
        override val message: String = "网络连接异常，请检查网络后重试",
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class Unauthorized(
        override val message: String = "登录状态已失效，请重新登录",
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class Validation(
        override val message: String
    ) : AppError(message)

    data class NotFound(
        override val message: String = "目标数据不存在"
    ) : AppError(message)

    data class Conflict(
        override val message: String = "数据状态冲突，请刷新后重试"
    ) : AppError(message)

    data class Unknown(
        override val message: String = "操作失败，请稍后重试",
        override val cause: Throwable? = null
    ) : AppError(message, cause)
}
