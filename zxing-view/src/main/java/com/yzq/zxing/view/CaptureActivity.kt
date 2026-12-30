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
import kotlinx.coroutines.launch

/**
 * 开箱即用的全屏扫码页面
 *
 * 内置：
 * - Android 15+ Edge-to-Edge 安全区适配；
 * - 相机运行时权限申请与拒绝引导；
 * - 免存储权限的 Photo Picker 相册识图；
 * - 手电筒单源状态同步与暗光快捷提示；
 * - 基于协程生命周期管理的省电无操作超时。
 */
class CaptureActivity : AppCompatActivity() {

    private lateinit var binding: ZxingActivityCaptureBinding
    private lateinit var config: ScanConfig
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

        config = IntentCompat.getParcelableExtra(
            intent,
            EXTRA_SCAN_CONFIG,
            ScanConfig::class.java,
        ) ?: ScanConfig()

        binding = ZxingActivityCaptureBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        initActions()
        observeCameraState()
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
            finishCancelled()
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

    private fun observeCameraState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                binding.zxingScannerView.cameraState.collect { state ->
                    renderCameraState(state)
                }
            }
        }
    }

    private fun renderCameraState(state: CameraSessionState) {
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
                deliverSuccessAndFinish(barcodeData)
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
                ImageBarcodeDecoder.decode(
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
                onSuccess = { data ->
                    deliverSuccessAndFinish(data)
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

    private fun deliverSuccessAndFinish(data: BarcodeData) {
        if (isFinishing || isDestroyed) {
            return
        }
        val resultIntent = Intent().apply {
            putExtra(EXTRA_BARCODE_DATA, data)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun finishCancelled() {
        if (isFinishing || isDestroyed) {
            return
        }
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun finishWithError(error: ScanError) {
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
