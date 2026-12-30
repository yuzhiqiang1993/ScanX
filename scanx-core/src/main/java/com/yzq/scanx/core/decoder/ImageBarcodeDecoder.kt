package com.yzq.scanx.core.decoder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.yzq.scanx.core.BuildConfig
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.ScanSource
import com.yzq.scanx.core.model.ScanXException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 基于 `ContentResolver` 的现代相册/图片条码识别工具
 *
 * 彻底摒弃 `MediaStore.Images.Media.DATA` 路径反查，原生兼容 Android 10+ 分区存储与 Photo Picker；
 * 自动处理 EXIF 方向旋转，并支持多档分辨率回退以平衡 OOM 风险与密集二维码识别率。
 */
object ImageBarcodeDecoder {

    private const val TAG = "ImageBarcodeDecoder"
    private val LOG_ENABLE = BuildConfig.DEBUG

    private val DECODE_MAX_DIMENSIONS = intArrayOf(1024, 1600)

    /**
     * 解码指定 [uri] 指向的图片中的条码或二维码
     *
     * @param context 上下文
     * @param uri 图片内容 Uri（支持 Photo Picker / MediaStore / FileProvider）
     * @param formats 目标识别码制集合
     * @param tryInverted 是否启用反色码尝试
     * @param decoder 可选指定解码器；为 null 时按注册表默认引擎创建并在本次解码后自动关闭
     */
    suspend fun decode(
        context: Context,
        uri: Uri,
        formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
        tryInverted: Boolean = true,
        decoder: BarcodeDecoder? = null,
    ): Result<BarcodeData> = withContext(Dispatchers.IO) {
        val ownDecoder = decoder == null
        val activeDecoder = decoder ?: BarcodeDecoderRegistry.createDefault()
        val request = BarcodeDecodeRequest(
            formats = formats,
            tryInverted = tryInverted,
            roi = null,
        )
        try {
            decodeWithFallbackDimensions(context.applicationContext, uri, activeDecoder, request)
        } finally {
            if (ownDecoder) {
                runCatching { activeDecoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭临时解码器失败", error)
                    }
            }
        }
    }

    /**
     * 解码指定 [uri] 指向的图片中的全部条码或二维码（支持单图多码返回与位置坐标）
     */
    suspend fun decodeAll(
        context: Context,
        uri: Uri,
        formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
        tryInverted: Boolean = true,
        decoder: BarcodeDecoder? = null,
    ): Result<BarcodeFrameResult> = withContext(Dispatchers.IO) {
        val ownDecoder = decoder == null
        val activeDecoder = decoder ?: BarcodeDecoderRegistry.createDefault()
        val request = BarcodeDecodeRequest(
            formats = formats,
            tryInverted = tryInverted,
            roi = null,
            maxBarcodes = BarcodeDecodeRequest.DEFAULT_MAX_BARCODES,
        )
        try {
            decodeAllWithFallbackDimensions(context.applicationContext, uri, activeDecoder, request)
        } finally {
            if (ownDecoder) {
                runCatching { activeDecoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭临时解码器失败", error)
                    }
            }
        }
    }

    /**
     * 直接解码内存中的 [Bitmap] 并返回首个条码
     */
    suspend fun decodeBitmap(
        bitmap: Bitmap,
        formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
        tryInverted: Boolean = true,
        decoder: BarcodeDecoder? = null,
    ): Result<BarcodeData> = decodeBitmapAll(bitmap, formats, tryInverted, decoder).map { frame ->
        frame.barcodes.first()
    }

    /**
     * 直接解码内存中的 [Bitmap] 中的全部条码
     */
    suspend fun decodeBitmapAll(
        bitmap: Bitmap,
        formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
        tryInverted: Boolean = true,
        decoder: BarcodeDecoder? = null,
    ): Result<BarcodeFrameResult> = withContext(Dispatchers.Default) {
        val ownDecoder = decoder == null
        val activeDecoder = decoder ?: BarcodeDecoderRegistry.createDefault()
        val request = BarcodeDecodeRequest(
            formats = formats,
            tryInverted = tryInverted,
            roi = null,
            maxBarcodes = BarcodeDecodeRequest.DEFAULT_MAX_BARCODES,
        )
        try {
            activeDecoder.decodeBitmapAll(bitmap, request)
                .map { frame ->
                    frame.copy(
                        barcodes = frame.barcodes.map { item -> item.copy(source = ScanSource.GALLERY) }
                    )
                }
        } finally {
            if (ownDecoder) {
                runCatching { activeDecoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭临时解码器失败", error)
                    }
            }
        }
    }

