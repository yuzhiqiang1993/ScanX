package com.yzq.scanx.view

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yzq.scanx.core.camera.CameraSessionState
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.ImageBarcodeDecoder
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanError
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
 * - [onCreateBottomExtensionView]：在底部工具栏下方挂载业务扩展视图（如手动输入条码入口）；
 * - [onBarcodeConfirmed]：接管扫码确认后的处理逻辑；
 * - [onGalleryMultiBarcodesDecoded]：自定义相册多码图片的选择交互。
 */
open class CaptureActivity : AppCompatActivity() {

    protected lateinit var scannerView: BarcodeScannerView
        private set

    protected lateinit var rootContainer: ViewGroup
        private set

    protected lateinit var config: ScanConfig
        private set

    private lateinit var topBar: View
    private lateinit var bottomContainer: View
    private lateinit var bottomBar: View
    private lateinit var backButton: AppCompatImageButton
    private lateinit var flashButton: View
    private lateinit var flashIcon: AppCompatImageView
    private lateinit var flashLabel: TextView
    private lateinit var lowLightPrompt: View
    private lateinit var albumButton: View
    private lateinit var customBottomSlot: FrameLayout

    private var inactivityJob: Job? = null
    private var isCameraStarted: Boolean = false
    private var lastGalleryClickAtMs: Long = 0L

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

        setContentView(R.layout.scanx_activity_capture)
        bindViews()

        onCreateCustomOverlay()?.let { customOverlay ->
            scannerView.setCustomOverlay(customOverlay)
        }
        onCreateBottomExtensionView()?.let { extensionView ->
            customBottomSlot.removeAllViews()
            customBottomSlot.addView(extensionView)
            customBottomSlot.visibility = View.VISIBLE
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
        scannerView.release()
        super.onDestroy()
    }

    /** 钩子：允许子类在启动相机前统一修正或增强 [ScanConfig] */
    protected open fun onCreateScanConfig(initialConfig: ScanConfig): ScanConfig = initialConfig

    /** 钩子：允许子类返回自定义的 [ScannerOverlay] 视图替代默认取景与追踪层 */
    protected open fun onCreateCustomOverlay(): View? = null

    /** 钩子：允许子类在底部操作栏下方挂载自定义扩展视图（如手动输入条码按钮/输入框） */
    protected open fun onCreateBottomExtensionView(): View? = null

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
            .setTitle(R.string.scanx_choose_barcode)
            .setItems(labels) { dialogInterface, which ->
                barcodes.getOrNull(which)?.let { chosen ->
                    onBarcodeConfirmed(chosen)
                }
            }
            .setNegativeButton(R.string.scanx_permission_cancel, null)
            .show()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.scanxCaptureRoot)
        scannerView = findViewById(R.id.scanxScannerView)
        topBar = findViewById(R.id.scanxTopBar)
        bottomContainer = findViewById(R.id.scanxBottomContainer)
        bottomBar = findViewById(R.id.scanxBottomBar)
        backButton = findViewById(R.id.scanxBackButton)
        flashButton = findViewById(R.id.scanxFlashButton)
        flashIcon = findViewById(R.id.scanxFlashIcon)
        flashLabel = findViewById(R.id.scanxFlashLabel)
        lowLightPrompt = findViewById(R.id.scanxLowLightPrompt)
        albumButton = findViewById(R.id.scanxAlbumButton)
        customBottomSlot = findViewById(R.id.scanxCustomBottomSlot)
    }

    private fun applyWindowInsets() {
        val topPaddingBase = topBar.paddingTop
        val bottomPaddingBase = bottomContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { rootView, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.updatePadding(top = topPaddingBase + systemBars.top)
            bottomContainer.updatePadding(bottom = bottomPaddingBase + systemBars.bottom)
            insets
        }
    }

    private fun initActions() {
        backButton.setOnClickListener { clickedView ->
            if (scannerView.isMultiCodeFrozen.value) {
                scannerView.resumeScanning()
            } else {
                finishCancelled()
            }
        }
        flashButton.setOnClickListener { clickedView ->
            scannerView.toggleTorch()
            resetInactivityTimer()
        }
        lowLightPrompt.setOnClickListener { clickedView ->
            scannerView.setTorchEnabled(true)
            resetInactivityTimer()
        }
        albumButton.visibility = if (config.showAlbum) {
            View.VISIBLE
        } else {
            View.GONE
        }
        albumButton.setOnClickListener { clickedView ->
            openGalleryPicker()
        }
        scannerView.setOnErrorListener { scanError ->
            showCameraErrorDialog(scanError)
        }
    }

    private fun observeScannerStates() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    scannerView.cameraState,
                    scannerView.isMultiCodeFrozen,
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
            bottomContainer.visibility = View.GONE
            return
        }
        bottomContainer.visibility = View.VISIBLE

        val showFlash = config.showFlashlight && state.hasFlashUnit
        flashButton.visibility = if (showFlash) {
            View.VISIBLE
        } else {
            View.GONE
        }
        bottomBar.visibility = if (showFlash || config.showAlbum) {
            View.VISIBLE
        } else {
            View.GONE
        }

        if (state.isTorchEnabled) {
            flashIcon.setImageResource(R.drawable.scanx_ic_flash_on)
            flashLabel.setText(R.string.scanx_flash_on)
        } else {
            flashIcon.setImageResource(R.drawable.scanx_ic_flash_off)
            flashLabel.setText(R.string.scanx_flash_off)
        }

        val showLowLightPrompt = showFlash &&
            config.autoPromptFlashlightInLowLight &&
            state.isLowLight &&
            !state.isTorchEnabled
        lowLightPrompt.visibility = if (showLowLightPrompt) {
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
        scannerView.bindToLifecycle(
            lifecycleOwner = this,
            config = singleShotConfig,
            onResult = { barcodeData ->
                onBarcodeConfirmed(barcodeData)
            },
        )
    }

    private fun openGalleryPicker() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastGalleryClickAtMs < GALLERY_CLICK_DEBOUNCE_MS) {
            return
        }
        lastGalleryClickAtMs = now
        resetInactivityTimer()
        runCatching {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure { error ->
            Log.e(TAG, "无法启动系统图片选择器", error)
            Toast.makeText(
                this,
                R.string.scanx_gallery_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
        }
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
                        R.string.scanx_decode_image_failed,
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
            .setTitle(R.string.scanx_permission_title)
            .setMessage(R.string.scanx_permission_message)
            .setPositiveButton(R.string.scanx_permission_settings) { dialogInterface, which ->
                openAppSettings()
            }
            .setNegativeButton(R.string.scanx_permission_cancel) { dialogInterface, which ->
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
            .setTitle(R.string.scanx_scan_title)
            .setMessage(R.string.scanx_camera_unavailable)
            .setPositiveButton(R.string.scanx_action_ok) { dialogInterface, which ->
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
        private const val GALLERY_CLICK_DEBOUNCE_MS = 600L

        const val EXTRA_SCAN_CONFIG: String = "com.yzq.scanx.EXTRA_SCAN_CONFIG"
        const val EXTRA_BARCODE_DATA: String = "com.yzq.scanx.EXTRA_BARCODE_DATA"
        const val EXTRA_SCAN_ERROR: String = "com.yzq.scanx.EXTRA_SCAN_ERROR"
        const val RESULT_SCAN_ERROR: Int = RESULT_FIRST_USER + 1
    }
}
