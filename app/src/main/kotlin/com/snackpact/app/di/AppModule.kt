package com.snackpact.app.di

import android.content.Context
import com.snackpact.app.BuildConfig
import com.snackpact.app.worker.WorkManagerReminderScheduler
import com.snackpact.core.common.DefaultDispatcherProvider
import com.snackpact.core.common.DispatcherProvider
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.data.FakeAuthRepository
import com.snackpact.core.data.FakeQuotaRepository
import com.snackpact.core.data.FakeSnackLogRepository
import com.snackpact.core.data.FakeSnackPactStore
import com.snackpact.core.data.FakeWeightLogRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.domain.repository.SnackLogRepository
import com.snackpact.core.data.SupabaseAuthRepository
import com.snackpact.core.data.SupabaseQuotaRepository
import com.snackpact.core.data.SupabaseSnackLogRepository
import com.snackpact.core.data.SupabaseWeightLogRepository
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.BuildWeightTrendUseCase
import com.snackpact.core.domain.ParseWeightFromOcrUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.ReminderScheduler
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.network.SupabaseClientFactory
import com.snackpact.core.network.SupabaseConfig
import com.snackpact.core.ocr.TesseractWeightOcrEngine
import com.snackpact.core.ocr.WeightOcrEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import javax.inject.Singleton

/**
 * SupabaseClient 持有器：整个 App 只创建一个 SupabaseClient 实例（共享 Ktor 引擎、Auth 会话与 Realtime 连接）。
 * 未配置 Supabase 或开启 Fake 模式时为 null，不产生任何网络资源开销。
 */
class SupabaseClientHolder(config: SupabaseConfig, useFakeBackend: Boolean) {
    val client: SupabaseClient? = if (!useFakeBackend && config.isConfigured) {
        SupabaseClientFactory.create(config)
    } else {
        null
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /**
     * 默认使用本地 Fake 原型后端；
     * 在 local.properties 中配置 SUPABASE_URL / SUPABASE_ANON_KEY 并设置 USE_FAKE_BACKEND=false 后切换真实云端。
     */
    private val useFakeBackend: Boolean get() = BuildConfig.USE_FAKE_BACKEND

    @Provides @Singleton
    fun provideDispatchers(): DispatcherProvider = DefaultDispatcherProvider()

    @Provides @Singleton
    fun provideFakeStore(): FakeSnackPactStore = FakeSnackPactStore()

    @Provides @Singleton
    fun provideSupabaseConfig(): SupabaseConfig = SupabaseConfig(
        url = BuildConfig.SUPABASE_URL,
        anonKey = BuildConfig.SUPABASE_ANON_KEY
    )

    @Provides @Singleton
    fun provideSupabaseClientHolder(config: SupabaseConfig): SupabaseClientHolder =
        SupabaseClientHolder(config, useFakeBackend)

    @Provides @Singleton
    fun provideAuthRepository(
        store: FakeSnackPactStore,
        holder: SupabaseClientHolder
    ): AuthRepository = holder.client?.let(::SupabaseAuthRepository) ?: FakeAuthRepository(store)

    @Provides @Singleton
    fun provideQuotaRepository(
        store: FakeSnackPactStore,
        holder: SupabaseClientHolder
    ): QuotaRepository = holder.client?.let(::SupabaseQuotaRepository) ?: FakeQuotaRepository(store)

    @Provides @Singleton
    fun provideSnackLogRepository(
        store: FakeSnackPactStore,
        holder: SupabaseClientHolder
    ): SnackLogRepository = holder.client?.let(::SupabaseSnackLogRepository) ?: FakeSnackLogRepository(store)

    @Provides @Singleton
    fun provideWeightLogRepository(
        store: FakeSnackPactStore,
        holder: SupabaseClientHolder
    ): WeightLogRepository = holder.client?.let(::SupabaseWeightLogRepository) ?: FakeWeightLogRepository(store)

    @Provides @Singleton
    fun provideReminderScheduler(@ApplicationContext context: Context): ReminderScheduler =
        WorkManagerReminderScheduler(context)

    /** 离线开源 OCR 引擎：Tesseract4Android，仅打包 eng 数字识别语言包。 */
    @Provides @Singleton
    fun provideWeightOcrEngine(@ApplicationContext context: Context): WeightOcrEngine =
        TesseractWeightOcrEngine(context)

    @Provides fun provideEvaluateQuotaStatusUseCase(): EvaluateQuotaStatusUseCase = EvaluateQuotaStatusUseCase()
    @Provides fun provideCalculateStreakUseCase(): CalculateStreakUseCase = CalculateStreakUseCase()
    @Provides fun provideValidateWeightUseCase(): ValidateWeightUseCase = ValidateWeightUseCase()
    @Provides fun provideValidateQuotaConfigUseCase(): ValidateQuotaConfigUseCase = ValidateQuotaConfigUseCase()
    @Provides fun provideBuildWeightTrendUseCase(): BuildWeightTrendUseCase = BuildWeightTrendUseCase()
    @Provides fun provideParseWeightFromOcrUseCase(): ParseWeightFromOcrUseCase = ParseWeightFromOcrUseCase()
}
