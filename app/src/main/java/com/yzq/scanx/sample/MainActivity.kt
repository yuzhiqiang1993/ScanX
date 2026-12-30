package com.yzq.scanx.sample

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.sample.databinding.ActivityMainBinding
import com.yzq.scanx.view.CaptureActivity
import com.yzq.scanx.view.ScanBarcodeContract
import kotlinx.coroutines.launch

/**
 * ScanX 3.0 综合示例首页（单向状态驱动，仅负责事件派发与状态渲染）
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
        viewModel.onScanResult(result)
    }

    private val customUiLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { activityResult ->
        val data = activityResult.data?.let { intent ->
            IntentCompat.getParcelableExtra(intent, CaptureActivity.EXTRA_BARCODE_DATA, BarcodeData::class.java)
        }
        if (activityResult.resultCode == RESULT_OK && data != null) {
            viewModel.onCustomBarcodeConfirmed(data)
        }
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.decodeGalleryImage(applicationContext, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        bindControls()
        observeStateAndEffects()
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

    private fun bindControls() {
        bindSelectors()
        bindScanEntries()
        bindGeneratorEntries()
        binding.btnCopyResult.setOnClickListener { clickedView ->
            copyLatestResult()
        }
    }

    private fun bindSelectors() {
        binding.engineChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val option = when (checkedId) {
                R.id.chipMlKit -> MainUiState.EngineOption.ML_KIT
                R.id.chipZxingJava -> MainUiState.EngineOption.ZXING_JAVA
                else -> MainUiState.EngineOption.ZXING_CPP
            }
            viewModel.selectEngine(option)
        }
        binding.presetChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val option = when (checkedId) {
                R.id.chipPresetIos -> MainUiState.PresetOption.IOS
                R.id.chipPreset1D -> MainUiState.PresetOption.ONE_D
                R.id.chipPresetClassic -> MainUiState.PresetOption.CLASSIC
                else -> MainUiState.PresetOption.MODERN
            }
            viewModel.selectPreset(option)
        }
        binding.fullScreenSwitch.setOnCheckedChangeListener { button, isChecked ->
            viewModel.setFullScreenScan(isChecked)
        }
        binding.autoZoomSwitch.setOnCheckedChangeListener { button, isChecked ->
            viewModel.setAutoZoomEnabled(isChecked)
        }
        binding.multiCodeSwitch.setOnCheckedChangeListener { button, isChecked ->
            viewModel.setMultiCodeSelectionEnabled(isChecked)
        }
    }

    private fun bindScanEntries() {
        binding.btnFullScreenScan.setOnClickListener { clickedView ->
            scanLauncher.launch(viewModel.buildCurrentScanConfig())
        }
        binding.btnCustomUiScan.setOnClickListener { clickedView ->
            val intent = Intent(this, CustomStyledCaptureActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, viewModel.buildCurrentScanConfig())
            }
            customUiLauncher.launch(intent)
        }
        binding.btnComposeScan.setOnClickListener { clickedView ->
            val intent = Intent(this, ComposeScanActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, viewModel.buildCurrentScanConfig())
            }
            startActivity(intent)
        }
        binding.btnEmbeddedScan.setOnClickListener { clickedView ->
            val intent = Intent(this, EmbeddedViewScanActivity::class.java).apply {
                putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, viewModel.buildCurrentScanConfig())
            }
            startActivity(intent)
        }
        binding.btnFragmentScan.setOnClickListener { clickedView ->
            val state = viewModel.uiState.value
            val intent = Intent(this, FragmentScanActivity::class.java).apply {
                putExtra(EXTRA_FACTORY_CLASS, state.engine.factoryClassName)
                putExtra(EXTRA_FULL_SCREEN, state.fullScreenScan)
            }
            startActivity(intent)
        }
        binding.btnGalleryDecode.setOnClickListener { clickedView ->
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    private fun bindGeneratorEntries() {
        binding.btnGenerateQr.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(
                appContext = applicationContext,
                rawText = currentInputText(),
                withLogo = false,
                isOneD = false,
            )
        }
        binding.btnGenerateQrLogo.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(
                appContext = applicationContext,
                rawText = currentInputText(),
                withLogo = true,
                isOneD = false,
            )
        }
        binding.btnGenerateBarcode.setOnClickListener { clickedView ->
            viewModel.generateSingleCode(
                appContext = applicationContext,
                rawText = currentInputText(),
                withLogo = false,
                isOneD = true,
            )
        }
        binding.btnGenerateMultiQr.setOnClickListener { clickedView ->
            viewModel.generateDualQrTestImage(
                rawText = currentInputText(),
                fallbackText = getString(R.string.sample_default_qr_text),
            )
        }
        binding.btnVerifyDecode.setOnClickListener { clickedView ->
            viewModel.verifyGeneratedPreview(getString(R.string.sample_decode_failed))
        }
    }

    private fun observeStateAndEffects() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> renderState(state) }
                }
                launch {
                    viewModel.effects.collect { effect -> handleEffect(effect) }
                }
            }
        }
    }

    private fun renderState(state: MainUiState) {
        val scopeLabel = if (state.fullScreenScan && state.preset != MainUiState.PresetOption.ONE_D) {
            getString(R.string.sample_scope_full)
        } else {
            getString(R.string.sample_scope_box)
        }
        binding.tvActiveSummary.text = getString(
            R.string.sample_active_summary_fmt,
            state.engine.displayName,
            state.preset.displayName,
            scopeLabel,
        )

        val result = state.result
        if (result == null) {
            binding.tvResultMeta.isVisible = false
            binding.btnCopyResult.isVisible = false
            binding.tvResultContent.setText(R.string.sample_result_empty)
            binding.tvResultContent.setTextColor(getColor(R.color.sample_text_muted))
        } else {
            binding.tvResultMeta.isVisible = !result.isError
            if (!result.isError) {
                binding.tvResultMeta.text = getString(
                    R.string.sample_result_meta_fmt,
                    result.formatLabel,
                    result.semanticLabel,
                    result.sourceLabel,
                    result.engineTag,
                )
            }
            binding.btnCopyResult.isVisible = !result.isError
            binding.tvResultContent.text = result.content
            binding.tvResultContent.setTextColor(getColor(R.color.sample_text_primary))
        }

        val bitmap = state.generatedBitmap
        binding.generatedPreviewContainer.isVisible = bitmap != null
        if (bitmap != null) {
            binding.ivGeneratedCode.setImageBitmap(bitmap)
        }
    }

    private fun handleEffect(effect: MainEffect) {
        if (isFinishing || isDestroyed) {
            return
        }
        when (effect) {
            is MainEffect.ShowToastRes -> {
                Toast.makeText(this, effect.messageResId, Toast.LENGTH_SHORT).show()
            }

            is MainEffect.ShowToastText -> {
                Toast.makeText(this, effect.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun copyLatestResult() {
        val text = viewModel.uiState.value.result?.content.orEmpty()
        if (text.isEmpty()) {
            return
        }
        val clipboard = getSystemService<ClipboardManager>() ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("scanx_result", text))
        Toast.makeText(this, R.string.sample_copied, Toast.LENGTH_SHORT).show()
    }

    private fun currentInputText(): String = binding.etEncodeInput.text?.toString().orEmpty()

    companion object {
        const val EXTRA_FACTORY_CLASS: String = "extra_factory_class"
        const val EXTRA_FULL_SCREEN: String = "extra_full_screen"
    }
}
