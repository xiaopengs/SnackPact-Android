package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.data.FakeAuthRepository
import com.snackpact.core.data.FakeQuotaRepository
import com.snackpact.core.data.FakeSnackLogRepository
import com.snackpact.core.data.FakeSnackPactStore
import com.snackpact.core.data.FakeWeightLogRepository
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.domain.ReminderScheduler
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.model.LogFilter
import com.snackpact.core.ui.UiEffect
import com.snackpact.feature.auth.AuthEffect
import com.snackpact.feature.auth.AuthIntent
import com.snackpact.feature.auth.AuthStep
import com.snackpact.feature.auth.AuthViewModel
import com.snackpact.feature.dashboard.DashboardEffect
import com.snackpact.feature.dashboard.DashboardIntent
import com.snackpact.feature.dashboard.DashboardViewModel
import com.snackpact.feature.history.HistoryIntent
import com.snackpact.feature.history.HistoryViewModel
import com.snackpact.feature.settings.SettingsIntent
import com.snackpact.feature.settings.SettingsViewModel
import com.snackpact.feature.weight.WeightIntent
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
        val effects = mutableListOf<UiEffect>()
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

        vm.onIntent(SettingsIntent.AdjustTotalQuota(1))
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.totalQuota).isEqualTo(5)
        assertThat((effects.last() as UiEffect.ShowMessage).message).contains("5")

        // 不能把总额度调到低于本月已用次数
        vm.onIntent(SettingsIntent.AdjustTotalQuota(-10))
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.totalQuota).isEqualTo(5)
        assertThat((effects.last() as UiEffect.ShowMessage).message).contains("已使用")

        vm.onIntent(SettingsIntent.ToggleNightReminder)
        advanceUntilIdle()
        assertThat(store.quotaFlow.value.nightReminderEnabled).isFalse()
        assertThat(scheduler.calls).containsExactly(false)

        vm.onIntent(SettingsIntent.OpenUnbindDialog)
        assertThat(vm.state.value.showUnbindDialog).isTrue()
        vm.onIntent(SettingsIntent.ConfirmUnbind)
        advanceUntilIdle()
        assertThat(vm.state.value.isBound).isFalse()
        assertThat(store.userFlow.value?.pairKey).isNull()
    }

    @Test
    fun `weight submit validates input and appends sorted record`() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeSnackPactStore()
        val effects = mutableListOf<UiEffect>()
        val vm = WeightViewModel(
            weightRepository = FakeWeightLogRepository(store),
            validateWeight = ValidateWeightUseCase(todayProvider = { LocalDate.of(2026, 12, 18) })
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effects += it }
        }
        advanceUntilIdle()
        assertThat(vm.state.value.logs).hasSize(5)
        assertThat(vm.state.value.latestWeightKg).isEqualTo(62.4)
        assertThat(vm.state.value.deltaKg).isWithin(1e-6).of(-1.8)

        vm.onIntent(WeightIntent.OpenAddSheet)
        vm.onIntent(WeightIntent.WeightChanged("999"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()
        assertThat(vm.state.value.showAddSheet).isTrue()
        assertThat((effects.last() as UiEffect.ShowMessage).message).contains("20 ~ 250")

        vm.onIntent(WeightIntent.WeightChanged("62.1"))
        vm.onIntent(WeightIntent.DateChanged("12-18"))
        vm.onIntent(WeightIntent.SubmitWeight)
        advanceUntilIdle()
        assertThat(vm.state.value.showAddSheet).isFalse()
        assertThat(vm.state.value.logs).hasSize(6)
        assertThat(vm.state.value.latestWeightKg).isEqualTo(62.1)
        assertThat(vm.state.value.logs.last().recordedDate).isEqualTo("2026-12-18")
        assertThat(vm.state.value.badges.first().unlocked).isTrue()
    }

    @Test
    fun `auth validates otp, logs in and binds partner`() = runTest(mainDispatcherRule.dispatcher) {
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
        assertThat(vm.state.value.step).isEqualTo(AuthStep.BIND_PARTNER)
        assertThat(vm.state.value.myInviteCode).isEqualTo("SNACK-8842")

        vm.onIntent(AuthIntent.SubmitBind)
        advanceUntilIdle()
        assertThat(effects).contains(AuthEffect.NavigateHome)
        assertThat(store.userFlow.value?.partnerNickname).isEqualTo("小橘")
    }
}
