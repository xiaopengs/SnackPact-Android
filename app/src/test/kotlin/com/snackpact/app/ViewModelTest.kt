package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.FakeAuthRepository
import com.snackpact.core.data.FakeQuotaRepository
import com.snackpact.core.data.FakeSnackLogRepository
import com.snackpact.core.data.FakeSnackPactStore
import com.snackpact.core.data.FakeWeightLogRepository
import com.snackpact.core.domain.BuildWeightTrendUseCase
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.domain.ParseWeightFromOcrUseCase
import com.snackpact.core.domain.ReminderScheduler
import com.snackpact.core.domain.TrendRange
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.model.LogFilter
import com.snackpact.core.model.WeightSource
import com.snackpact.core.ocr.OcrTextResult
import com.snackpact.core.ocr.WeightOcrEngine
import com.snackpact.feature.auth.AuthEffect
import com.snackpact.feature.auth.AuthIntent
import com.snackpact.feature.auth.AuthStep
import com.snackpact.feature.auth.AuthViewModel
import com.snackpact.feature.dashboard.DashboardEffect
import com.snackpact.feature.dashboard.DashboardIntent
import com.snackpact.feature.dashboard.DashboardViewModel
import com.snackpact.feature.history.HistoryIntent
import com.snackpact.feature.history.HistoryViewModel
import com.snackpact.feature.settings.SettingsEffect
import com.snackpact.feature.settings.SettingsIntent
import com.snackpact.feature.settings.SettingsViewModel
import com.snackpact.feature.weight.WeightIntent
import com.snackpact.feature.weight.WeightTarget
import com.snackpact.feature.weight.WeightViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class RecordingReminderScheduler : ReminderScheduler {
        val calls = mutableListOf<Boolean>()
        override fun sync(enabled: Boolean) {
            calls += enabled
        }
    }

    private class FakeOcrEngine(
        var result: AppResult<OcrTextResult> = AppResult.Success(OcrTextResult("", 0))
    ) : WeightOcrEngine {
        var lastUri: String? = null
        override suspend fun recognize(imageUri: String): AppResult<OcrTextResult> {
            lastUri = imageUri
            return result
        }
    }

    private fun createWeightViewModel(
        store: FakeSnackPactStore,
        ocrEngine: FakeOcrEngine = FakeOcrEngine()
    ) = WeightViewModel(
        authRepository = FakeAuthRepository(store),
        weightRepository = FakeWeightLogRepository(store),
        validateWeight = ValidateWeightUseCase(todayProvider = { LocalDate.of(2026, 12, 18) }),
        buildWeightTrend = BuildWeightTrendUseCase(),
        parseWeightFromOcr = ParseWeightFromOcrUseCase(),
        ocrEngine = ocrEngine
    )

    @Test
    fun `dashboard loads bound user data and check-in deducts quota`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<DashboardEffect>()
        val vm = DashboardViewModel(
            authRepository = FakeAuthRepository(store),
            quotaRepository = FakeQuotaRepository(store),
            snackLogRepository = FakeSnackLogRepository(store),
            weightLogRepository = FakeWeightLogRepository(store),
            evaluateQuotaStatus = EvaluateQuotaStatusUseCase(),
            calculateStreak = CalculateStreakUseCase()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()

        assertThat(vm.state.value.isBound).isTrue()
        assertThat(vm.state.value.myNickname).isEqualTo("阿哲")
        assertThat(vm.state.value.partnerNickname).isEqualTo("小橘")
        assertThat(vm.state.value.quota.usedCount).isEqualTo(2)
        assertThat(vm.state.value.recentLogs).hasSize(2)
        // 仪表盘只显示「我」的最新体重，不能取到搭档的记录
        assertThat(vm.state.value.latestWeightKg).isEqualTo(62.0)

        vm.onIntent(DashboardIntent.OpenCheckInSheet)
        vm.onIntent(DashboardIntent.NoteChanged("泡面加蛋"))
        vm.onIntent(DashboardIntent.ConfirmCheckIn)
        advanceUntilIdle()

        assertThat(vm.state.value.quota.usedCount).isEqualTo(3)
        assertThat(vm.state.value.showCheckInSheet).isFalse()
        assertThat(vm.state.value.recentLogs.first().note).isEqualTo("泡面加蛋")
        assertThat(store.quotaFlow.value.usedCount).isEqualTo(3)
        assertThat((effects.last() as DashboardEffect.ShowMessage).message).contains("打卡成功")
    }

    @Test
    fun `dashboard shows unbound state after partner is unbound and blocks check-in`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val auth = FakeAuthRepository(store)
        val effects = mutableListOf<DashboardEffect>()
        val vm = DashboardViewModel(
            authRepository = auth,
            quotaRepository = FakeQuotaRepository(store),
            snackLogRepository = FakeSnackLogRepository(store),
            weightLogRepository = FakeWeightLogRepository(store),
            evaluateQuotaStatus = EvaluateQuotaStatusUseCase(),
            calculateStreak = CalculateStreakUseCase()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()
        assertThat(vm.state.value.isBound).isTrue()

        auth.unbindPartner()
        advanceUntilIdle()
        assertThat(vm.state.value.isBound).isFalse()
        assertThat(vm.state.value.recentLogs).isEmpty()

        vm.onIntent(DashboardIntent.ConfirmCheckIn)
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.usedCount).isEqualTo(2)
        assertThat((effects.last() as DashboardEffect.ShowMessage).message).contains("绑定搭档")
    }

    @Test
    fun `dashboard encourage uses partner nickname`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<DashboardEffect>()
        val vm = DashboardViewModel(
            authRepository = FakeAuthRepository(store),
            quotaRepository = FakeQuotaRepository(store),
            snackLogRepository = FakeSnackLogRepository(store),
            weightLogRepository = FakeWeightLogRepository(store),
            evaluateQuotaStatus = EvaluateQuotaStatusUseCase(),
            calculateStreak = CalculateStreakUseCase()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()
        vm.onIntent(DashboardIntent.EncouragePartner)
        advanceUntilIdle()
        assertThat((effects.last() as DashboardEffect.ShowMessage).message).contains("小橘")
    }

    @Test
    fun `history filter switches between all me and partner`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val vm = HistoryViewModel(
            authRepository = FakeAuthRepository(store),
            quotaRepository = FakeQuotaRepository(store),
            snackLogRepository = FakeSnackLogRepository(store)
        )
        advanceUntilIdle()
        assertThat(vm.state.value.filteredLogs).hasSize(2)
        assertThat(vm.state.value.usedCount).isEqualTo(2)
        assertThat(vm.state.value.partnerName).isEqualTo("小橘")

        vm.onIntent(HistoryIntent.SetFilter(LogFilter.ME))
        assertThat(vm.state.value.filteredLogs).hasSize(1)
        assertThat(vm.state.value.filteredLogs.first().isMine).isTrue()

        vm.onIntent(HistoryIntent.SetFilter(LogFilter.PARTNER))
        assertThat(vm.state.value.filteredLogs).hasSize(1)
        assertThat(vm.state.value.filteredLogs.first().isMine).isFalse()
    }

    @Test
    fun `settings adjusts quota, toggles reminder and unbinds partner`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val scheduler = RecordingReminderScheduler()
        val effects = mutableListOf<SettingsEffect>()
        val vm = SettingsViewModel(
            authRepository = FakeAuthRepository(store),
            quotaRepository = FakeQuotaRepository(store),
            validateQuotaConfig = ValidateQuotaConfigUseCase(),
            reminderScheduler = scheduler
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()
        assertThat(vm.state.value.partnerName).isEqualTo("小橘")
        assertThat(vm.state.value.totalQuota).isEqualTo(4)
        assertThat(vm.state.value.nickname).isEqualTo("阿哲")
        assertThat(vm.state.value.phoneMasked).isEqualTo("138****8000")

        vm.onIntent(SettingsIntent.AdjustTotalQuota(1))
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.totalQuota).isEqualTo(5)
        assertThat((effects.last() as SettingsEffect.ShowMessage).message).contains("5")

        // 不能把总额度调到低于本月已用次数
        vm.onIntent(SettingsIntent.AdjustTotalQuota(-10))
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.totalQuota).isEqualTo(5)
        assertThat((effects.last() as SettingsEffect.ShowMessage).message).contains("已使用")

        // 修改昵称
        vm.onIntent(SettingsIntent.OpenEditNickname)
        vm.onIntent(SettingsIntent.NicknameChanged("阿哲Pro"))
        vm.onIntent(SettingsIntent.SubmitNickname)
        advanceUntilIdle()
        assertThat(vm.state.value.nickname).isEqualTo("阿哲Pro")
        assertThat(vm.state.value.showEditNickname).isFalse()
        assertThat(store.userFlow.value?.nickname).isEqualTo("阿哲Pro")

        vm.onIntent(SettingsIntent.OpenEditNickname)
        vm.onIntent(SettingsIntent.NicknameChanged("x"))
        vm.onIntent(SettingsIntent.SubmitNickname)
        advanceUntilIdle()
        assertThat((effects.last() as SettingsEffect.ShowMessage).message).contains("2~16")

        vm.onIntent(SettingsIntent.ToggleNightReminder)
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.nightReminderEnabled).isFalse()
        assertThat(scheduler.calls).containsExactly(false)

        vm.onIntent(SettingsIntent.OpenUnbindDialog)
        advanceUntilIdle()
        assertThat(vm.state.value.showUnbindDialog).isTrue()
        vm.onIntent(SettingsIntent.ConfirmUnbind)
        advanceUntilIdle()
        assertThat(vm.state.value.isBound).isFalse()
        assertThat(store.userFlow.value?.pairKey).isNull()
    }

    @Test
    fun `settings logout and delete account navigate to auth and clear session`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<SettingsEffect>()
        val auth = FakeAuthRepository(store)
        val vm = SettingsViewModel(
            authRepository = auth,
            quotaRepository = FakeQuotaRepository(store),
            validateQuotaConfig = ValidateQuotaConfigUseCase(),
            reminderScheduler = RecordingReminderScheduler()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()

        vm.onIntent(SettingsIntent.OpenLogoutDialog)
        vm.onIntent(SettingsIntent.ConfirmLogout)
        advanceUntilIdle()
        assertThat(store.userFlow.value).isNull()
        assertThat(effects).contains(SettingsEffect.NavigateToAuth)

        // 重新登录后档案仍在（搭档关系保留），再执行注销
        auth.loginWithPhone("13800138000", "684210")
        advanceUntilIdle()
        assertThat(store.userFlow.value?.partnerNickname).isEqualTo("小橘")
        assertThat(store.weightLogsFlow.value).isNotEmpty()

        vm.onIntent(SettingsIntent.OpenDeleteDialog)
        vm.onIntent(SettingsIntent.ConfirmDelete)
        advanceUntilIdle()
        assertThat(store.userFlow.value).isNull()
        assertThat(store.weightLogsFlow.value).isEmpty()
        assertThat(store.snackLogsFlow.value).isEmpty()
        assertThat(effects.filterIsInstance<SettingsEffect.ShowMessage>().last().message).contains("注销")
    }

    @Test
    fun `weight sync shows partner logs and generates trend from logs`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val vm = createWeightViewModel(store)
        advanceUntilIdle()

        // 双人日志均可读取
        assertThat(vm.state.value.myLogs).hasSize(6)
        assertThat(vm.state.value.partnerLogs).hasSize(6)
        assertThat(vm.state.value.isBound).isTrue()
        assertThat(vm.state.value.latestWeightKg).isWithin(1e-6).of(62.0)
        assertThat(vm.state.value.partnerLatestKg).isWithin(1e-6).of(53.9)
        assertThat(vm.state.value.deltaKg!!).isWithin(1e-6).of(-2.2)

        // 默认 30 天窗口：我 5 个点（-1.8 kg），搭档 5 个点（-1.2 kg）
        assertThat(vm.state.value.mySeries.points).hasSize(5)
        assertThat(vm.state.value.mySeries.changeKg!!).isWithin(1e-6).of(-1.8)
        assertThat(vm.state.value.partnerSeries.points).hasSize(5)
        assertThat(vm.state.value.partnerSeries.changeKg!!).isWithin(1e-6).of(-1.2)

        // 7 天窗口：仅保留近 7 天记录，趋势随之重算
        vm.onIntent(WeightIntent.RangeChanged(TrendRange.SEVEN_DAYS))
        advanceUntilIdle()
        assertThat(vm.state.value.mySeries.points).hasSize(1)
        assertThat(vm.state.value.partnerSeries.points).hasSize(2)
        assertThat(vm.state.value.partnerSeries.changeKg!!).isWithin(1e-6).of(-0.3)

        vm.onIntent(WeightIntent.RangeChanged(TrendRange.ALL))
        advanceUntilIdle()
        assertThat(vm.state.value.mySeries.points).hasSize(6)
        assertThat(vm.state.value.mySeries.direction.name).isEqualTo("DOWN")
    }

    @Test
    fun `weight submit validates input and appends sorted record`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<com.snackpact.core.ui.UiEffect>()
        val vm = createWeightViewModel(store)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()

        vm.onIntent(WeightIntent.OpenAddSheet)
        vm.onIntent(WeightIntent.WeightChanged("999"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()
        assertThat(vm.state.value.showAddSheet).isTrue()
        assertThat((effects.last() as com.snackpact.core.ui.UiEffect.ShowMessage).message).contains("20 ~ 250")

        vm.onIntent(WeightIntent.WeightChanged("62.1"))
        vm.onIntent(WeightIntent.DateChanged("12-18"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()
        assertThat(vm.state.value.showAddSheet).isFalse()
        assertThat(vm.state.value.myLogs).hasSize(7)
        assertThat(vm.state.value.latestWeightKg).isWithin(1e-6).of(62.1)
        assertThat(vm.state.value.myLogs.last().recordedDate).isEqualTo("2026-12-18")
        assertThat(vm.state.value.myLogs.last().source).isEqualTo(WeightSource.MANUAL)
        assertThat(vm.state.value.badges.first().unlocked).isTrue()
    }

    @Test
    fun `weight can be recorded for partner and stays visible to both sides`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<com.snackpact.core.ui.UiEffect>()
        val vm = createWeightViewModel(store)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()

        vm.onIntent(WeightIntent.OpenAddSheet)
        vm.onIntent(WeightIntent.TargetChanged(WeightTarget.PARTNER))
        vm.onIntent(WeightIntent.WeightChanged("53.6"))
        vm.onIntent(WeightIntent.DateChanged("12-18"))
        vm.onIntent(WeightIntent.NoteChanged("搭档晚间称重"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()

        assertThat(vm.state.value.showAddSheet).isFalse()
        assertThat(vm.state.value.partnerLogs).hasSize(7)
        assertThat(vm.state.value.partnerLatestKg).isWithin(1e-6).of(53.6)
        val saved = store.weightLogsFlow.value.last()
        assertThat(saved.userId).isEqualTo("u_partner")
        assertThat(saved.note).isEqualTo("搭档晚间称重")
        assertThat((effects.last() as com.snackpact.core.ui.UiEffect.ShowMessage).message).contains("搭档")
    }

    @Test
    fun `weight photo OCR prefills form and records photo source`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val ocrEngine = FakeOcrEngine(AppResult.Success(OcrTextResult("体重 62.4kg", 88, null)))
        val effects = mutableListOf<com.snackpact.core.ui.UiEffect>()
        val vm = createWeightViewModel(store, ocrEngine)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()

        vm.onIntent(WeightIntent.OpenAddSheet)
        vm.onIntent(WeightIntent.RecognizeImage("content://snackpact/test/weight.jpg"))
        advanceUntilIdle()
        assertThat(ocrEngine.lastUri).isEqualTo("content://snackpact/test/weight.jpg")
        assertThat(vm.state.value.weightInput).isEqualTo("62.4")
        assertThat(vm.state.value.source).isEqualTo(WeightSource.PHOTO_OCR)
        assertThat(vm.state.value.ocrNotice).contains("已识别")
        assertThat(vm.state.value.isRecognizing).isFalse()

        vm.onIntent(WeightIntent.DateChanged("12-18"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()
        assertThat(store.weightLogsFlow.value.last().source).isEqualTo(WeightSource.PHOTO_OCR)
        assertThat(store.weightLogsFlow.value.last().weightKg).isWithin(1e-6).of(62.4)
    }

    @Test
    fun `weight photo OCR failure keeps form editable with hint`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val ocrEngine = FakeOcrEngine(AppResult.Success(OcrTextResult("日期 2026-12-18", 40, null)))
        val vm = createWeightViewModel(store, ocrEngine)
        advanceUntilIdle()

        vm.onIntent(WeightIntent.OpenAddSheet)
        vm.onIntent(WeightIntent.RecognizeImage("content://snackpact/test/bad.jpg"))
        advanceUntilIdle()
        assertThat(vm.state.value.weightInput).isEmpty()
        assertThat(vm.state.value.source).isEqualTo(WeightSource.MANUAL)
        assertThat(vm.state.value.ocrNotice).contains("未识别到有效体重")
        assertThat(vm.state.value.isRecognizing).isFalse()
    }

    @Test
    fun `auth validates otp, sets nickname for new account and binds partner`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<AuthEffect>()
        val vm = AuthViewModel(authRepository = FakeAuthRepository(store))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }

        vm.onIntent(AuthIntent.OtpChanged("12"))
        vm.onIntent(AuthIntent.SubmitLogin)
        advanceUntilIdle()
        assertThat(vm.state.value.errorMessage).contains("6 位")
        assertThat(vm.state.value.step).isEqualTo(AuthStep.LOGIN)

        vm.onIntent(AuthIntent.OtpChanged("684210"))
        vm.onIntent(AuthIntent.SendOtp)
        advanceUntilIdle()
        assertThat(effects.any { it is AuthEffect.ShowMessage && it.message.contains("验证码已发送") }).isTrue()

        vm.onIntent(AuthIntent.SubmitLogin)
        advanceUntilIdle()
        // 账号流程第二步：设置昵称
        assertThat(vm.state.value.step).isEqualTo(AuthStep.PROFILE)
        assertThat(vm.state.value.myInviteCode).isEqualTo("SNACK-8842")

        vm.onIntent(AuthIntent.NicknameChanged("x"))
        vm.onIntent(AuthIntent.SubmitProfile)
        advanceUntilIdle()
        assertThat(vm.state.value.errorMessage).contains("2~16")
        assertThat(vm.state.value.step).isEqualTo(AuthStep.PROFILE)

        vm.onIntent(AuthIntent.NicknameChanged("阿哲二号"))
        vm.onIntent(AuthIntent.SubmitProfile)
        advanceUntilIdle()
        assertThat(vm.state.value.step).isEqualTo(AuthStep.BIND_PARTNER)
        assertThat(store.userFlow.value?.nickname).isEqualTo("阿哲二号")

        vm.onIntent(AuthIntent.SubmitBind)
        advanceUntilIdle()
        assertThat(effects).contains(AuthEffect.NavigateHome)
        assertThat(store.userFlow.value?.partnerNickname).isEqualTo("小橘")
    }

    @Test
    fun `auth can skip partner binding after profile setup`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<AuthEffect>()
        val vm = AuthViewModel(authRepository = FakeAuthRepository(store))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        vm.onIntent(AuthIntent.SubmitLogin)
        advanceUntilIdle()
        vm.onIntent(AuthIntent.NicknameChanged("新用户甲"))
        vm.onIntent(AuthIntent.SubmitProfile)
        advanceUntilIdle()
        vm.onIntent(AuthIntent.SkipBind)
        advanceUntilIdle()
        assertThat(effects).contains(AuthEffect.NavigateHome)
    }
}
