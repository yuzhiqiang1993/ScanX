package com.yzq.scanx.core.encode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import androidx.annotation.ColorInt
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.yzq.scanx.core.decoder.ZxingJavaDecoder.Companion.toZxingFormat
import com.yzq.scanx.core.model.ScanXException
import java.util.EnumMap

/**
 * 二维码与一维条码生成器
 *
 * 默认保留安全静区白边，并通过 Canvas 高质量抗锯齿合成居中圆角 Logo，避免逐像素跨 JNI 取色与边缘锯齿。
 */
object QrCodeGenerator {

    private const val TAG = "QrCodeGenerator"
    private const val CHARSET_UTF8 = "UTF-8"
    private const val MAX_BITMAP_SIZE_PX = 4096

    /**
     * 生成二维码位图
     *
     * @param content 编码文本内容，不能为空白
     * @param options 尺寸、边距、配色与 Logo 配置
     */
    @JvmStatic
    @JvmOverloads
    fun generateQrCode(
        content: String,
        options: QrCodeOptions = QrCodeOptions(),
    ): Result<Bitmap> {
        val validationError = validateQrOptions(content, options)
        if (validationError != null) {
            return Result.failure(validationError)
        }
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.CHARACTER_SET, CHARSET_UTF8)
            put(EncodeHintType.ERROR_CORRECTION, options.errorCorrectionLevel.zxingLevel)
            put(EncodeHintType.MARGIN, options.margin)
        }
        val matrix = runCatching {
            MultiFormatWriter().encode(
                content,
                com.google.zxing.BarcodeFormat.QR_CODE,
                options.sizePx,
                options.sizePx,
                hints,
            )
        }.onFailure { error ->
            Log.e(TAG, "生成二维码矩阵失败", error)
        }.getOrElse { error ->
            return Result.failure(ScanXException.EncodeFailed("二维码编码失败", error))
        }

        val qrBitmap = renderBitMatrix(matrix, options.foregroundColor, options.backgroundColor)
        val logo = options.logo
        if (logo != null && !logo.isRecycled && logo.width > 0 && logo.height > 0) {
            drawLogoOnCenter(qrBitmap, logo, options)
        }
        return Result.success(qrBitmap)
    }

    /**
     * 生成指定码制的一维条码位图（如 CODE_128、EAN_13）
     *
     * @param content 编码文本
     * @param options 条码格式、尺寸与配色参数
     */
    @JvmStatic
    @JvmOverloads
    fun generateBarcode(
        content: String,
        options: BarcodeOptions = BarcodeOptions(),
    ): Result<Bitmap> {
        if (content.isBlank()) {
            return Result.failure(ScanXException.InvalidArgument("条码内容不能为空"))
        }
        val widthPx = options.widthPx
        val heightPx = options.heightPx
        if (widthPx <= 0 || heightPx <= 0 || widthPx > MAX_BITMAP_SIZE_PX || heightPx > MAX_BITMAP_SIZE_PX) {
            return Result.failure(ScanXException.InvalidArgument("条码尺寸超出范围: ${widthPx}x${heightPx}"))
        }
        val zxingFormat = options.format.toZxingFormat() ?: return Result.failure(
            ScanXException.InvalidArgument("不支持生成的码制: ${options.format}")
        )
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.CHARACTER_SET, CHARSET_UTF8)
            put(EncodeHintType.MARGIN, 4)
        }
        val matrix = runCatching {
            MultiFormatWriter().encode(content, zxingFormat, widthPx, heightPx, hints)
        }.onFailure { error ->
            Log.e(TAG, "生成条码矩阵失败: format=${options.format}", error)
        }.getOrElse { error ->
            return Result.failure(ScanXException.EncodeFailed("条码编码失败", error))
        }
        return Result.success(renderBitMatrix(matrix, options.foregroundColor, options.backgroundColor))
    }

    private fun validateQrOptions(content: String, options: QrCodeOptions): ScanXException.InvalidArgument? {
        if (content.isBlank()) {
            return ScanXException.InvalidArgument("二维码内容不能为空")
        }
        if (options.sizePx <= 0 || options.sizePx > MAX_BITMAP_SIZE_PX) {
            return ScanXException.InvalidArgument("二维码尺寸必须在 1..$MAX_BITMAP_SIZE_PX 之间")
        }
        if (options.margin < 0) {
            return ScanXException.InvalidArgument("静区边距不能为负数")
        }
        if (options.logo != null && options.logoRatio !in QrCodeOptions.MIN_LOGO_RATIO..QrCodeOptions.MAX_LOGO_RATIO) {
            return ScanXException.InvalidArgument(
                "Logo 比例须在 ${QrCodeOptions.MIN_LOGO_RATIO}..${QrCodeOptions.MAX_LOGO_RATIO} 之间"
            )
        }
        return null
    }

    private fun renderBitMatrix(
        matrix: BitMatrix,
        @ColorInt foregroundColor: Int,
        @ColorInt backgroundColor: Int,
    ): Bitmap {
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) {
                    foregroundColor
                } else {
                    backgroundColor
                }
            }
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }

    private fun drawLogoOnCenter(
        qrBitmap: Bitmap,
        logo: Bitmap,
        options: QrCodeOptions,
    ) {
        val canvas = Canvas(qrBitmap)
        val maxLogoSize = (qrBitmap.width * options.logoRatio).coerceAtLeast(1f)
        val scale = minOf(maxLogoSize / logo.width.toFloat(), maxLogoSize / logo.height.toFloat())
        val drawWidth = logo.width * scale
        val drawHeight = logo.height * scale
        val left = (qrBitmap.width - drawWidth) / 2f
        val top = (qrBitmap.height - drawHeight) / 2f
        val logoRect = RectF(left, top, left + drawWidth, top + drawHeight)

        val padding = options.logoPaddingPx.coerceAtLeast(0).toFloat()
        val containerRect = RectF(
            logoRect.left - padding,
            logoRect.top - padding,
            logoRect.right + padding,
            logoRect.bottom + padding,
        )
        val cornerRatio = options.logoCornerRadiusRatio.coerceIn(0f, 0.5f)
        val containerRadius = minOf(containerRect.width(), containerRect.height()) * cornerRatio
        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = options.backgroundColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(containerRect, containerRadius, containerRadius, backgroundPaint)

        val logoRadius = minOf(logoRect.width(), logoRect.height()) * cornerRatio
        val clipPath = Path().apply {
            addRoundRect(logoRect, logoRadius, logoRadius, Path.Direction.CW)
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(logo, Rect(0, 0, logo.width, logo.height), logoRect, bitmapPaint)
        canvas.restoreToCount(saveCount)
    }
}
