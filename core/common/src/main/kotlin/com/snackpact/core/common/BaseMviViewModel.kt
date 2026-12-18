package com.snackpact.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 通用可复用的 MVI / UDF 基类（纯 Kotlin 版本，不耦合 Android ViewModel，方便跨模块复用与单元测试）。
 *
 * 在 Android 层可由宿主 Delegate 或继承 AndroidX ViewModel 并转发 viewModelScope。
 */
abstract class BaseMviController<S, I, E>(
    initialState: S,
    protected val dispatchers: DispatcherProvider,
    protected val scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.main)
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<S> = _state.asStateFlow()

    private val _effect = MutableSharedFlow<E>(extraBufferCapacity = 32)
    val effect: SharedFlow<E> = _effect.asSharedFlow()

    protected val currentState: S
        get() = _state.value

    abstract fun onIntent(intent: I)

    protected fun updateState(reducer: S.() -> S) {
        _state.update(reducer)
    }

    protected fun emitEffect(event: E) {
        _effect.tryEmit(event)
    }

    protected fun launchSafe(
        onError: (AppError) -> Unit = {},
        block: suspend CoroutineScope.() -> Unit
    ): Job = scope.launch {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(AppError.Unknown(e.message ?: "未知错误", e))
        }
    }
}