    private suspend fun decodeAllWithFallbackDimensions(
        context: Context,
        uri: Uri,
        decoder: BarcodeDecoder,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> {
        val exifDegrees = readExifRotationDegrees(context, uri)
        var lastError: Throwable = ScanXException.NotFound()

        for (maxDimension in DECODE_MAX_DIMENSIONS) {
            val bitmapResult = loadSampledBitmap(context, uri, maxDimension, exifDegrees)
            val bitmap = bitmapResult.getOrElse { error ->
                return Result.failure(error)
            }
            val decoded = try {
                withContext(Dispatchers.Default) {
                    decoder.decodeBitmapAll(bitmap, request)
                }
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
            if (decoded.isSuccess) {
                return decoded.map { frame ->
                    frame.copy(
                        barcodes = frame.barcodes.map { item -> item.copy(source = ScanSource.GALLERY) }
                    )
                }
            }
            lastError = decoded.exceptionOrNull() ?: ScanXException.NotFound()
            if (LOG_ENABLE) {
                Log.d(TAG, "尺寸上限 $maxDimension 未识别出条码，尝试下一档分辨率")
            }
        }
        return Result.failure(lastError)
    }

    private suspend fun decodeWithFallbackDimensions(
        context: Context,
        uri: Uri,
        decoder: BarcodeDecoder,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> {
        val exifDegrees = readExifRotationDegrees(context, uri)
        var lastError: Throwable = ScanXException.NotFound()

        for (maxDimension in DECODE_MAX_DIMENSIONS) {
            val bitmapResult = loadSampledBitmap(context, uri, maxDimension, exifDegrees)
            val bitmap = bitmapResult.getOrElse { error ->
                return Result.failure(error)
            }
            val decoded = try {
                withContext(Dispatchers.Default) {
                    decoder.decodeBitmap(bitmap, request)
                }
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
            if (decoded.isSuccess) {
                return decoded.map { data -> data.copy(source = ScanSource.GALLERY) }
            }
            lastError = decoded.exceptionOrNull() ?: ScanXException.NotFound()
            if (LOG_ENABLE) {
                Log.d(TAG, "尺寸上限 $maxDimension 未识别出条码，尝试下一档分辨率")
            }
        }
        return Result.failure(lastError)
    }

    private fun loadSampledBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int,
        exifDegrees: Int,
    ): Result<Bitmap> {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsResult = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
        }.onFailure { error ->
            Log.e(TAG, "读取图片尺寸失败: $uri", error)
        }
        if (boundsResult.isFailure) {
            return Result.failure(
                ScanXException.ImageReadFailed("读取图片流失败", boundsResult.exceptionOrNull())
            )
        }
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return Result.failure(ScanXException.ImageReadFailed("无法解析图片尺寸"))
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        }.onFailure { error ->
            Log.e(TAG, "解码图片流失败: $uri", error)
        }.getOrElse { error ->
            return Result.failure(ScanXException.ImageReadFailed("解码图片流失败", error))
        } ?: return Result.failure(ScanXException.ImageReadFailed("图片内容为空或格式不受支持"))

        return Result.success(applyExifRotation(rawBitmap, exifDegrees))
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.onFailure { error ->
            if (LOG_ENABLE) {
                Log.w(TAG, "读取 EXIF 方向信息失败，按 0 度处理: ${error.message}")
            }
        }.getOrDefault(0)
    }

    private fun applyExifRotation(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) {
            return bitmap
        }
        val matrix = Matrix().apply {
            postRotate(degrees.toFloat())
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return rotated
    }

    internal fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        var currentWidth = width
        var currentHeight = height
        while (currentWidth / 2 >= maxDimension || currentHeight / 2 >= maxDimension) {
            currentWidth /= 2
            currentHeight /= 2
            sampleSize *= 2
        }
        return sampleSize
    }
}
