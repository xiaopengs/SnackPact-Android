package com.snackpact.core.ui

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 跨功能模块复用的 MVI / UDF ViewModel 基类：
 * - [state]：不可变 UI 状态快照（StateFlow），Compose 用 collectAsStateWithLifecycle 订阅；
 * - [onIntent]：唯一的事件入口；
 * - [effect]：一次性副作用（Snackbar / 导航），SharedFlow 保证屏幕旋转后不会重复消费。
 */
abstract class MviViewModel<S : Any, I : Any, E : Any>(initialState: S) : ViewModel() {

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<S> = _state.asStateFlow()

    private val _effect = MutableSharedFlow<E>(extraBufferCapacity = 16)
    val effect: SharedFlow<E> = _effect.asSharedFlow()

    protected val currentState: S
        get() = _state.value

    protected fun setState(reducer: S.() -> S) {
        _state.update(reducer)
    }

    protected fun emitEffect(effect: E) {
        _effect.tryEmit(effect)
    }

    abstract fun onIntent(intent: I)
}

/** 通用一次性提示副作用。 */
sealed interface UiEffect {
    data class ShowMessage(val message: String) : UiEffect
}
