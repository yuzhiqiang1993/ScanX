package com.yzq.scanx.sample

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.encode.BarcodeOptions
import com.yzq.scanx.core.encode.QrCodeGenerator
import com.yzq.scanx.core.encode.QrCodeOptions
import com.yzq.scanx.core.model.BarcodeFormat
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
 * 生码与三引擎多码验码独立页 ViewModel
 */
class GenerateCodeViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(GenerateCodeUiState())
    val uiState: StateFlow<GenerateCodeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<MainEffect>(Channel.BUFFERED)
    val effects: Flow<MainEffect> = _effects.receiveAsFlow()

    fun selectEngine(option: SampleEngineOption) {
        _uiState.update { current -> current.copy(engine = option) }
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
                        ContextCompat.getDrawable(appContext, R.drawable.ic_sample_qr_logo)
                            ?.toBitmap(LOGO_SIZE_PX, LOGO_SIZE_PX)
                    } else {
                        null
                    }
                    QrCodeGenerator.generateQrCode(
                        content = text,
                        options = QrCodeOptions(
                            sizePx = 560,
                            logo = logo,
                            logoRatio = 0.22f,
                            logoCornerRadiusRatio = 0.22f,
                            logoPaddingPx = 8,
                        ),
                    )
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
                onSuccess = { frame ->
                    val display = frame.barcodes.toBatchSampleResultDisplay("$engineName · ${costMs}ms")
                    _uiState.update { current -> current.copy(verifyResult = display) }
                },
                onFailure = { error ->
                    emitEffect(MainEffect.ShowToastText("$failedPrefix ($engineName)"))
                },
            )
        }
    }

    private fun applyGeneratedBitmap(result: Result<Bitmap>) {
        result.fold(
            onSuccess = { bitmap ->
                _uiState.update { current ->
                    current.copy(generatedBitmap = bitmap, verifyResult = null)
                }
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

    private fun emitEffect(effect: MainEffect) {
        viewModelScope.launch {
            _effects.send(effect)
        }
    }

    companion object {
        private const val TAG = "GenerateCodeViewModel"
        private const val LOGO_SIZE_PX = 160
    }
}
