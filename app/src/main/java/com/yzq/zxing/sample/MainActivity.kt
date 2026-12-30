package com.yzq.zxing.sample

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.yzq.zxing.core.decoder.BarcodeDecoderRegistry
import com.yzq.zxing.core.decoder.ImageBarcodeDecoder
import com.yzq.zxing.core.decoder.ZxingJavaDecoderFactory
import com.yzq.zxing.core.encode.BarcodeOptions
import com.yzq.zxing.core.encode.QrCodeGenerator
import com.yzq.zxing.core.encode.QrCodeOptions
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ScanResult
import com.yzq.zxing.mlkit.MlKitDecoderFactory
import com.yzq.zxing.sample.databinding.ActivityMainBinding
import com.yzq.zxing.view.ScanBarcodeContract
import com.yzq.zxing.zxingcpp.ZxingCppDecoderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ZXing 3.0 综合示例主页
 *
 * 覆盖：多解码引擎热切换、两行代码全屏扫码、Compose 原生扫码、内嵌 View 连续扫码、
 * Fragment 扫码、Photo Picker 免权限相册识图以及二维码/条码生成与回环解码验证。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var selectedFactoryClassName: String = ZxingCppDecoderFactory::class.java.name
    private var generatedBitmap: Bitmap? = null

    private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
        renderScanResult(result)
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
        initEngineSelector()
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

    private fun initEngineSelector() {
        binding.engineChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedFactoryClassName = when (checkedId) {
                R.id.chipMlKit -> MlKitDecoderFactory::class.java.name
                R.id.chipZxingJava -> ZxingJavaDecoderFactory::class.java.name
                else -> ZxingCppDecoderFactory::class.java.name
            }
        }
    }

    private fun initScanEntries() {
        binding.btnFullScreenScan.setOnClickListener { clickedView ->
            scanLauncher.launch(buildCurrentScanConfig())
        }
        binding.btnComposeScan.setOnClickListener { clickedView ->
            val intent = Intent(this, ComposeScanActivity::class.java).apply {
                putExtra(EXTRA_FACTORY_CLASS, selectedFactoryClassName)
                putExtra(EXTRA_FULL_SCREEN, binding.fullScreenSwitch.isChecked)
            }
            startActivity(intent)
        }
        binding.btnEmbeddedScan.setOnClickListener { clickedView ->
            val intent = Intent(this, EmbeddedViewScanActivity::class.java).apply {
                putExtra(EXTRA_FACTORY_CLASS, selectedFactoryClassName)
                putExtra(EXTRA_FULL_SCREEN, binding.fullScreenSwitch.isChecked)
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
            generateCode(withLogo = false, isOneD = false)
        }
        binding.btnGenerateQrLogo.setOnClickListener { clickedView ->
            generateCode(withLogo = true, isOneD = false)
        }
        binding.btnGenerateBarcode.setOnClickListener { clickedView ->
            generateCode(withLogo = false, isOneD = true)
        }
        binding.btnVerifyDecode.setOnClickListener { clickedView ->
            verifyGeneratedPreview()
        }
    }

    private fun buildCurrentScanConfig(): ScanConfig {
        return ScanConfig.create {
            fullScreenScan(binding.fullScreenSwitch.isChecked)
            decoderFactoryClassName(selectedFactoryClassName)
        }
    }

    private fun renderScanResult(result: ScanResult) {
        when (result) {
            is ScanResult.Success -> {
                showBarcodeData(result.data, selectedEngineLabel())
            }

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
                ImageBarcodeDecoder.decode(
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
                onSuccess = { data -> showBarcodeData(data, engineName) },
                onFailure = { error ->
                    Toast.makeText(this@MainActivity, R.string.sample_decode_failed, Toast.LENGTH_SHORT).show()
                    if (LOG_ENABLE) {
                        Log.w(TAG, "相册图片解码失败: ${error.message}")
                    }
                },
            )
        }
    }

    private fun generateCode(withLogo: Boolean, isOneD: Boolean) {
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
            if (isFinishing || isDestroyed) {
                return@launch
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
    }

    private fun verifyGeneratedPreview() {
        val bitmap = generatedBitmap ?: return
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(selectedFactoryClassName)
            val engineName = decoder.name
            val startNs = System.nanoTime()
            val result = try {
                ImageBarcodeDecoder.decodeBitmap(bitmap = bitmap, decoder = decoder)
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
                onSuccess = { data -> showBarcodeData(data, "$engineName · ${costMs}ms") },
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
        binding.tvResultMeta.isVisible = true
        binding.tvResultMeta.text = getString(
            R.string.sample_result_meta_fmt,
            data.format.name,
            data.source.name,
            engineTag,
        )
        binding.tvResultContent.text = data.content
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

        const val EXTRA_FACTORY_CLASS: String = "extra_factory_class"
        const val EXTRA_FULL_SCREEN: String = "extra_full_screen"
    }
}
