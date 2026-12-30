package com.yzq.zxing.sample

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.sample.databinding.ActivityEmbeddedScanBinding

/**
 * 演示在常规页面中直接内嵌 `BarcodeScannerView` 进行连续扫码与手电筒/暂停控制
 */
class EmbeddedViewScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmbeddedScanBinding
    private var isPaused: Boolean = false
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

        applyWindowInsets()
        initViews()
        ensurePermission()
    }

    private fun applyWindowInsets() {
        val topBase = binding.embeddedToolbar.paddingTop
        val bottomBase = binding.embeddedBottomPanel.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.embeddedRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.embeddedToolbar.updatePadding(top = topBase + bars.top)
            binding.embeddedBottomPanel.updatePadding(bottom = bottomBase + bars.bottom)
            insets
        }
    }

    private fun initViews() {
        binding.embeddedToolbar.setNavigationIcon(com.yzq.zxing.view.R.drawable.zxing_ic_back)
        binding.embeddedToolbar.setNavigationOnClickListener { clickedView ->
            finish()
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
        val factoryClass = intent.getStringExtra(MainActivity.EXTRA_FACTORY_CLASS)
        val fullScreen = intent.getBooleanExtra(MainActivity.EXTRA_FULL_SCREEN, true)
        val config = ScanConfig.create {
            continuousScan(true)
            continuousScanCooldownMs(1200L)
            fullScreenScan(fullScreen)
            decoderFactoryClassName(factoryClass)
        }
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

    companion object {
        private const val MAX_HISTORY = 4
    }
}
