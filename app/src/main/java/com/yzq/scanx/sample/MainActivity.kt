package com.yzq.scanx.sample

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.yzq.scanx.core.decoder.BarcodeContentParser
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.decoder.ZxingJavaDecoderFactory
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
import com.yzq.scanx.mlkit.MlKitDecoderFactory
import com.yzq.scanx.sample.databinding.ActivityMainBinding
import com.yzq.scanx.view.CaptureActivity
import com.yzq.scanx.view.ScanBarcodeContract
import com.yzq.scanx.zxingcpp.ZxingCppDecoderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ScanX 3.0 综合示例主页
 *
 * 覆盖：三解码引擎热切换、4 套视觉预设与 iOS 贴附确认、一维码宽框模式、远距离自动变焦、
 * 多码同屏选择、完全自定义覆盖层、Compose 原生扫码、内嵌 View 连续去重扫码与生码/多码回环验证。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var selectedFactoryClassName: String = ZxingCppDecoderFactory::class.java.name
    private var selectedPresetIndex: Int = PRESET_MODERN
    private var generatedBitmap: Bitmap? = null

    private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
        renderScanResult(result)
    }

    private val customUiLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { activityResult ->
        val data = activityResult.data?.let { intent ->
            IntentCompat.getParcelableExtra(intent, CaptureActivity.EXTRA_BARCODE_DATA, BarcodeData::class.java)
        }
        if (activityResult.resultCode == RESULT_OK && data != null) {
            showBarcodeData(data, selectedEngineLabel())
        }
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            decodeGalleryImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        initSelectors()
        initScanEntries()
        initGeneratorEntries()
    }

    override fun onDestroy() {
        generatedBitmap = null
        super.onDestroy()
    }

    private fun applyWindowInsets() {
        val baseTop = binding.sampleMainContent.paddingTop
        val baseBottom = binding.sampleMainContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.sampleMainRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.sampleMainContent.updatePadding(
                top = baseTop + bars.top,
                bottom = baseBottom + bars.bottom,
            )
            insets
        }
    }

    private fun initSelectors() {
        binding.engineChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedFactoryClassName = when (checkedId) {
                R.id.chipMlKit -> MlKitDecoderFactory::class.java.name
                R.id.chipZxingJava -> ZxingJavaDecoderFactory::class.java.name
                else -> ZxingCppDecoderFactory::class.java.name
            }
        }
        binding.presetChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedPresetIndex = when (checkedId) {
                R.id.chipPresetIos -> PRESET_IOS
                R.id.chipPreset1D -> PRESET_ONE_D
                R.id.chipPresetClassic -> PRESET_CLASSIC
                else -> PRESET_MODERN
            }
        }
    }

    private fun initScanEntries() {
        binding.btnFullScreenScan.setOnClickListener { clickedView ->
            scanLauncher.launch(buildCurrentScanConfig())
        }
        binding.btnCustomUiScan.setOnClickListener { clickedView ->
            val intent = Intent(this, CustomStyledCaptureActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, buildCurrentScanConfig())
            }
            customUiLauncher.launch(intent)
        }
        binding.btnComposeScan.setOnClickListener { clickedView ->
            val intent = Intent(this, ComposeScanActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, buildCurrentScanConfig())
            }
            startActivity(intent)
        }
        binding.btnEmbeddedScan.setOnClickListener { clickedView ->
            val intent = Intent(this, EmbeddedViewScanActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, buildCurrentScanConfig())
            }
            startActivity(intent)
        }
        binding.btnFragmentScan.setOnClickListener { clickedView ->
            val intent = Intent(this, FragmentScanActivity::class.java).apply {
                putExtra(EXTRA_FACTORY_CLASS, selectedFactoryClassName)
                putExtra(EXTRA_FULL_SCREEN, binding.fullScreenSwitch.isChecked)
            }
            startActivity(intent)
        }
        binding.btnGalleryDecode.setOnClickListener { clickedView ->
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    private fun initGeneratorEntries() {
        binding.btnGenerateQr.setOnClickListener { clickedView ->
            generateSingleCode(withLogo = false, isOneD = false)
        }
        binding.btnGenerateQrLogo.setOnClickListener { clickedView ->
            generateSingleCode(withLogo = true, isOneD = false)
        }
        binding.btnGenerateBarcode.setOnClickListener { clickedView ->
            generateSingleCode(withLogo = false, isOneD = true)
        }
        binding.btnGenerateMultiQr.setOnClickListener { clickedView ->
            generateDualQrTestImage()
        }
        binding.btnVerifyDecode.setOnClickListener { clickedView ->
            verifyGeneratedPreview()
        }
    }

    private fun buildCurrentScanConfig(): ScanConfig {
        val style = when (selectedPresetIndex) {
            PRESET_IOS -> ScanOverlayStyle.iosTrackingPreset()
            PRESET_ONE_D -> ScanOverlayStyle.oneDBarcodePreset()
            PRESET_CLASSIC -> ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.CLASSIC_FRAME)
                .frameBorderColor(0x66FFFFFF)
                .build()

            else -> ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.MODERN_BEAM)
                .build()
        }
        val interaction = if (selectedPresetIndex == PRESET_IOS) {
            ScanInteractionMode.TAP_TO_CONFIRM
        } else {
            ScanInteractionMode.AUTO_RETURN
        }
        val formats = if (selectedPresetIndex == PRESET_ONE_D) {
            BarcodeFormat.ONE_D
        } else {
            BarcodeFormat.ALL
        }
        val resolution = if (selectedPresetIndex == PRESET_ONE_D) {
            AnalysisResolutionMode.HIGH_ACCURACY
        } else {
            AnalysisResolutionMode.BALANCED
        }

        return ScanConfig.create {
            formats(formats)
            fullScreenScan(binding.fullScreenSwitch.isChecked && selectedPresetIndex != PRESET_ONE_D)
            autoZoomEnabled(binding.autoZoomSwitch.isChecked)
            multiCodeSelectionEnabled(binding.multiCodeSwitch.isChecked)
            interactionMode(interaction)
            resolutionMode(resolution)
            overlayStyle(style)
            decoderFactoryClassName(selectedFactoryClassName)
        }
    }

    private fun renderScanResult(result: ScanResult) {
        when (result) {
            is ScanResult.Success -> showBarcodeData(result.data, selectedEngineLabel())
            ScanResult.Cancelled -> {
                Toast.makeText(this, R.string.sample_cancelled, Toast.LENGTH_SHORT).show()
            }

            is ScanResult.Error -> {
                binding.tvResultMeta.isVisible = false
                binding.tvResultContent.text = result.error.toString()
            }
        }
    }

    private fun decodeGalleryImage(uri: Uri) {
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(selectedFactoryClassName)
            val engineName = decoder.name
            val decoded = try {
                ImageBarcodeDecoder.decodeAll(
                    context = this@MainActivity,
                    uri = uri,
                    decoder = decoder,
                )
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭相册解码器失败", error)
                    }
            }
            if (isFinishing || isDestroyed) {
                return@launch
            }
            decoded.fold(
                onSuccess = { frame ->
                    if (frame.barcodes.size == 1) {
                        showBarcodeData(frame.barcodes.first(), engineName)
                    } else {
                        showMultiBarcodeSummary(frame.barcodes, engineName)
                    }
                },
                onFailure = { error ->
                    Toast.makeText(this@MainActivity, R.string.sample_decode_failed, Toast.LENGTH_SHORT).show()
                    if (LOG_ENABLE) {
                        Log.w(TAG, "相册图片解码失败: ${error.message}")
                    }
                },
            )
        }
    }

    private fun generateSingleCode(withLogo: Boolean, isOneD: Boolean) {
        val text = binding.etEncodeInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(this, R.string.sample_input_hint, Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                if (isOneD) {
                    QrCodeGenerator.generateBarcode(
                        content = text,
                        options = BarcodeOptions(format = BarcodeFormat.CODE_128),
                    )
                } else {
                    val logo = if (withLogo) {
                        BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
                    } else {
                        null
                    }
                    QrCodeGenerator.generateQrCode(
                        content = text,
                        options = QrCodeOptions(sizePx = 560, logo = logo),
                    )
                }
            }
            showGeneratedBitmapResult(result)
        }
    }

    private fun generateDualQrTestImage() {
        val baseText = binding.etEncodeInput.text?.toString()?.trim().orEmpty()
            .ifEmpty { getString(R.string.sample_default_qr_text) }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                val qrLeft = QrCodeGenerator.generateQrCode(
                    content = "$baseText#A",
                    options = QrCodeOptions(sizePx = 360, margin = 2),
                ).getOrElse { error -> return@withContext Result.failure(error) }
                val qrRight = QrCodeGenerator.generateQrCode(
                    content = "WIFI:T:WPA;S:ScanXDemo5G;P:12345678;;",
                    options = QrCodeOptions(sizePx = 360, margin = 2),
                ).getOrElse { error -> return@withContext Result.failure(error) }

                val combined = createBitmap(840, 440)
                val canvas = Canvas(combined)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(qrLeft, 36f, 40f, null)
                canvas.drawBitmap(qrRight, 444f, 40f, null)
                Result.success(combined)
            }
            showGeneratedBitmapResult(result)
        }
    }

    private fun showGeneratedBitmapResult(result: Result<Bitmap>) {
        if (isFinishing || isDestroyed) {
            return
        }
        result.fold(
            onSuccess = { bitmap ->
                generatedBitmap = bitmap
                binding.ivGeneratedCode.setImageBitmap(bitmap)
                binding.ivGeneratedCode.visibility = View.VISIBLE
                binding.btnVerifyDecode.visibility = View.VISIBLE
            },
            onFailure = { error ->
                Toast.makeText(this@MainActivity, error.message ?: "生成失败", Toast.LENGTH_SHORT).show()
            },
        )
    }

    private fun verifyGeneratedPreview() {
        val bitmap = generatedBitmap ?: return
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(selectedFactoryClassName)
            val engineName = decoder.name
            val startNs = System.nanoTime()
            val result = try {
                ImageBarcodeDecoder.decodeBitmapAll(bitmap = bitmap, decoder = decoder)
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭自测解码器失败", error)
                    }
            }
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            if (isFinishing || isDestroyed) {
                return@launch
            }
            result.fold(
                onSuccess = { frame ->
                    if (frame.barcodes.size == 1) {
                        showBarcodeData(frame.barcodes.first(), "$engineName · ${costMs}ms")
                    } else {
                        showMultiBarcodeSummary(frame.barcodes, "$engineName · ${costMs}ms")
                    }
                },
                onFailure = { error ->
                    Toast.makeText(
                        this@MainActivity,
                        "${getString(R.string.sample_decode_failed)} ($engineName)",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    private fun showBarcodeData(data: BarcodeData, engineTag: String) {
        val parsed = BarcodeContentParser.parse(data.content)
        val semanticType = parsedTypeLabel(parsed)
        binding.tvResultMeta.isVisible = true
        binding.tvResultMeta.text = getString(
            R.string.sample_result_meta_fmt,
            data.format.name,
            semanticType,
            data.source.name,
            engineTag,
        )
        binding.tvResultContent.text = data.content
    }

    private fun showMultiBarcodeSummary(barcodes: List<BarcodeData>, engineTag: String) {
        binding.tvResultMeta.isVisible = true
        binding.tvResultMeta.text = getString(
            R.string.sample_result_meta_fmt,
            "MULTI(${barcodes.size})",
            "BATCH",
            barcodes.first().source.name,
            engineTag,
        )
        binding.tvResultContent.text = barcodes.mapIndexed { idx, item ->
            val semantic = parsedTypeLabel(BarcodeContentParser.parse(item.content))
            "${idx + 1}. [${item.format.name}/$semantic] ${item.content}"
        }.joinToString(separator = "\n")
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

    private fun selectedEngineLabel(): String {
        return when (selectedFactoryClassName) {
            MlKitDecoderFactory::class.java.name -> "mlkit"
            ZxingJavaDecoderFactory::class.java.name -> "zxing-java"
            else -> "zxing-cpp"
        }
    }

    companion object {
        private const val TAG = "SampleMainActivity"
        private val LOG_ENABLE = BuildConfig.DEBUG

        private const val PRESET_MODERN = 0
        private const val PRESET_IOS = 1
        private const val PRESET_ONE_D = 2
        private const val PRESET_CLASSIC = 3

        const val EXTRA_FACTORY_CLASS: String = "extra_factory_class"
        const val EXTRA_FULL_SCREEN: String = "extra_full_screen"
    }
}
