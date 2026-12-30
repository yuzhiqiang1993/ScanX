package com.yzq.zxing.view

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yzq.zxing.core.camera.CameraSessionState
import com.yzq.zxing.core.decoder.BarcodeDecoderRegistry
import com.yzq.zxing.core.decoder.ImageBarcodeDecoder
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ScanError
import com.yzq.zxing.view.databinding.ZxingActivityCaptureBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 开箱即用且支持按需继承扩展的全屏扫码页面
 *
 * 子类可按需重写以下钩子而无需拷贝整页源码：
 * - [onCreateScanConfig]：调整生效的扫码配置；
 * - [onCreateCustomOverlay]：返回实现 [ScannerOverlay] 的自定义覆盖层视图；
 * - [onBarcodeConfirmed]：接管扫码确认后的处理逻辑；
 * - [onGalleryMultiBarcodesDecoded]：自定义相册多码图片的选择交互。
 */
open class CaptureActivity : AppCompatActivity() {

    protected lateinit var binding: ZxingActivityCaptureBinding
        private set

    protected lateinit var config: ScanConfig
        private set

    private var inactivityJob: Job? = null
    private var isCameraStarted: Boolean = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startCameraSession()
        } else {
            showPermissionDeniedDialog()
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { selectedUri ->
        if (selectedUri != null) {
            decodeSelectedImage(selectedUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val rawConfig = IntentCompat.getParcelableExtra(
            intent,
            EXTRA_SCAN_CONFIG,
            ScanConfig::class.java,
        ) ?: ScanConfig()
        config = onCreateScanConfig(rawConfig)

        binding = ZxingActivityCaptureBinding.inflate(layoutInflater)
        setContentView(binding.root)

        onCreateCustomOverlay()?.let { customOverlay ->
            binding.zxingScannerView.setCustomOverlay(customOverlay)
        }

        applyWindowInsets()
        initActions()
        observeScannerStates()
        ensureCameraPermissionAndStart()
    }

    override fun onResume() {
        super.onResume()
        if (!isCameraStarted && hasCameraPermission()) {
            startCameraSession()
        }
        resetInactivityTimer()
    }

    override fun onPause() {
        inactivityJob?.cancel()
        super.onPause()
    }

    override fun onDestroy() {
        inactivityJob?.cancel()
        binding.zxingScannerView.release()
        super.onDestroy()
    }

    /** 钩子：允许子类在启动相机前统一修正或增强 [ScanConfig] */
    protected open fun onCreateScanConfig(initialConfig: ScanConfig): ScanConfig = initialConfig

    /** 钩子：允许子类返回自定义的 [ScannerOverlay] 视图替代默认取景与追踪层 */
    protected open fun onCreateCustomOverlay(): View? = null

    /** 钩子：条码确认选中后的最终回调，默认打包回传并关闭页面 */
    protected open fun onBarcodeConfirmed(data: BarcodeData) {
        deliverSuccessAndFinish(data)
    }

    /** 钩子：相册单图解析出多个条码时的选择弹窗，可按品牌风格重写 */
    protected open fun onGalleryMultiBarcodesDecoded(barcodes: List<BarcodeData>) {
        if (isFinishing || isDestroyed) {
            return
        }
        val labels = barcodes.map { item -> "[${item.format.name}] ${item.content}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.zxing_choose_barcode)
            .setItems(labels) { dialogInterface, which ->
                barcodes.getOrNull(which)?.let { chosen ->
                    onBarcodeConfirmed(chosen)
                }
            }
            .setNegativeButton(R.string.zxing_permission_cancel, null)
            .show()
    }

    private fun applyWindowInsets() {
        val topPaddingBase = binding.zxingTopBar.paddingTop
        val bottomPaddingBase = binding.zxingBottomContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.zxingCaptureRoot) { rootView, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.zxingTopBar.updatePadding(top = topPaddingBase + systemBars.top)
            binding.zxingBottomContainer.updatePadding(bottom = bottomPaddingBase + systemBars.bottom)
            insets
        }
    }

    private fun initActions() {
        binding.zxingBackButton.setOnClickListener { clickedView ->
            if (binding.zxingScannerView.isMultiCodeFrozen.value) {
                binding.zxingScannerView.resumeScanning()
            } else {
                finishCancelled()
            }
        }
        binding.zxingFlashButton.setOnClickListener { clickedView ->
            binding.zxingScannerView.toggleTorch()
            resetInactivityTimer()
        }
        binding.zxingLowLightPrompt.setOnClickListener { clickedView ->
            binding.zxingScannerView.setTorchEnabled(true)
            resetInactivityTimer()
        }
        binding.zxingAlbumButton.visibility = if (config.showAlbum) {
            View.VISIBLE
        } else {
            View.GONE
        }
        binding.zxingAlbumButton.setOnClickListener { clickedView ->
            openGalleryPicker()
        }
        binding.zxingScannerView.setOnErrorListener { scanError ->
            showCameraErrorDialog(scanError)
        }
    }

    private fun observeScannerStates() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    binding.zxingScannerView.cameraState,
                    binding.zxingScannerView.isMultiCodeFrozen,
                ) { cameraState, isFrozen ->
                    Pair(cameraState, isFrozen)
                }.collect { statePair ->
                    renderCameraState(statePair.first, statePair.second)
                }
            }
        }
    }

    private fun renderCameraState(state: CameraSessionState, isFrozen: Boolean) {
        if (isFrozen) {
            binding.zxingBottomContainer.visibility = View.GONE
            return
        }
        binding.zxingBottomContainer.visibility = View.VISIBLE

        val showFlash = config.showFlashlight && state.hasFlashUnit
        binding.zxingFlashButton.visibility = if (showFlash) {
            View.VISIBLE
        } else {
            View.GONE
        }
        binding.zxingBottomBar.visibility = if (showFlash || config.showAlbum) {
            View.VISIBLE
        } else {
            View.GONE
        }

        if (state.isTorchEnabled) {
            binding.zxingFlashIcon.setImageResource(R.drawable.zxing_ic_flash_on)
            binding.zxingFlashLabel.setText(R.string.zxing_flash_on)
        } else {
            binding.zxingFlashIcon.setImageResource(R.drawable.zxing_ic_flash_off)
            binding.zxingFlashLabel.setText(R.string.zxing_flash_off)
        }

        val showLowLightPrompt = showFlash &&
            config.autoPromptFlashlightInLowLight &&
            state.isLowLight &&
            !state.isTorchEnabled
        binding.zxingLowLightPrompt.visibility = if (showLowLightPrompt) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun ensureCameraPermissionAndStart() {
        if (hasCameraPermission()) {
            startCameraSession()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startCameraSession() {
        if (isFinishing || isDestroyed) {
            return
        }
        isCameraStarted = true
        val singleShotConfig = config.copy(continuousScan = false)
        binding.zxingScannerView.bindToLifecycle(
            lifecycleOwner = this,
            config = singleShotConfig,
            onResult = { barcodeData ->
                onBarcodeConfirmed(barcodeData)
            },
        )
    }

    private fun openGalleryPicker() {
        resetInactivityTimer()
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun decodeSelectedImage(uri: Uri) {
        lifecycleScope.launch {
            val decoder = BarcodeDecoderRegistry.createByClassName(config.decoderFactoryClassName)
            val decodeResult = try {
                ImageBarcodeDecoder.decodeAll(
                    context = this@CaptureActivity,
                    uri = uri,
                    formats = config.formats,
                    tryInverted = config.tryInverted,
                    decoder = decoder,
                )
            } finally {
                runCatching { decoder.close() }
                    .onFailure { error ->
                        Log.e(TAG, "关闭相册识图解码器失败", error)
                    }
            }

            if (isFinishing || isDestroyed) {
                return@launch
            }
            decodeResult.fold(
                onSuccess = { frame ->
                    if (frame.barcodes.size > 1 && config.multiCodeSelectionEnabled) {
                        onGalleryMultiBarcodesDecoded(frame.barcodes)
                    } else {
                        frame.barcodes.firstOrNull()?.let { single ->
                            onBarcodeConfirmed(single)
                        }
                    }
                },
                onFailure = { error ->
                    if (LOG_ENABLE) {
                        Log.w(TAG, "相册识图未识别出条码: ${error.message}")
                    }
                    Toast.makeText(
                        this@CaptureActivity,
                        R.string.zxing_decode_image_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    protected fun deliverSuccessAndFinish(data: BarcodeData) {
        if (isFinishing || isDestroyed) {
            return
        }
        val resultIntent = Intent().apply {
            putExtra(EXTRA_BARCODE_DATA, data)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    protected fun finishCancelled() {
        if (isFinishing || isDestroyed) {
            return
        }
        setResult(RESULT_CANCELED)
        finish()
    }

    protected fun finishWithError(error: ScanError) {
        if (isFinishing || isDestroyed) {
            return
        }
        val resultIntent = Intent().apply {
            putExtra(EXTRA_SCAN_ERROR, error)
        }
        setResult(RESULT_SCAN_ERROR, resultIntent)
        finish()
    }

    private fun showPermissionDeniedDialog() {
        if (isFinishing || isDestroyed) {
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.zxing_permission_title)
            .setMessage(R.string.zxing_permission_message)
            .setPositiveButton(R.string.zxing_permission_settings) { dialogInterface, which ->
                openAppSettings()
            }
            .setNegativeButton(R.string.zxing_permission_cancel) { dialogInterface, which ->
                finishWithError(ScanError.PermissionDenied)
            }
            .setOnCancelListener { dialogInterface ->
                finishWithError(ScanError.PermissionDenied)
            }
            .show()
    }

    private fun showCameraErrorDialog(error: ScanError) {
        if (isFinishing || isDestroyed) {
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.zxing_scan_title)
            .setMessage(R.string.zxing_camera_unavailable)
            .setPositiveButton(R.string.zxing_action_ok) { dialogInterface, which ->
                finishWithError(error)
            }
            .setOnCancelListener { dialogInterface ->
                finishWithError(error)
            }
            .show()
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        runCatching { startActivity(intent) }
            .onFailure { error ->
                Log.e(TAG, "跳转应用设置页失败", error)
                finishWithError(ScanError.PermissionDenied)
            }
    }

    private fun resetInactivityTimer() {
        inactivityJob?.cancel()
        val timeoutMs = config.inactivityTimeoutMs
        if (timeoutMs <= 0L) {
            return
        }
        inactivityJob = lifecycleScope.launch {
            delay(timeoutMs)
            if (LOG_ENABLE) {
                Log.i(TAG, "长时间未检测到扫码操作，自动退出页面以节省电量")
            }
            finishCancelled()
        }
    }

    companion object {
        private const val TAG = "CaptureActivity"
        private val LOG_ENABLE = BuildConfig.DEBUG

        const val EXTRA_SCAN_CONFIG: String = "com.yzq.zxing.EXTRA_SCAN_CONFIG"
        const val EXTRA_BARCODE_DATA: String = "com.yzq.zxing.EXTRA_BARCODE_DATA"
        const val EXTRA_SCAN_ERROR: String = "com.yzq.zxing.EXTRA_SCAN_ERROR"
        const val RESULT_SCAN_ERROR: Int = RESULT_FIRST_USER + 1
    }
}
