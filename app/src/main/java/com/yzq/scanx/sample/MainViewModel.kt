package com.yzq.scanx.sample

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.model.AnalysisResolutionMode
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanOverlayPreset
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.ScanResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 示例首页 ViewModel：管理全局解码引擎切换、各场景扫码配置生成、最近结果回显与相册多码识图
 */
class MainViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _effects = Channel<MainEffect>(Channel.BUFFERED)
    val effects: Flow<MainEffect> = _effects.receiveAsFlow()

    fun selectEngine(option: SampleEngineOption) {
        _uiState.update { current -> current.copy(engine = option) }
    }

    fun buildDefaultScanConfig(): ScanConfig {
        val engine = _uiState.value.engine
        return ScanConfig.create {
            formats(BarcodeFormat.ALL)
            fullScreenScan(true)
            autoZoomEnabled(true)
            multiCodeSelectionEnabled(true)
            overlayStyle(
                ScanOverlayStyle.Builder()
                    .preset(ScanOverlayPreset.MODERN_BEAM)
                    .build()
            )
            decoderFactoryClassName(engine.factoryClassName)
        }
    }

    fun buildIosTrackingConfig(): ScanConfig {
        val engine = _uiState.value.engine
        return ScanConfig.create {
            formats(BarcodeFormat.ALL)
            fullScreenScan(true)
            autoZoomEnabled(true)
            multiCodeSelectionEnabled(true)
            interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
            overlayStyle(ScanOverlayStyle.iosTrackingPreset())
            decoderFactoryClassName(engine.factoryClassName)
        }
    }

    fun buildOneDBarcodeConfig(): ScanConfig {
        val engine = _uiState.value.engine
        return ScanConfig.create {
            formats(BarcodeFormat.ONE_D)
            fullScreenScan(false)
            autoZoomEnabled(true)
            resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
            oneDStableFrameCount(2)
            overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
            decoderFactoryClassName(engine.factoryClassName)
        }
    }

    fun buildAutoZoomConfig(): ScanConfig {
        val engine = _uiState.value.engine
        return ScanConfig.create {
            formats(BarcodeFormat.ALL)
            fullScreenScan(true)
            autoZoomEnabled(true)
            maxAutoZoomRatio(5.0f)
            doubleTapZoomEnabled(true)
            overlayStyle(
                ScanOverlayStyle.Builder()
                    .preset(ScanOverlayPreset.MODERN_BEAM)
                    .build()
            )
            decoderFactoryClassName(engine.factoryClassName)
        }
    }

    fun onScanResult(result: ScanResult) {
        when (result) {
            is ScanResult.Success -> onBarcodeConfirmed(result.data)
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

    fun onBarcodeConfirmed(data: BarcodeData) {
        val display = data.toSampleResultDisplay(_uiState.value.engine.engineTag)
        _uiState.update { current -> current.copy(result = display) }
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
                onSuccess = { frame ->
                    val display = frame.barcodes.toBatchSampleResultDisplay(engineName)
                    _uiState.update { current -> current.copy(result = display) }
                },
                onFailure = { error ->
                    emitEffect(MainEffect.ShowToastRes(R.string.sample_decode_failed))
                    if (LOG_ENABLE) {
                        Log.w(TAG, "相册图片解码失败: ${error.message}")
                    }
                },
            )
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
