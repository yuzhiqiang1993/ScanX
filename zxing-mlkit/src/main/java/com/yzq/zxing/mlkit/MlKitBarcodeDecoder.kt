package com.yzq.zxing.mlkit

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.FrameGeometry
import com.yzq.zxing.core.decoder.PreviewCoordinateMapper
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.BarcodeFrameResult
import com.yzq.zxing.core.model.BarcodePoint
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanSource
import com.yzq.zxing.core.model.ZxingException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 基于 Google ML Kit Bundled 离线模型的条码解码引擎
 *
 * 无需 Google Play Services，支持单帧多码识别、精准 upright 坐标映射，
 * 并集成 ML Kit 17.3 原生 `ZoomSuggestionOptions` 远距离小码预放大建议能力。
 */
class MlKitBarcodeDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val scannerLock = Any()
    private var cachedFormats: Set<BarcodeFormat>? = null
    private var cachedZoomEnabled: Boolean = false
    private var cachedMaxZoom: Float = BarcodeDecoder.DEFAULT_MAX_ZOOM_RATIO
    private var zoomSuggestionListener: ((Float) -> Unit)? = null
    private var scanner: BarcodeScanner? = null

    override fun setZoomSuggestionListener(
        maxSupportedZoomRatio: Float,
        listener: ((Float) -> Unit)?,
    ) {
        synchronized(scannerLock) {
            val nextEnabled = listener != null
            val nextMax = maxSupportedZoomRatio.coerceAtLeast(1.0f)
            zoomSuggestionListener = listener
            if (cachedZoomEnabled != nextEnabled || cachedMaxZoom != nextMax) {
                cachedZoomEnabled = nextEnabled
                cachedMaxZoom = nextMax
                closeScannerLocked()
            }
        }
    }

    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeAll(imageProxy, request).map { frame ->
        frame.barcodes.first()
    }

    @OptIn(ExperimentalGetImage::class)
    override suspend fun decodeAll(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> {
        val mediaImage = imageProxy.image ?: return Result.failure(ZxingException.NotFound())
        val rotation = FrameGeometry.normalizeRotation(imageProxy.imageInfo.rotationDegrees)
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        val displayWidth = if (rotation == 90 || rotation == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        val displayHeight = if (rotation == 90 || rotation == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }
        return processInputImage(
            inputImage = inputImage,
            request = request,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            source = ScanSource.CAMERA,
        )
    }

    override suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeBitmapAll(bitmap, request).map { frame ->
        frame.barcodes.first()
    }

    override suspend fun decodeBitmapAll(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            return Result.failure(ZxingException.InvalidArgument("位图尺寸无效"))
        }
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return processInputImage(
            inputImage = inputImage,
            request = request,
            displayWidth = bitmap.width,
            displayHeight = bitmap.height,
            source = ScanSource.GALLERY,
        )
    }

    override fun close() {
        synchronized(scannerLock) {
            zoomSuggestionListener = null
            closeScannerLocked()
        }
    }

    private fun closeScannerLocked() {
        val active = scanner
        scanner = null
        cachedFormats = null
        if (active != null) {
            runCatching { active.close() }
                .onFailure { error ->
                    Log.e(TAG, "关闭 ML Kit BarcodeScanner 失败", error)
                }
        }
    }

    private suspend fun processInputImage(
        inputImage: InputImage,
        request: BarcodeDecodeRequest,
        displayWidth: Int,
        displayHeight: Int,
        source: ScanSource,
    ): Result<BarcodeFrameResult> {
        val activeScanner = getOrCreateScanner(request.formats)
        val barcodesResult = awaitProcess(activeScanner, inputImage)
        val rawBarcodes = barcodesResult.getOrElse { error ->
            return Result.failure(error)
        }
        val filtered = filterBarcodesInRoi(rawBarcodes, displayWidth, displayHeight, request.roi)
            .take(request.maxBarcodes.coerceAtLeast(1))
        val mapped = filtered.mapNotNull { barcode ->
            barcode.toBarcodeData(displayWidth, displayHeight, source)
        }
        if (mapped.isEmpty()) {
            return Result.failure(ZxingException.NotFound())
        }
        return Result.success(BarcodeFrameResult(mapped, displayWidth, displayHeight))
    }

    private fun filterBarcodesInRoi(
        barcodes: List<Barcode>,
        displayWidth: Int,
        displayHeight: Int,
        roi: NormalizedRect?,
    ): List<Barcode> {
        if (barcodes.isEmpty()) {
            return emptyList()
        }
        val nonEmpty = barcodes.filter { barcode -> !barcode.rawValue.isNullOrEmpty() }
        if (roi == null || !roi.isValid()) {
            return nonEmpty
        }
        val roiRect = FrameGeometry.computeClampedCropRect(displayWidth, displayHeight, roi)
        return nonEmpty.filter { barcode ->
            val box = barcode.boundingBox ?: return@filter true
            roiRect.contains(box.centerX(), box.centerY())
        }
    }

    private fun Barcode.toBarcodeData(
        displayWidth: Int,
        displayHeight: Int,
        source: ScanSource,
    ): BarcodeData? {
        val content = rawValue
        if (content.isNullOrEmpty()) {
            return null
        }
        val pixelPoints = extractPixelPoints()
        val geometry = PreviewCoordinateMapper.buildNormalizedGeometry(
            pixelPoints = pixelPoints,
            uprightWidth = displayWidth,
            uprightHeight = displayHeight,
        )
        return BarcodeData(
            content = content,
            format = format.toUnifiedFormat(),
            rawBytes = rawBytes,
            source = source,
            cornerPoints = pixelPoints,
            boundingBox = geometry.first,
            normalizedCornerPoints = geometry.second,
        )
    }

    private fun Barcode.extractPixelPoints(): List<BarcodePoint> {
        val corners = cornerPoints
        if (corners != null && corners.isNotEmpty()) {
            return corners.map { point -> BarcodePoint(point.x.toFloat(), point.y.toFloat()) }
        }
        val box = boundingBox ?: return emptyList()
        return listOf(
            BarcodePoint(box.left.toFloat(), box.top.toFloat()),
            BarcodePoint(box.right.toFloat(), box.top.toFloat()),
            BarcodePoint(box.right.toFloat(), box.bottom.toFloat()),
            BarcodePoint(box.left.toFloat(), box.bottom.toFloat()),
        )
    }

    private fun getOrCreateScanner(formats: Set<BarcodeFormat>): BarcodeScanner {
        synchronized(scannerLock) {
            val current = scanner
            if (current != null && cachedFormats == formats) {
                return current
            }
            closeScannerLocked()
            val options = buildScannerOptions(formats)
            val created = BarcodeScanning.getClient(options)
            scanner = created
            cachedFormats = formats
            return created
        }
    }

    private fun buildScannerOptions(formats: Set<BarcodeFormat>): BarcodeScannerOptions {
        val mlkitFormats = formats.mapNotNull { format -> format.toMlKitFormat() }.distinct()
        val builder = BarcodeScannerOptions.Builder()
        if (mlkitFormats.isEmpty()) {
            builder.setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
        } else {
            val first = mlkitFormats.first()
            val rest = mlkitFormats.drop(1).toIntArray()
            builder.setBarcodeFormats(first, *rest)
        }
        if (cachedZoomEnabled && zoomSuggestionListener != null) {
            val zoomOptions = ZoomSuggestionOptions.Builder { suggestedZoomRatio ->
                val activeListener = zoomSuggestionListener
                if (activeListener != null) {
                    activeListener.invoke(suggestedZoomRatio)
                    true
                } else {
                    false
                }
            }
                .setMaxSupportedZoomRatio(cachedMaxZoom)
                .build()
            builder.setZoomSuggestionOptions(zoomOptions)
        }
        return builder.build()
    }

    private suspend fun awaitProcess(
        activeScanner: BarcodeScanner,
        inputImage: InputImage,
    ): Result<List<Barcode>> = suspendCancellableCoroutine { continuation ->
        activeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                if (continuation.isActive) {
                    continuation.resume(Result.success(barcodes))
                }
            }
            .addOnFailureListener { error ->
                Log.e(TAG, "ML Kit 条码识别执行失败", error)
                if (continuation.isActive) {
                    continuation.resume(
                        Result.failure(ZxingException.ImageReadFailed("ML Kit 识别失败", error))
                    )
                }
            }
            .addOnCanceledListener {
                if (continuation.isActive) {
                    continuation.resume(Result.failure(ZxingException.NotFound("ML Kit 识别任务已取消")))
                }
            }
    }

    private fun BarcodeFormat.toMlKitFormat(): Int? {
        return when (this) {
            BarcodeFormat.QR_CODE -> Barcode.FORMAT_QR_CODE
            BarcodeFormat.DATA_MATRIX -> Barcode.FORMAT_DATA_MATRIX
            BarcodeFormat.AZTEC -> Barcode.FORMAT_AZTEC
            BarcodeFormat.PDF_417 -> Barcode.FORMAT_PDF417
            BarcodeFormat.EAN_13 -> Barcode.FORMAT_EAN_13
            BarcodeFormat.EAN_8 -> Barcode.FORMAT_EAN_8
            BarcodeFormat.UPC_A -> Barcode.FORMAT_UPC_A
            BarcodeFormat.UPC_E -> Barcode.FORMAT_UPC_E
            BarcodeFormat.CODE_128 -> Barcode.FORMAT_CODE_128
            BarcodeFormat.CODE_39 -> Barcode.FORMAT_CODE_39
            BarcodeFormat.CODE_93 -> Barcode.FORMAT_CODE_93
            BarcodeFormat.ITF -> Barcode.FORMAT_ITF
            BarcodeFormat.CODABAR -> Barcode.FORMAT_CODABAR
            BarcodeFormat.RSS_14,
            BarcodeFormat.RSS_EXPANDED,
            BarcodeFormat.UNKNOWN -> null
        }
    }

    private fun Int.toUnifiedFormat(): BarcodeFormat {
        return when (this) {
            Barcode.FORMAT_QR_CODE -> BarcodeFormat.QR_CODE
            Barcode.FORMAT_DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
            Barcode.FORMAT_AZTEC -> BarcodeFormat.AZTEC
            Barcode.FORMAT_PDF417 -> BarcodeFormat.PDF_417
            Barcode.FORMAT_EAN_13 -> BarcodeFormat.EAN_13
            Barcode.FORMAT_EAN_8 -> BarcodeFormat.EAN_8
            Barcode.FORMAT_UPC_A -> BarcodeFormat.UPC_A
            Barcode.FORMAT_UPC_E -> BarcodeFormat.UPC_E
            Barcode.FORMAT_CODE_128 -> BarcodeFormat.CODE_128
            Barcode.FORMAT_CODE_39 -> BarcodeFormat.CODE_39
            Barcode.FORMAT_CODE_93 -> BarcodeFormat.CODE_93
            Barcode.FORMAT_ITF -> BarcodeFormat.ITF
            Barcode.FORMAT_CODABAR -> BarcodeFormat.CODABAR
            else -> BarcodeFormat.UNKNOWN
        }
    }

    companion object {
        private const val TAG = "MlKitBarcodeDecoder"
        const val ENGINE_ID: String = "mlkit"
    }
}
