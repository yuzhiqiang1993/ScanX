package com.yzq.scanx.sample

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.encode.QrCodeGenerator
import com.yzq.scanx.core.encode.QrCodeOptions
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanOverlayPreset
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.sample.databinding.ActivityMultiCodeScanBinding
import com.yzq.scanx.sample.databinding.DialogMultiQrTargetBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 多码同屏选点专属示例页
 *
 * 演示实时画面内出现多个条码时自动冻结预览并绘制呼吸标点，支持点圆点选码、相册单图多码解析，
 * 以及内置 2x2 四码测试靶纸便于快速验证。
 */
class MultiCodeScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMultiCodeScanBinding
    private var selectedEngine: SampleEngineOption = SampleEngineOption.ZXING_CPP

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            bindMultiCodeScanner()
        } else {
            Toast.makeText(this, R.string.sample_permission_needed, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            decodeGalleryMultiCodes(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMultiCodeScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val factoryClass = intent.getStringExtra(MainActivity.EXTRA_FACTORY_CLASS)
        selectedEngine = SampleEngineOption.fromFactoryClassName(factoryClass)

        applyWindowInsets()
        initViews()
        observeMultiCodeState()
        ensureCameraPermission()
    }

    private fun applyWindowInsets() {
        val topBase = binding.multiToolbarContainer.paddingTop
        val bottomBase = binding.multiBottomPanel.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.multiScanRoot) { rootView, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.multiToolbarContainer.updatePadding(top = topBase + bars.top)
            binding.multiBottomPanel.updatePadding(bottom = bottomBase + bars.bottom)
            insets
        }
    }

    private fun initViews() {
        binding.multiToolbar.subtitle = getString(R.string.sample_active_engine_fmt, selectedEngine.displayName)
        binding.multiToolbar.setNavigationIcon(com.yzq.scanx.view.R.drawable.scanx_ic_back)
        binding.multiToolbar.setNavigationIconTint(getColor(R.color.sample_text_primary))
        binding.multiToolbar.setNavigationOnClickListener { clickedView ->
            finish()
        }
        binding.btnMultiGallery.setOnClickListener { clickedView ->
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        binding.btnMultiTarget.setOnClickListener { clickedView ->
            openMultiQrTargetDialog()
        }
        binding.btnMultiRescan.setOnClickListener { clickedView ->
            binding.multiScannerView.resumeScanning()
        }
    }

    private fun observeMultiCodeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    binding.multiScannerView.trackedBarcodes,
                    binding.multiScannerView.isMultiCodeFrozen,
                ) { tracked, isFrozen ->
                    Pair(tracked.size, isFrozen)
                }.collect { status ->
                    renderStatusPill(trackedCount = status.first, isFrozen = status.second)
                }
            }
        }
    }

    private fun renderStatusPill(trackedCount: Int, isFrozen: Boolean) {
        binding.tvMultiStatusPill.text = when {
            isFrozen -> getString(R.string.sample_multi_status_frozen)
            trackedCount > 0 -> getString(R.string.sample_multi_status_tracking, trackedCount)
            else -> getString(R.string.sample_multi_status_idle)
        }
    }

    private fun ensureCameraPermission() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            bindMultiCodeScanner()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bindMultiCodeScanner() {
        val config = ScanConfig.create {
            fullScreenScan(true)
            continuousScan(false)
            multiCodeSelectionEnabled(true)
            maxBarcodesPerFrame(MAX_CODES_PER_FRAME)
            autoZoomEnabled(true)
            overlayStyle(
                ScanOverlayStyle.Builder()
                    .preset(ScanOverlayPreset.MINIMAL)
                    .showTrackingBox(true)
                    .markerColor(getColor(R.color.sample_primary))
                    .build()
            )
            decoderFactoryClassName(selectedEngine.factoryClassName)
        }
        binding.multiScannerView.bindToLifecycle(
            lifecycleOwner = this,
            config = config,
            onResult = { selected ->
                renderResult(selected.toSampleResultDisplay(selectedEngine.engineTag))
            },
        )
    }

    private fun decodeGalleryMultiCodes(uri: Uri) {
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(selectedEngine.factoryClassName)
            val engineName = decoder.name
            val decoded = try {
                ImageBarcodeDecoder.decodeAll(context = applicationContext, uri = uri, decoder = decoder)
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error -> Log.e(TAG, "关闭相册多码解码器失败", error) }
            }
            if (isFinishing || isDestroyed) {
                return@launch
            }
            decoded.fold(
                onSuccess = { frame -> handleDecodedMultiCodes(frame.barcodes, engineName) },
                onFailure = { error ->
                    Toast.makeText(this@MultiCodeScanActivity, R.string.sample_decode_failed, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    private fun handleDecodedMultiCodes(barcodes: List<BarcodeData>, engineName: String) {
        if (barcodes.size == 1) {
            renderResult(barcodes.first().toSampleResultDisplay(engineName))
            return
        }
        val labels = barcodes.map { item -> "[${item.format.name}] ${item.content}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(com.yzq.scanx.view.R.string.scanx_choose_barcode)
            .setItems(labels) { dialog, index ->
                barcodes.getOrNull(index)?.let { chosen ->
                    renderResult(chosen.toSampleResultDisplay(engineName))
                }
            }
            .setNegativeButton(R.string.sample_multi_target_close, null)
            .show()
    }

    private fun openMultiQrTargetDialog() {
        lifecycleScope.launch {
            val sheetResult = withContext(Dispatchers.Default) { buildFourQrTargetBitmap() }
            if (isFinishing || isDestroyed) {
                return@launch
            }
            sheetResult.fold(
                onSuccess = { bitmap -> showTargetDialog(bitmap) },
                onFailure = { error ->
                    Toast.makeText(this@MultiCodeScanActivity, R.string.sample_generate_failed, Toast.LENGTH_SHORT)
                        .show()
                },
            )
        }
    }

    private fun showTargetDialog(sheetBitmap: Bitmap) {
        val dialogBinding = DialogMultiQrTargetBinding.inflate(layoutInflater)
        dialogBinding.ivMultiTargetSheet.setImageBitmap(sheetBitmap)
        AlertDialog.Builder(this)
            .setTitle(R.string.sample_multi_target_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.sample_multi_target_decode_now) { dialog, which ->
                verifyTargetBitmap(sheetBitmap)
            }
            .setNegativeButton(R.string.sample_multi_target_close, null)
            .show()
    }

    private fun verifyTargetBitmap(bitmap: Bitmap) {
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(selectedEngine.factoryClassName)
            val engineName = decoder.name
            val startNs = System.nanoTime()
            val decoded = try {
                ImageBarcodeDecoder.decodeBitmapAll(bitmap = bitmap, decoder = decoder)
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error -> Log.e(TAG, "关闭靶纸解码器失败", error) }
            }
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            if (isFinishing || isDestroyed) {
                return@launch
            }
            decoded.fold(
                onSuccess = { frame ->
                    renderResult(frame.barcodes.toBatchSampleResultDisplay("$engineName · ${costMs}ms"))
                },
                onFailure = { error ->
                    Toast.makeText(this@MultiCodeScanActivity, R.string.sample_decode_failed, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    private fun buildFourQrTargetBitmap(): Result<Bitmap> {
        val payloads = listOf(
            "https://github.com/yuzhiqiang1993/ScanX",
            "WIFI:T:WPA;S:ScanXLab;P:20260300;;",
            "tel:+8613800138000",
            "SCANX-MULTI-CODE-DEMO",
        )
        val qrBitmaps = ArrayList<Bitmap>(payloads.size)
        for (payload in payloads) {
            val generated = QrCodeGenerator.generateQrCode(
                content = payload,
                options = QrCodeOptions(sizePx = TARGET_QR_SIZE, margin = 2),
            ).getOrElse { error -> return Result.failure(error) }
            qrBitmaps.add(generated)
        }
        val combined = createBitmap(TARGET_SHEET_SIZE, TARGET_SHEET_SIZE)
        val canvas = Canvas(combined)
        canvas.drawColor(Color.WHITE)
        val positions = listOf(
            Pair(32f, 32f),
            Pair(368f, 32f),
            Pair(32f, 368f),
            Pair(368f, 368f),
        )
        qrBitmaps.forEachIndexed { idx, qr ->
            val (left, top) = positions[idx]
            canvas.drawBitmap(qr, left, top, null)
        }
        return Result.success(combined)
    }

    private fun renderResult(display: MainUiState.ResultDisplay) {
        binding.tvMultiResultMeta.isVisible = true
        binding.tvMultiResultMeta.text = getString(
            R.string.sample_result_meta_fmt,
            display.formatLabel,
            display.semanticLabel,
            display.sourceLabel,
            display.engineTag,
        )
        binding.tvMultiResultContent.text = display.content
        binding.tvMultiResultContent.setTextColor(getColor(R.color.sample_text_primary))
    }

    companion object {
        private const val TAG = "MultiCodeScanActivity"
        private const val MAX_CODES_PER_FRAME = 8
        private const val TARGET_QR_SIZE = 300
        private const val TARGET_SHEET_SIZE = 700
    }
}
