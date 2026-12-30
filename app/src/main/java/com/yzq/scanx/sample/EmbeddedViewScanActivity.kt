package com.yzq.scanx.sample

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanDeduplicationStrategy
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.sample.databinding.ActivityEmbeddedScanBinding
import com.yzq.scanx.view.CaptureActivity

/**
 * 演示在常规页面中直接内嵌 `BarcodeScannerView` 进行连续扫码、4 种去重策略热切换与重置控制
 */
class EmbeddedViewScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmbeddedScanBinding
    private var baseConfig: ScanConfig = ScanConfig()
    private var isPaused: Boolean = false
    private var dedupModeIndex: Int = 0
    private val history = ArrayDeque<String>()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            bindScanner()
        } else {
            Toast.makeText(this, R.string.sample_permission_needed, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityEmbeddedScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        baseConfig = IntentCompat.getParcelableExtra(
            intent,
            CaptureActivity.EXTRA_SCAN_CONFIG,
            ScanConfig::class.java,
        ) ?: ScanConfig()

        applyWindowInsets()
        initViews()
        ensurePermission()
    }

    private fun applyWindowInsets() {
        val topBase = binding.embeddedToolbarContainer.paddingTop
        val bottomBase = binding.embeddedBottomPanel.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.embeddedRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.embeddedToolbarContainer.updatePadding(top = topBase + bars.top)
            binding.embeddedBottomPanel.updatePadding(bottom = bottomBase + bars.bottom)
            insets
        }
    }

    private fun initViews() {
        binding.embeddedToolbar.setNavigationIcon(com.yzq.scanx.view.R.drawable.scanx_ic_back)
        binding.embeddedToolbar.setNavigationIconTint(getColor(R.color.sample_text_primary))
        binding.embeddedToolbar.setNavigationOnClickListener { clickedView ->
            finish()
        }
        binding.btnEmbeddedDedup.setOnClickListener { clickedView ->
            dedupModeIndex = (dedupModeIndex + 1) % DEDUP_MODE_COUNT
            updateDedupButtonLabel()
            bindScanner()
        }
        binding.btnEmbeddedResetDedup.setOnClickListener { clickedView ->
            binding.embeddedScannerView.resetDeduplication()
            history.clear()
            binding.tvEmbeddedLog.setText(R.string.sample_result_empty)
        }
        binding.btnEmbeddedTorch.setOnClickListener { clickedView ->
            binding.embeddedScannerView.toggleTorch()
        }
        binding.btnEmbeddedToggleScan.setOnClickListener { clickedView ->
            isPaused = !isPaused
            if (isPaused) {
                binding.embeddedScannerView.pauseScanning()
                binding.btnEmbeddedToggleScan.setText(R.string.sample_resume)
            } else {
                binding.embeddedScannerView.resumeScanning()
                binding.btnEmbeddedToggleScan.setText(R.string.sample_pause)
            }
        }
    }

    private fun ensurePermission() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            bindScanner()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bindScanner() {
        val strategy = currentDeduplicationStrategy()
        val config = baseConfig.copy(
            continuousScan = true,
            interactionMode = ScanInteractionMode.AUTO_RETURN,
            deduplicationStrategy = strategy,
        )
        binding.embeddedScannerView.bindToLifecycle(
            lifecycleOwner = this,
            config = config,
            onResult = { data ->
                if (history.size >= MAX_HISTORY) {
                    history.removeFirst()
                }
                history.addLast("[${data.format}] ${data.content}")
                binding.tvEmbeddedLog.text = history.reversed().joinToString(separator = "\n")
            },
        )
    }

    private fun currentDeduplicationStrategy(): ScanDeduplicationStrategy {
        return when (dedupModeIndex) {
            1 -> ScanDeduplicationStrategy.DistinctInSession
            2 -> ScanDeduplicationStrategy.UntilDisappeared(missingFramesToReset = 6)
            3 -> ScanDeduplicationStrategy.None
            else -> ScanDeduplicationStrategy.Cooldown(durationMs = 1500L)
        }
    }

    private fun updateDedupButtonLabel() {
        val resId = when (dedupModeIndex) {
            1 -> R.string.sample_dedup_session
            2 -> R.string.sample_dedup_disappeared
            3 -> R.string.sample_dedup_none
            else -> R.string.sample_dedup_cooldown
        }
        binding.btnEmbeddedDedup.setText(resId)
    }

    companion object {
        private const val MAX_HISTORY = 4
        private const val DEDUP_MODE_COUNT = 4
    }
}
