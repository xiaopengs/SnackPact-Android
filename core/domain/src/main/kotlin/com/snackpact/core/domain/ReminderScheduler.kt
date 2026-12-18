package com.snackpact.core.domain

/** 夜间防破戒提醒的调度抽象，由 app 层用 WorkManager 实现。 */
interface ReminderScheduler {
    fun sync(enabled: Boolean)
}
