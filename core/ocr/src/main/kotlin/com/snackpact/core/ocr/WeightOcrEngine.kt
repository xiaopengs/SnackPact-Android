package com.snackpact.core.ocr

import android.graphics.Bitmap
import com.snackpact.core.common.AppResult

/** 拍照识别结果：原始文本、平均置信度与用于界面预览的缩略图。 */
data class OcrTextResult(
    val text: String,
    val meanConfidence: Int,
    val thumbnail: Bitmap? = null
)

/**
 * 体重拍照 OCR 引擎抽象。
 * 默认实现为离线开源的 Tesseract4Android；测试或降级场景可替换为 Fake 实现。
 */
interface WeightOcrEngine {
    /**
     * 识别图片中的文字。
     * @param imageUri content:// 或 file:// 形式的图片地址字符串
     */
    suspend fun recognize(imageUri: String): AppResult<OcrTextResult>
}
