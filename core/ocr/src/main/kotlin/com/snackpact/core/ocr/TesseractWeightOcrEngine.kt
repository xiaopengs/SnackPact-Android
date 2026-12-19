package com.snackpact.core.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 基于 Tesseract4Android（Apache-2.0）的离线体重 OCR：
 * - 体积策略：仅打包 `tessdata_fast/eng.traineddata`（约 4 MB），识别时用数字白名单约束输出；
 * - 预处理：按需下采样到最长边 ≤ 1600px、按 EXIF 纠正方向、灰度 + 对比度增强，降低本地识别耗时与内存占用；
 * - 线程安全：TessBaseAPI 非线程安全，使用 Mutex 串行化识别；语言包首次使用时从 assets 复制到应用私有目录；
 * - 离线：不依赖网络与第三方云服务，无 API Key，不存在上传图片的隐私风险。
 */
class TesseractWeightOcrEngine(
    private val context: Context
) : WeightOcrEngine {

    private val mutex = Mutex()

    @Volatile
    private var tess: TessBaseAPI? = null

    override suspend fun recognize(imageUri: String): AppResult<OcrTextResult> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val thumbnail: Bitmap?
            val processed: Bitmap
            try {
                val decoded = decodeBitmap(imageUri)
                    ?: return@withLock AppResult.Failure(
                        AppError.Validation("无法读取图片，请重新拍照或从相册选择")
                    )
                thumbnail = createThumbnail(decoded)
                processed = preprocess(decoded)
                if (processed !== decoded) decoded.recycle()
            } catch (t: Throwable) {
                return@withLock AppResult.Failure(AppError.Validation("图片解析失败，请换一张清晰的体重秤照片"))
            }

            try {
                val engine = try {
                    ensureEngine()
                } catch (t: Throwable) {
                    return@withLock AppResult.Failure(
                        AppError.Unknown("OCR 引擎初始化失败，请重试或手动输入体重", t)
                    )
                }
                engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
                // 只保留数字、小数分隔符与 kg 单位，减少形近汉字/标点干扰
                engine.setVariable("tessedit_char_whitelist", "0123456789.,kgKG")
                engine.setImage(processed)
                val text = engine.getUTF8Text().orEmpty().trim()
                val confidence = runCatching { engine.meanConfidence() }.getOrDefault(0)
                // 清除上一张图的识别上下文，避免影响下一次识别
                runCatching { engine.clear() }
                AppResult.Success(
                    OcrTextResult(text = text, meanConfidence = confidence, thumbnail = thumbnail)
                )
            } catch (t: Throwable) {
                AppResult.Failure(AppError.Unknown("体重识别失败，请重试或手动输入", t))
            } finally {
                if (!processed.isRecycled) processed.recycle()
            }
        }
    }

    private fun ensureEngine(): TessBaseAPI =
        tess ?: synchronized(this) {
            tess ?: createEngine().also { tess = it }
        }

    private fun createEngine(): TessBaseAPI {
        val dataPath = File(context.filesDir, "tesseract")
        ensureTrainedData(dataPath)
        val api = TessBaseAPI()
        val ok = api.init(dataPath.absolutePath, "eng")
        if (!ok) {
            runCatching { api.recycle() }
            error("Tesseract init failed: missing eng.traineddata")
        }
        return api
    }

    /** 首次使用（或资源更新后）将 eng.traineddata 从 assets 复制到 filesDir/tesseract/tessdata。 */
    private fun ensureTrainedData(dataPath: File) {
        val targetDir = File(dataPath, "tessdata").apply { mkdirs() }
        val target = File(targetDir, TRAINED_DATA_NAME)
        val expectedSize = runCatching {
            context.assets.open("tessdata/$TRAINED_DATA_NAME").use { it.available().toLong() }
        }.getOrDefault(-1L)
        if (target.exists() && (expectedSize <= 0L || target.length() == expectedSize)) return
        context.assets.open("tessdata/$TRAINED_DATA_NAME").use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
    }

    private fun decodeBitmap(imageUri: String): Bitmap? {
        val uri = Uri.parse(imageUri)
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_DECODE_DIMENSION || bounds.outHeight / sampleSize > MAX_DECODE_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        return applyExifOrientation(uri, decoded)
    }

    private fun applyExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also { rotated ->
                if (rotated !== bitmap) bitmap.recycle()
            }
        }.getOrDefault(bitmap)
    }

    /** 灰度化 + 对比度增强，突出秤面数码管与背景的明暗差。 */
    private fun preprocess(source: Bitmap): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        val scaled = if (maxSide > MAX_OCR_DIMENSION) {
            val ratio = MAX_OCR_DIMENSION.toFloat() / maxSide
            Bitmap.createScaledBitmap(
                source,
                (source.width * ratio).toInt().coerceAtLeast(1),
                (source.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
        val output = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val grayscale = ColorMatrix().apply { setSaturation(0f) }
        val contrast = CONTRAST
        val translate = (1f - contrast) * 128f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayscale.postConcat(contrastMatrix)
        paint.colorFilter = ColorMatrixColorFilter(grayscale)
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        if (scaled !== source) scaled.recycle()
        return output
    }

    private fun createThumbnail(source: Bitmap): Bitmap? = runCatching {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= THUMBNAIL_DIMENSION) return@runCatching source.copy(Bitmap.Config.ARGB_8888, false)
        val ratio = THUMBNAIL_DIMENSION.toFloat() / maxSide
        Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }.getOrNull()

    companion object {
        private const val TRAINED_DATA_NAME = "eng.traineddata"
        private const val MAX_DECODE_DIMENSION = 1600
        private const val MAX_OCR_DIMENSION = 1400
        private const val THUMBNAIL_DIMENSION = 480
        private const val CONTRAST = 1.6f
    }
}
