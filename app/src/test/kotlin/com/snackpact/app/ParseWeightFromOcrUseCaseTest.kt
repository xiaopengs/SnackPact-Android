package com.snackpact.app

import com.google.common.truth.Truth.assertThat
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.ParseWeightFromOcrUseCase
import org.junit.Test

class ParseWeightFromOcrUseCaseTest {

    private val parse = ParseWeightFromOcrUseCase()

    private fun weightOf(text: String): Double {
        val result = parse(text)
        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        return (result as AppResult.Success).data.weightKg
    }

    private fun failureMessage(text: String): String {
        val result = parse(text)
        assertThat(result).isInstanceOf(AppResult.Failure::class.java)
        return (result as AppResult.Failure).error.message
    }

    @Test
    fun `parses plain decimal with kg unit`() {
        assertThat(weightOf("62.3kg")).isWithin(1e-6).of(62.3)
        assertThat(weightOf("体重 62.3 KG")).isWithin(1e-6).of(62.3)
        assertThat(weightOf("62.3 公斤")).isWithin(1e-6).of(62.3)
    }

    @Test
    fun `normalizes comma decimal and fullwidth digits`() {
        assertThat(weightOf("62,3")).isWithin(1e-6).of(62.3)
        assertThat(weightOf("６２．３")).isWithin(1e-6).of(62.3)
    }

    @Test
    fun `normalizes seven segment letter confusions`() {
        assertThat(weightOf("6O.4kg")).isWithin(1e-6).of(60.4)
        assertThat(weightOf("I00.2kg")).isWithin(1e-6).of(100.2)
        assertThat(weightOf("S8.Skg")).isWithin(1e-6).of(58.5)
    }

    @Test
    fun `converts jin to kg`() {
        assertThat(weightOf("124斤")).isWithin(1e-6).of(62.0)
    }

    @Test
    fun `prefers candidate with unit and decimal over noise`() {
        // 日期等数字片段不应盖过带单位的真实体重
        assertThat(weightOf("2026-12-18 08:30 体重 62.4kg 电量 88")).isWithin(1e-6).of(62.4)
    }

    @Test
    fun `rejects text without plausible weight`() {
        assertThat(failureMessage("")).contains("未识别到文字")
        assertThat(failureMessage("日期 2026-12-18")).contains("未识别到有效体重")
        assertThat(failureMessage("999kg")).contains("未识别到有效体重")
        assertThat(failureMessage("12.5kg")).contains("未识别到有效体重")
    }
}
