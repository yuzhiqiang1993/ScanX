package com.yzq.scanx.sample

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import com.yzq.scanx.sample.databinding.ItemSampleRouteBinding
import com.yzq.scanx.view.CaptureActivity
import com.yzq.scanx.view.ScanBarcodeContract
import kotlinx.coroutines.launch

/**
 * ScanX 3.0 场景路由目录主页（全局引擎切换 + 一键主扫 + 分场景独立示例入口）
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
            viewModel.onBarcodeConfirmed(data)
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
        bindHeaderAndPrimaryActions()
        bindScenarioRoutes()
        bindIntegrationRoutes()
        bindToolRoutes()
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

    private fun bindHeaderAndPrimaryActions() {
        binding.segEngineCpp.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ZXING_CPP)
        }
        binding.segEngineMlKit.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ML_KIT)
        }
        binding.segEngineJava.setOnClickListener { clickedView ->
            viewModel.selectEngine(SampleEngineOption.ZXING_JAVA)
        }
        binding.btnFullScreenScan.setOnClickListener { clickedView ->
            scanLauncher.launch(viewModel.buildDefaultScanConfig())
        }
        binding.btnCopyResult.setOnClickListener { clickedView ->
            copyLatestResult()
        }
    }

    private fun bindScenarioRoutes() {
        setupRouteRow(
            row = binding.rowMultiCode,
            spec = RouteRowSpec(
                iconRes = R.drawable.ic_sample_multi,
                titleRes = R.string.sample_row_multi_title,
                subtitleRes = R.string.sample_row_multi_desc,
                accentIcon = true,
            ),
            onClick = {
                val intent = Intent(this, MultiCodeScanActivity::class.java).apply {
                    putExtra(EXTRA_FACTORY_CLASS, currentEngineClassName())
                }
                startActivity(intent)
            },
        )
        setupRouteRow(
            row = binding.rowIosTracking,
            spec = RouteRowSpec(
                iconRes = R.drawable.ic_sample_tracking,
                titleRes = R.string.sample_row_ios_title,
                subtitleRes = R.string.sample_row_ios_desc,
                accentIcon = true,
            ),
            onClick = { scanLauncher.launch(viewModel.buildIosTrackingConfig()) },
        )
        setupRouteRow(
            row = binding.rowOneD,
            spec = RouteRowSpec(
                iconRes = R.drawable.ic_sample_barcode,
                titleRes = R.string.sample_row_1d_title,
                subtitleRes = R.string.sample_row_1d_desc,
                accentIcon = true,
            ),
            onClick = { scanLauncher.launch(viewModel.buildOneDBarcodeConfig()) },
        )
        setupRouteRow(
            row = binding.rowAutoZoom,
            spec = RouteRowSpec(
                iconRes = R.drawable.ic_sample_zoom,
                titleRes = R.string.sample_row_zoom_title,
                subtitleRes = R.string.sample_row_zoom_desc,
                accentIcon = true,
            ),
            onClick = { scanLauncher.launch(viewModel.buildAutoZoomConfig()) },
        )
    }

    private fun bindIntegrationRoutes() {
        setupRouteRow(
            row = binding.rowEmbedded,
            spec = RouteRowSpec(
                R.drawable.ic_sample_layers,
                R.string.sample_row_embedded_title,
                R.string.sample_row_embedded_desc,
            ),
            onClick = { startActivity(buildConfigIntent(EmbeddedViewScanActivity::class.java)) },
        )
        setupRouteRow(
            row = binding.rowCompose,
            spec = RouteRowSpec(
                R.drawable.ic_sample_compose,
                R.string.sample_row_compose_title,
                R.string.sample_row_compose_desc,
            ),
            onClick = { startActivity(buildConfigIntent(ComposeScanActivity::class.java)) },
        )
        setupRouteRow(
            row = binding.rowCustomOverlay,
            spec = RouteRowSpec(
                R.drawable.ic_sample_layers,
                R.string.sample_row_custom_title,
                R.string.sample_row_custom_desc,
            ),
            onClick = { customUiLauncher.launch(buildConfigIntent(CustomStyledCaptureActivity::class.java)) },
        )
        setupRouteRow(
            row = binding.rowFragment,
            spec = RouteRowSpec(
                R.drawable.ic_sample_layers,
                R.string.sample_row_fragment_title,
                R.string.sample_row_fragment_desc,
            ),
            onClick = {
                val intent = Intent(this, FragmentScanActivity::class.java).apply {
                    putExtra(EXTRA_FACTORY_CLASS, currentEngineClassName())
                    putExtra(EXTRA_FULL_SCREEN, true)
                }
                startActivity(intent)
            },
        )
    }

    private fun buildConfigIntent(target: Class<*>): Intent {
        return Intent(this, target).apply {
            putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, viewModel.buildDefaultScanConfig())
        }
    }

    private fun bindToolRoutes() {
        setupRouteRow(
            row = binding.rowGallery,
            spec = RouteRowSpec(
                R.drawable.ic_sample_gallery,
                R.string.sample_row_gallery_title,
                R.string.sample_row_gallery_desc,
            ),
            onClick = {
                galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
        setupRouteRow(
            row = binding.rowGenerate,
            spec = RouteRowSpec(
                R.drawable.ic_sample_qr,
                R.string.sample_row_generate_title,
                R.string.sample_row_generate_desc,
            ),
            onClick = {
                val intent = Intent(this, GenerateCodeActivity::class.java).apply {
                    putExtra(EXTRA_FACTORY_CLASS, currentEngineClassName())
                }
                startActivity(intent)
            },
        )
    }

    private fun setupRouteRow(
        row: ItemSampleRouteBinding,
        spec: RouteRowSpec,
        onClick: () -> Unit,
    ) {
        row.routeIconContainer.setBackgroundResource(
            if (spec.accentIcon) {
                R.drawable.bg_sample_icon_accent
            } else {
                R.drawable.bg_sample_icon_neutral
            }
        )
        row.routeIcon.setImageResource(spec.iconRes)
        row.routeTitle.setText(spec.titleRes)
        row.routeSubtitle.setText(spec.subtitleRes)
        row.root.setOnClickListener { clickedView ->
            onClick()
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
        applySegmentStyle(binding.segEngineCpp, state.engine == SampleEngineOption.ZXING_CPP)
        applySegmentStyle(binding.segEngineMlKit, state.engine == SampleEngineOption.ML_KIT)
        applySegmentStyle(binding.segEngineJava, state.engine == SampleEngineOption.ZXING_JAVA)

        val result = state.result
        binding.resultBanner.isVisible = result != null
        if (result != null) {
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
        }
    }

    private fun applySegmentStyle(view: TextView, selected: Boolean) {
        if (selected) {
            view.setBackgroundResource(R.drawable.bg_sample_segment_selected)
            view.setTextColor(getColor(R.color.sample_on_primary_container))
            view.setTypeface(null, Typeface.BOLD)
        } else {
            view.background = null
            view.setTextColor(getColor(R.color.sample_text_secondary))
            view.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun handleEffect(effect: MainEffect) {
        if (isFinishing || isDestroyed) {
            return
        }
        when (effect) {
            is MainEffect.ShowToastRes -> Toast.makeText(this, effect.messageResId, Toast.LENGTH_SHORT).show()
            is MainEffect.ShowToastText -> Toast.makeText(this, effect.message, Toast.LENGTH_SHORT).show()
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

    private fun currentEngineClassName(): String = viewModel.uiState.value.engine.factoryClassName

    private data class RouteRowSpec(
        @param:DrawableRes val iconRes: Int,
        @param:StringRes val titleRes: Int,
        @param:StringRes val subtitleRes: Int,
        val accentIcon: Boolean = false,
    )

    companion object {
        const val EXTRA_FACTORY_CLASS: String = "extra_factory_class"
        const val EXTRA_FULL_SCREEN: String = "extra_full_screen"
    }
}
