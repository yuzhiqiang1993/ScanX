package com.yzq.scanx.sample

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.scanx.core.decoder.BarcodeContentParser
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.encode.BarcodeOptions
import com.yzq.scanx.core.encode.QrCodeGenerator
import com.yzq.scanx.core.encode.QrCodeOptions
import com.yzq.scanx.core.model.AnalysisResolutionMode
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.ParsedBarcodeContent
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanOverlayPreset
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.ScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 示例首页状态机与异步解码/生码协调者（轻量化 UDF，保持屏幕旋转状态不丢失）
 */
class MainViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _effects = Channel<MainEffect>(Channel.BUFFERED)
    val effects: Flow<MainEffect> = _effects.receiveAsFlow()

    fun selectEngine(option: MainUiState.EngineOption) {
        _uiState.update { current -> current.copy(engine = option) }
    }

    fun selectPreset(option: MainUiState.PresetOption) {
        _uiState.update { current -> current.copy(preset = option) }
    }

    fun setFullScreenScan(enabled: Boolean) {
        _uiState.update { current -> current.copy(fullScreenScan = enabled) }
    }

    fun setAutoZoomEnabled(enabled: Boolean) {
        _uiState.update { current -> current.copy(autoZoomEnabled = enabled) }
    }

    fun setMultiCodeSelectionEnabled(enabled: Boolean) {
        _uiState.update { current -> current.copy(multiCodeSelectionEnabled = enabled) }
    }

    fun buildCurrentScanConfig(): ScanConfig {
        val state = _uiState.value
        val style = resolveOverlayStyle(state.preset)
        val interaction = if (state.preset == MainUiState.PresetOption.IOS) {
            ScanInteractionMode.TAP_TO_CONFIRM
        } else {
            ScanInteractionMode.AUTO_RETURN
        }
        val formats = if (state.preset == MainUiState.PresetOption.ONE_D) {
            BarcodeFormat.ONE_D
        } else {
            BarcodeFormat.ALL
        }
        val resolution = if (state.preset == MainUiState.PresetOption.ONE_D) {
            AnalysisResolutionMode.HIGH_ACCURACY
        } else {
            AnalysisResolutionMode.BALANCED
        }
        return ScanConfig.create {
            formats(formats)
            fullScreenScan(state.fullScreenScan && state.preset != MainUiState.PresetOption.ONE_D)
            autoZoomEnabled(state.autoZoomEnabled)
            multiCodeSelectionEnabled(state.multiCodeSelectionEnabled)
            interactionMode(interaction)
            resolutionMode(resolution)
            overlayStyle(style)
            decoderFactoryClassName(state.engine.factoryClassName)
        }
    }

    fun onScanResult(result: ScanResult) {
        when (result) {
            is ScanResult.Success -> showSingleBarcode(result.data, _uiState.value.engine.engineTag)
            ScanResult.Cancelled -> emitEffect(MainEffect.ShowToastRes(R.string.sample_cancelled))
            is ScanResult.Error -> {
                _uiState.update { current ->
                    current.copy(
                        result = MainUiState.ResultDisplay(
                            formatLabel = "",
                            semanticLabel = "",
                            sourceLabel = "",
                            engineTag = "",
                            content = result.error.toString(),
                            isError = true,
                        )
                    )
                }
            }
        }
    }

    fun onCustomBarcodeConfirmed(data: BarcodeData) {
        showSingleBarcode(data, _uiState.value.engine.engineTag)
    }

    fun decodeGalleryImage(appContext: Context, uri: Uri) {
        val factoryClass = _uiState.value.engine.factoryClassName
        viewModelScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(factoryClass)
            val engineName = decoder.name
            val decoded = try {
                ImageBarcodeDecoder.decodeAll(context = appContext, uri = uri, decoder = decoder)
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error -> Log.e(TAG, "关闭相册解码器失败", error) }
            }
            decoded.fold(
                onSuccess = { frame -> showFrameBarcodes(frame.barcodes, engineName) },
                onFailure = { error ->
                    emitEffect(MainEffect.ShowToastRes(R.string.sample_decode_failed))
                    if (LOG_ENABLE) {
                        Log.w(TAG, "相册图片解码失败: ${error.message}")
                    }
                },
            )
        }
    }

    fun generateSingleCode(
        appContext: Context,
        rawText: String,
        withLogo: Boolean,
        isOneD: Boolean,
    ) {
        val text = rawText.trim()
        if (text.isEmpty()) {
            emitEffect(MainEffect.ShowToastRes(R.string.sample_input_hint))
            return
        }
        viewModelScope.launch {
            val generated = withContext(Dispatchers.Default) {
                if (isOneD) {
                    QrCodeGenerator.generateBarcode(text, BarcodeOptions(format = BarcodeFormat.CODE_128))
                } else {
                    val logo = if (withLogo) {
                        BitmapFactory.decodeResource(appContext.resources, R.mipmap.ic_launcher)
                    } else {
                        null
                    }
                    QrCodeGenerator.generateQrCode(text, QrCodeOptions(sizePx = 560, logo = logo))
                }
            }
            applyGeneratedBitmap(generated)
        }
    }

    fun generateDualQrTestImage(rawText: String, fallbackText: String) {
        val baseText = rawText.trim().ifEmpty { fallbackText }
        viewModelScope.launch {
            val generated = withContext(Dispatchers.Default) {
                val left = QrCodeGenerator.generateQrCode(
                    content = "$baseText#A",
                    options = QrCodeOptions(sizePx = 360, margin = 2),
                ).getOrElse { error -> return@withContext Result.failure(error) }
                val right = QrCodeGenerator.generateQrCode(
                    content = "WIFI:T:WPA;S:ScanXDemo5G;P:12345678;;",
                    options = QrCodeOptions(sizePx = 360, margin = 2),
                ).getOrElse { error -> return@withContext Result.failure(error) }

                val combined = createBitmap(840, 440)
                val canvas = Canvas(combined)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(left, 36f, 40f, null)
                canvas.drawBitmap(right, 444f, 40f, null)
                Result.success(combined)
            }
            applyGeneratedBitmap(generated)
        }
    }

    fun verifyGeneratedPreview(failedPrefix: String) {
        val bitmap = _uiState.value.generatedBitmap ?: return
        val factoryClass = _uiState.value.engine.factoryClassName
        viewModelScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(factoryClass)
            val engineName = decoder.name
            val startNs = System.nanoTime()
            val decoded = try {
                ImageBarcodeDecoder.decodeBitmapAll(bitmap = bitmap, decoder = decoder)
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error -> Log.e(TAG, "关闭自测解码器失败", error) }
            }
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            decoded.fold(
                onSuccess = { frame -> showFrameBarcodes(frame.barcodes, "$engineName · ${costMs}ms") },
                onFailure = { error ->
                    emitEffect(MainEffect.ShowToastText("$failedPrefix ($engineName)"))
                },
            )
        }
    }

    private fun applyGeneratedBitmap(result: Result<Bitmap>) {
        result.fold(
            onSuccess = { bitmap ->
                _uiState.update { current -> current.copy(generatedBitmap = bitmap) }
            },
            onFailure = { error ->
                val message = error.message
                if (message.isNullOrBlank()) {
                    emitEffect(MainEffect.ShowToastRes(R.string.sample_generate_failed))
                } else {
                    emitEffect(MainEffect.ShowToastText(message))
                }
            },
        )
    }

    private fun showFrameBarcodes(barcodes: List<BarcodeData>, engineTag: String) {
        if (barcodes.size == 1) {
            showSingleBarcode(barcodes.first(), engineTag)
            return
        }
        val lines = barcodes.mapIndexed { idx, item ->
            val semantic = parsedTypeLabel(BarcodeContentParser.parse(item.content))
            "${idx + 1}. [${item.format.name}/$semantic] ${item.content}"
        }.joinToString(separator = "\n")
        _uiState.update { current ->
            current.copy(
                result = MainUiState.ResultDisplay(
                    formatLabel = "MULTI(${barcodes.size})",
                    semanticLabel = "BATCH",
                    sourceLabel = barcodes.first().source.name,
                    engineTag = engineTag,
                    content = lines,
                )
            )
        }
    }

    private fun showSingleBarcode(data: BarcodeData, engineTag: String) {
        val semantic = parsedTypeLabel(BarcodeContentParser.parse(data.content))
        _uiState.update { current ->
            current.copy(
                result = MainUiState.ResultDisplay(
                    formatLabel = data.format.name,
                    semanticLabel = semantic,
                    sourceLabel = data.source.name,
                    engineTag = engineTag,
                    content = data.content,
                )
            )
        }
    }

    private fun resolveOverlayStyle(preset: MainUiState.PresetOption): ScanOverlayStyle {
        return when (preset) {
            MainUiState.PresetOption.IOS -> ScanOverlayStyle.iosTrackingPreset()
            MainUiState.PresetOption.ONE_D -> ScanOverlayStyle.oneDBarcodePreset()
            MainUiState.PresetOption.CLASSIC -> ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.CLASSIC_FRAME)
                .frameBorderColor(0x66FFFFFF)
                .build()

            MainUiState.PresetOption.MODERN -> ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.MODERN_BEAM)
                .build()
        }
    }

    private fun parsedTypeLabel(parsed: ParsedBarcodeContent): String {
        return when (parsed) {
            is ParsedBarcodeContent.Url -> "URL"
            is ParsedBarcodeContent.Wifi -> "WI-FI"
            is ParsedBarcodeContent.Email -> "EMAIL"
            is ParsedBarcodeContent.Phone -> "PHONE"
            is ParsedBarcodeContent.Sms -> "SMS"
            is ParsedBarcodeContent.Geo -> "GEO"
            is ParsedBarcodeContent.Contact -> "CONTACT"
            is ParsedBarcodeContent.PlainText -> "TEXT"
        }
    }

    private fun emitEffect(effect: MainEffect) {
        viewModelScope.launch {
            _effects.send(effect)
        }
    }

    companion object {
        private const val TAG = "MainViewModel"
        private val LOG_ENABLE = BuildConfig.DEBUG
    }
}
