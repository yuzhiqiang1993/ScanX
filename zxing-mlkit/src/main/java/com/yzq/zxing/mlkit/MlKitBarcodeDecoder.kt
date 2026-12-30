package com.yzq.zxing.mlkit

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.FrameGeometry
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.BarcodePoint
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanSource
import com.yzq.zxing.core.model.ZxingException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 基于 Google ML Kit Bundled 离线模型的条码解码引擎
 *
 * 无需 Google Play Services，支持国内设备及离线环境，具备极强的倾斜、弱光、远距离扫码能力。
 */
class MlKitBarcodeDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val scannerLock = Any()
    private var cachedFormats: Set<BarcodeFormat>? = null
    private var scanner: BarcodeScanner? = null

    @OptIn(ExperimentalGetImage::class)
    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> {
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
    ): Result<BarcodeData> {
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
    }

    private suspend fun processInputImage(
        inputImage: InputImage,
        request: BarcodeDecodeRequest,
        displayWidth: Int,
        displayHeight: Int,
        source: ScanSource,
    ): Result<BarcodeData> {
        val activeScanner = getOrCreateScanner(request.formats)
        val barcodesResult = awaitProcess(activeScanner, inputImage)
        val barcodes = barcodesResult.getOrElse { error ->
            return Result.failure(error)
        }
        val matched = selectBarcodeInRoi(barcodes, displayWidth, displayHeight, request.roi)
            ?: return Result.failure(ZxingException.NotFound())
        val content = matched.rawValue
        if (content.isNullOrEmpty()) {
            return Result.failure(ZxingException.NotFound())
        }
        val points = matched.cornerPoints
            ?.map { point -> BarcodePoint(point.x.toFloat(), point.y.toFloat()) }
            .orEmpty()
        return Result.success(
            BarcodeData(
                content = content,
                format = matched.format.toUnifiedFormat(),
                rawBytes = matched.rawBytes,
                source = source,
                cornerPoints = points,
            )
        )
    }

    private fun selectBarcodeInRoi(
        barcodes: List<Barcode>,
        displayWidth: Int,
        displayHeight: Int,
        roi: NormalizedRect?,
    ): Barcode? {
        if (barcodes.isEmpty()) {
            return null
        }
        if (roi == null || !roi.isValid()) {
            return barcodes.firstOrNull { barcode -> !barcode.rawValue.isNullOrEmpty() }
        }
        val roiRect = FrameGeometry.computeClampedCropRect(displayWidth, displayHeight, roi)
        return barcodes.firstOrNull { barcode ->
            if (barcode.rawValue.isNullOrEmpty()) {
                return@firstOrNull false
            }
            val box = barcode.boundingBox ?: return@firstOrNull true
            roiRect.contains(box.centerX(), box.centerY())
        }
    }

    private fun getOrCreateScanner(formats: Set<BarcodeFormat>): BarcodeScanner {
        synchronized(scannerLock) {
            val current = scanner
            if (current != null && cachedFormats == formats) {
                return current
            }
            current?.let { oldScanner ->
                runCatching { oldScanner.close() }
                    .onFailure { error ->
                        Log.e(TAG, "重建 ML Kit Scanner 时关闭旧实例失败", error)
                    }
            }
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
