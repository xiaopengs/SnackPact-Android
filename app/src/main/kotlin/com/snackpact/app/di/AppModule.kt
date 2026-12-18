package com.snackpact.app.di

import com.snackpact.app.BuildConfig
import com.snackpact.core.common.DefaultDispatcherProvider
import com.snackpact.core.common.DispatcherProvider
import com.snackpact.core.data.AuthRepository
import com.snackpact.core.data.FakeAuthRepository
import com.snackpact.core.data.FakeQuotaRepository
import com.snackpact.core.data.FakeSnackLogRepository
import com.snackpact.core.data.FakeSnackPactStore
import com.snackpact.core.data.FakeWeightLogRepository
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.data.SnackLogRepository
import com.snackpact.core.data.SupabaseQuotaRepository
import com.snackpact.core.data.SupabaseSnackLogRepository
import com.snackpact.core.data.SupabaseWeightLogRepository
import com.snackpact.core.data.WeightLogRepository
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.network.SupabaseClientFactory
import com.snackpact.core.network.SupabaseConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /**
     * 原型默认开启 Fake 本地实时内存后端；
     * 配置好 local.properties 中的 SUPABASE_URL/ANON_KEY 后改为 false 即可一键切换云端。
     */
    private const val USE_FAKE_BACKEND = true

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
    fun provideAuthRepository(store: FakeSnackPactStore): AuthRepository =
        FakeAuthRepository(store)

    @Provides @Singleton
    fun provideQuotaRepository(
        store: FakeSnackPactStore,
        config: SupabaseConfig
    ): QuotaRepository = if (USE_FAKE_BACKEND || !config.isConfigured) {
        FakeQuotaRepository(store)
    } else {
        SupabaseQuotaRepository(SupabaseClientFactory.create(config))
    }

    @Provides @Singleton
    fun provideSnackLogRepository(
        store: FakeSnackPactStore,
        config: SupabaseConfig
    ): SnackLogRepository = if (USE_FAKE_BACKEND || !config.isConfigured) {
        FakeSnackLogRepository(store)
    } else {
        SupabaseSnackLogRepository(
            client = SupabaseClientFactory.create(config),
            currentUserId = "replace_with_auth_uid",
            currentAuthorName = "我",
            pairKey = "replace_with_pair_key",
            monthKey = "2026-12"
        )
    }

    @Provides @Singleton
    fun provideWeightLogRepository(
        store: FakeSnackPactStore,
        config: SupabaseConfig
    ): WeightLogRepository = if (USE_FAKE_BACKEND || !config.isConfigured) {
        FakeWeightLogRepository(store)
    } else {
        SupabaseWeightLogRepository(
            client = SupabaseClientFactory.create(config),
            currentUserId = "replace_with_auth_uid"
        )
    }

    @Provides fun provideEvaluateQuotaStatusUseCase(): EvaluateQuotaStatusUseCase = EvaluateQuotaStatusUseCase()
    @Provides fun provideCalculateStreakUseCase(): CalculateStreakUseCase = CalculateStreakUseCase()
    @Provides fun provideValidateWeightUseCase(): ValidateWeightUseCase = ValidateWeightUseCase()
    @Provides fun provideValidateQuotaConfigUseCase(): ValidateQuotaConfigUseCase = ValidateQuotaConfigUseCase()
}
