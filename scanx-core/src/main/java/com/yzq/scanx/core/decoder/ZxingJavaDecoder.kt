package com.yzq.scanx.core.decoder

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result as ZxingRawResult
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.BarcodePoint
import com.yzq.scanx.core.model.LuminanceFrame
import com.yzq.scanx.core.model.ScanSource
import com.yzq.scanx.core.model.ScanXException
import java.util.EnumMap

/**
 * 基于 `com.google.zxing:core` 的默认纯 Java 解码引擎
 *
 * 特点：
 * - 零 native 体积、全平台兼容；
 * - 内置 ROI 防越界钳位、缓冲区复用与反色码兜底识别；
 * - 支持单帧多码识别（`GenericMultipleBarcodeReader`）与一维码 0° / 90° 双方向快速尝试。
 */
class ZxingJavaDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val decodeLock = Any()
    private val reader = MultiFormatReader()
    private val multiReader = GenericMultipleBarcodeReader(reader)
    private var cachedFormats: Set<BarcodeFormat>? = null
    private var cachedHints: Map<DecodeHintType, Any> = emptyMap()
    private var yBuffer: ByteArray? = null
    private var rotatedBuffer: ByteArray? = null
    private var secondaryRotatedBuffer: ByteArray? = null

    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeAll(imageProxy, request).map { frameResult ->
        frameResult.barcodes.first()
    }

    override suspend fun decodeAll(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> = synchronized(decodeLock) {
        val rawFrame = FrameGeometry.extractLuminancePlane(imageProxy, yBuffer)
        yBuffer = rawFrame.data
        decodeLuminanceAll(rawFrame, request, ScanSource.CAMERA)
    }

    /**
     * 解码单帧灰度亮度数据并返回首个条码（供单测或无 CameraX 场景直接调用）
     */
    fun decodeLuminance(
        frame: LuminanceFrame,
        request: BarcodeDecodeRequest,
        source: ScanSource = ScanSource.CAMERA,
    ): Result<BarcodeData> = decodeLuminanceAll(frame, request, source).map { frameResult ->
        frameResult.barcodes.first()
    }

    /**
     * 解码单帧灰度亮度数据中的全部条码（带 upright 归一化坐标与一维码双方向支持）
     */
    fun decodeLuminanceAll(
        frame: LuminanceFrame,
        request: BarcodeDecodeRequest,
        source: ScanSource = ScanSource.CAMERA,
    ): Result<BarcodeFrameResult> = synchronized(decodeLock) {
        val upright = FrameGeometry.rotateLuminance(frame, frame.rotationDegrees, rotatedBuffer)
        if (upright.data !== frame.data) {
            rotatedBuffer = upright.data
        }
        val crop = FrameGeometry.computeClampedCropRect(upright.width, upright.height, request.roi)
        if (crop.width() <= 0 || crop.height() <= 0) {
            return Result.failure(ScanXException.NotFound())
        }

        applyHintsIfNeeded(request.formats)
        val primaryBarcodes = decodePrimaryRegion(upright, crop, request, source)
        if (primaryBarcodes.isNotEmpty()) {
            return Result.success(BarcodeFrameResult(primaryBarcodes, upright.width, upright.height))
        }
        if (shouldTryOrthogonalOneD(request)) {
            val orthoBarcodes = decodeOrthogonalOneD(upright, request, source)
            if (orthoBarcodes.isNotEmpty()) {
                return Result.success(BarcodeFrameResult(orthoBarcodes, upright.width, upright.height))
            }
        }
        return Result.failure(ScanXException.NotFound())
    }

    private fun decodePrimaryRegion(
        upright: LuminanceFrame,
        crop: Rect,
        request: BarcodeDecodeRequest,
        source: ScanSource,
    ): List<BarcodeData> {
        val primarySource = PlanarYUVLuminanceSource(
            upright.data,
            upright.width,
            upright.height,
            crop.left,
            crop.top,
            crop.width(),
            crop.height(),
            false,
        )
        return decodeRawList(primarySource, request).map { raw ->
            raw.toBarcodeData(
                source = source,
                offsetX = crop.left.toFloat(),
                offsetY = crop.top.toFloat(),
                uprightWidth = upright.width,
                uprightHeight = upright.height,
            )
        }
    }

    private fun decodeOrthogonalOneD(
        upright: LuminanceFrame,
        request: BarcodeDecodeRequest,
        source: ScanSource,
    ): List<BarcodeData> {
        val rotated90 = FrameGeometry.rotateLuminance(upright, 90, secondaryRotatedBuffer)
        secondaryRotatedBuffer = rotated90.data
        val orthoSource = PlanarYUVLuminanceSource(
            rotated90.data,
            rotated90.width,
            rotated90.height,
            0,
            0,
            rotated90.width,
            rotated90.height,
            false,
        )
        return decodeRawList(orthoSource, request).map { raw ->
            raw.toBarcodeDataFromRotated90(
                source = source,
                uprightWidth = upright.width,
                uprightHeight = upright.height,
            )
        }
    }

    override suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeBitmapAll(bitmap, request).map { frameResult ->
        frameResult.barcodes.first()
    }

    override suspend fun decodeBitmapAll(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> = synchronized(decodeLock) {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return Result.failure(ScanXException.InvalidArgument("位图尺寸无效: ${width}x${height}"))
        }
        applyHintsIfNeeded(request.formats)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val primaryBarcodes = decodeBitmapPixels(pixels, width, height, request)
        if (primaryBarcodes.isNotEmpty()) {
            return Result.success(BarcodeFrameResult(primaryBarcodes, width, height))
        }
        if (shouldTryOrthogonalOneD(request)) {
            val orthoBarcodes = decodeOrthogonalBitmapOneD(pixels, width, height, request)
            if (orthoBarcodes.isNotEmpty()) {
                return Result.success(BarcodeFrameResult(orthoBarcodes, width, height))
            }
        }
        Result.failure(ScanXException.NotFound())
    }

    private fun decodeBitmapPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        request: BarcodeDecodeRequest,
    ): List<BarcodeData> {
        val luminanceSource = RGBLuminanceSource(width, height, pixels)
        return decodeRawList(luminanceSource, request).map { raw ->
            raw.toBarcodeData(
                source = ScanSource.GALLERY,
                offsetX = 0f,
                offsetY = 0f,
                uprightWidth = width,
                uprightHeight = height,
            )
        }
    }

    private fun decodeOrthogonalBitmapOneD(
        pixels: IntArray,
        width: Int,
        height: Int,
        request: BarcodeDecodeRequest,
    ): List<BarcodeData> {
        val rotated = rotatePixels90(pixels, width, height)
        val rotatedSource = RGBLuminanceSource(height, width, rotated)
        return decodeRawList(rotatedSource, request).map { raw ->
            raw.toBarcodeDataFromRotated90(
                source = ScanSource.GALLERY,
                uprightWidth = width,
                uprightHeight = height,
            )
        }
    }

    private fun rotatePixels90(pixels: IntArray, width: Int, height: Int): IntArray {
        val output = IntArray(pixels.size)
        for (y in 0 until height) {
            val srcRow = y * width
            val dstCol = height - 1 - y
            for (x in 0 until width) {
                output[x * height + dstCol] = pixels[srcRow + x]
            }
        }
        return output
    }

    private fun decodeRawList(
        luminanceSource: LuminanceSource,
        request: BarcodeDecodeRequest,
    ): List<ZxingRawResult> {
        val primary = decodeSingleOrMultiple(luminanceSource, request.maxBarcodes)
        if (primary.isNotEmpty()) {
            return primary
        }
        if (request.tryInverted) {
            val inverted = decodeSingleOrMultiple(luminanceSource.invert(), request.maxBarcodes)
            if (inverted.isNotEmpty()) {
                return inverted
            }
        }
        return emptyList()
    }

    private fun decodeSingleOrMultiple(
        luminanceSource: LuminanceSource,
        maxBarcodes: Int,
    ): List<ZxingRawResult> {
        val hybridBitmap = BinaryBitmap(HybridBinarizer(luminanceSource))
        if (maxBarcodes > 1) {
            val multiHybrid = decodeMultipleSafe(hybridBitmap, maxBarcodes)
            if (multiHybrid.isNotEmpty()) {
                return multiHybrid
            }
        } else {
            val singleHybrid = decodeSingleSafe(hybridBitmap)
            if (singleHybrid != null) {
                return listOf(singleHybrid)
            }
        }

        val globalBitmap = BinaryBitmap(GlobalHistogramBinarizer(luminanceSource))
        val fallbackSingle = decodeSingleSafe(globalBitmap)
        return if (fallbackSingle != null) {
            listOf(fallbackSingle)
        } else {
            emptyList()
        }
    }

    private fun decodeMultipleSafe(
        binaryBitmap: BinaryBitmap,
        maxBarcodes: Int,
    ): List<ZxingRawResult> {
        return try {
            multiReader.decodeMultiple(binaryBitmap, cachedHints)
                .filterNotNull()
                .distinctBy { item -> "${item.barcodeFormat}:${item.text}" }
                .take(maxBarcodes)
        } catch (ignored: ReaderException) {
            emptyList()
        } finally {
            reader.reset()
        }
    }

    private fun decodeSingleSafe(binaryBitmap: BinaryBitmap): ZxingRawResult? {
        return try {
            reader.decodeWithState(binaryBitmap)
        } catch (ignored: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }

    private fun shouldTryOrthogonalOneD(request: BarcodeDecodeRequest): Boolean {
        if (!request.enableOneDMultiOrientation) {
            return false
        }
        return request.formats.any { format -> format in BarcodeFormat.ONE_D }
    }

    private fun applyHintsIfNeeded(formats: Set<BarcodeFormat>) {
        if (cachedFormats == formats) {
            return
        }
        val mapped = formats.mapNotNull { item -> item.toZxingFormat() }
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        if (mapped.isNotEmpty()) {
            hints[DecodeHintType.POSSIBLE_FORMATS] = mapped
        }
        hints[DecodeHintType.CHARACTER_SET] = CHARSET_UTF8
        hints[DecodeHintType.TRY_HARDER] = true
        reader.setHints(hints)
        cachedHints = hints
        cachedFormats = formats
    }

    private fun ZxingRawResult.toBarcodeData(
        source: ScanSource,
        offsetX: Float,
        offsetY: Float,
        uprightWidth: Int,
        uprightHeight: Int,
    ): BarcodeData {
        val points = resultPoints
            ?.filterNotNull()
            ?.map { point -> BarcodePoint(point.x + offsetX, point.y + offsetY) }
            .orEmpty()
        val geometry = PreviewCoordinateMapper.buildNormalizedGeometry(
            pixelPoints = points,
            uprightWidth = uprightWidth,
            uprightHeight = uprightHeight,
        )
        return BarcodeData(
            content = text,
            format = barcodeFormat.toUnifiedFormat(),
            rawBytes = rawBytes,
            source = source,
            cornerPoints = points,
            boundingBox = geometry.first,
            normalizedCornerPoints = geometry.second,
        )
    }

    private fun ZxingRawResult.toBarcodeDataFromRotated90(
        source: ScanSource,
        uprightWidth: Int,
        uprightHeight: Int,
    ): BarcodeData {
        // 顺时针 90° 映射为 (x', y') = (uprightH - 1 - y, x)，逆变换回 upright 为 (x, y) = (y', uprightH - 1 - x')
        val points = resultPoints
            ?.filterNotNull()
            ?.map { point ->
                BarcodePoint(
                    x = point.y.coerceIn(0f, uprightWidth.toFloat()),
                    y = (uprightHeight - 1f - point.x).coerceIn(0f, uprightHeight.toFloat()),
                )
            }
            .orEmpty()
        val geometry = PreviewCoordinateMapper.buildNormalizedGeometry(
            pixelPoints = points,
            uprightWidth = uprightWidth,
            uprightHeight = uprightHeight,
        )
        return BarcodeData(
            content = text,
            format = barcodeFormat.toUnifiedFormat(),
            rawBytes = rawBytes,
            source = source,
            cornerPoints = points,
            boundingBox = geometry.first,
            normalizedCornerPoints = geometry.second,
        )
    }

    companion object {
        const val ENGINE_ID: String = "zxing-java"
        private const val CHARSET_UTF8: String = "UTF-8"

        internal fun BarcodeFormat.toZxingFormat(): com.google.zxing.BarcodeFormat? {
            return when (this) {
                BarcodeFormat.QR_CODE -> com.google.zxing.BarcodeFormat.QR_CODE
                BarcodeFormat.DATA_MATRIX -> com.google.zxing.BarcodeFormat.DATA_MATRIX
                BarcodeFormat.AZTEC -> com.google.zxing.BarcodeFormat.AZTEC
                BarcodeFormat.PDF_417 -> com.google.zxing.BarcodeFormat.PDF_417
                BarcodeFormat.EAN_13 -> com.google.zxing.BarcodeFormat.EAN_13
                BarcodeFormat.EAN_8 -> com.google.zxing.BarcodeFormat.EAN_8
                BarcodeFormat.UPC_A -> com.google.zxing.BarcodeFormat.UPC_A
                BarcodeFormat.UPC_E -> com.google.zxing.BarcodeFormat.UPC_E
                BarcodeFormat.CODE_128 -> com.google.zxing.BarcodeFormat.CODE_128
                BarcodeFormat.CODE_39 -> com.google.zxing.BarcodeFormat.CODE_39
                BarcodeFormat.CODE_93 -> com.google.zxing.BarcodeFormat.CODE_93
                BarcodeFormat.ITF -> com.google.zxing.BarcodeFormat.ITF
                BarcodeFormat.CODABAR -> com.google.zxing.BarcodeFormat.CODABAR
                BarcodeFormat.RSS_14 -> com.google.zxing.BarcodeFormat.RSS_14
                BarcodeFormat.RSS_EXPANDED -> com.google.zxing.BarcodeFormat.RSS_EXPANDED
                BarcodeFormat.UNKNOWN -> null
            }
        }

        internal fun com.google.zxing.BarcodeFormat.toUnifiedFormat(): BarcodeFormat {
            return when (this) {
                com.google.zxing.BarcodeFormat.QR_CODE -> BarcodeFormat.QR_CODE
                com.google.zxing.BarcodeFormat.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
                com.google.zxing.BarcodeFormat.AZTEC -> BarcodeFormat.AZTEC
                com.google.zxing.BarcodeFormat.PDF_417 -> BarcodeFormat.PDF_417
                com.google.zxing.BarcodeFormat.EAN_13 -> BarcodeFormat.EAN_13
                com.google.zxing.BarcodeFormat.EAN_8 -> BarcodeFormat.EAN_8
                com.google.zxing.BarcodeFormat.UPC_A -> BarcodeFormat.UPC_A
                com.google.zxing.BarcodeFormat.UPC_E -> BarcodeFormat.UPC_E
                com.google.zxing.BarcodeFormat.CODE_128 -> BarcodeFormat.CODE_128
                com.google.zxing.BarcodeFormat.CODE_39 -> BarcodeFormat.CODE_39
                com.google.zxing.BarcodeFormat.CODE_93 -> BarcodeFormat.CODE_93
                com.google.zxing.BarcodeFormat.ITF -> BarcodeFormat.ITF
                com.google.zxing.BarcodeFormat.CODABAR -> BarcodeFormat.CODABAR
                com.google.zxing.BarcodeFormat.RSS_14 -> BarcodeFormat.RSS_14
                com.google.zxing.BarcodeFormat.RSS_EXPANDED -> BarcodeFormat.RSS_EXPANDED
                else -> BarcodeFormat.UNKNOWN
            }
        }
    }
}
