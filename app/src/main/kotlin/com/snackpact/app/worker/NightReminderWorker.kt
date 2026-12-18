package com.snackpact.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.snackpact.app.MainActivity
import com.snackpact.core.domain.ReminderScheduler
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** 夜间提醒开关的本地持久化（与云端 quotas.night_reminder_enabled 保持同步写入）。 */
object NightReminderPrefs {
    private const val PREFS_NAME = "night_reminder_prefs"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }
}

class NightReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!NightReminderPrefs.isEnabled(context)) return Result.success()
        if (!hasNotificationPermission(context)) return Result.success()
        showNotification(
            context = context,
            title = "21:30 防破戒提醒",
            body = "熬过睡前这一小时，明早称重你会感谢现在的自己！"
        )
        return Result.success()
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun showNotification(context: Context, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = CHANNEL_ID
        val channel = NotificationChannel(
            channelId,
            "夜间防破戒提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "每天 21:30 提醒你守住睡前最后一道防线"
        }
        manager.createNotificationChannel(channel)
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "night_snack_reminder"
        const val NOTIFICATION_ID = 1001
        const val WORK_NAME = "daily_night_reminder"
        const val REMINDER_HOUR = 21
        const val REMINDER_MINUTE = 30
    }
}

object NightReminderScheduler {
    private val REMINDER_TIME: LocalTime = LocalTime.of(
        NightReminderWorker.REMINDER_HOUR,
        NightReminderWorker.REMINDER_MINUTE
    )

    /** App 启动时调用：按用户开关恢复/取消定时任务。 */
    fun scheduleDailyReminder(context: Context) {
        sync(context, NightReminderPrefs.isEnabled(context))
    }

    fun sync(context: Context, enabled: Boolean) {
        NightReminderPrefs.setEnabled(context, enabled)
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(NightReminderWorker.WORK_NAME)
            return
        }
        val initialDelay = millisUntilNextReminder(ZonedDateTime.now(), REMINDER_TIME)
        val request = PeriodicWorkRequestBuilder<NightReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            NightReminderWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** 计算距离下一个 21:30 的毫秒数；若今天 21:30 已过则顺延到明天。 */
    internal fun millisUntilNextReminder(now: ZonedDateTime, target: LocalTime): Long {
        var next = now.withHour(target.hour).withMinute(target.minute).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis()
    }
}

/** Hilt 绑定实现：设置页切换开关时同步 WorkManager 与本地偏好。 */
class WorkManagerReminderScheduler @Inject constructor(
    private val context: Context
) : ReminderScheduler {
    override fun sync(enabled: Boolean) {
        NightReminderScheduler.sync(context, enabled)
    }
}
