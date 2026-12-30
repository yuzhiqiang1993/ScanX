package com.yzq.scanx.sample

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.yzq.scanx.compose.BarcodeScanner
import com.yzq.scanx.compose.DefaultScannerOverlay
import com.yzq.scanx.compose.rememberBarcodeScannerState
import com.yzq.scanx.core.decoder.BarcodeContentParser
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.view.CaptureActivity
import java.util.Locale

/**
 * 原生 Jetpack Compose 扫码演示页（展示 `ScannerOverlayScope` 自定义 Slot、iOS 贴附确认、
 * 多码标点选择、实时变焦倍率胶囊与结构化内容解析）
 */
class ComposeScanActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val initialConfig = IntentCompat.getParcelableExtra(
            intent,
            CaptureActivity.EXTRA_SCAN_CONFIG,
            ScanConfig::class.java,
        ) ?: ScanConfig()

        setContent {
            MaterialTheme {
                ComposeScanScreen(
                    initialConfig = initialConfig,
                    onBack = { finish() },
                )
            }
        }
    }
}

@Composable
private fun ComposeScanScreen(
    initialConfig: ScanConfig,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasPermission) {
        PermissionFallback(
            onRequestAgain = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onBack = onBack,
        )
        return
    }

    val scannerState = rememberBarcodeScannerState()
    var iosMode by remember {
        mutableStateOf(initialConfig.interactionMode == ScanInteractionMode.TAP_TO_CONFIRM)
    }
    var lastDetected by remember { mutableStateOf<BarcodeData?>(null) }

    val activeConfig = remember(initialConfig, iosMode) {
        if (iosMode) {
            initialConfig.copy(
                continuousScan = true,
                interactionMode = ScanInteractionMode.TAP_TO_CONFIRM,
                overlayStyle = ScanOverlayStyle.iosTrackingPreset(),
            )
        } else {
            initialConfig.copy(
                continuousScan = false,
                interactionMode = ScanInteractionMode.AUTO_RETURN,
            )
        }
    }

    val cameraState by scannerState.cameraState.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        BarcodeScanner(
            state = scannerState,
            config = activeConfig,
            onBarcodeDetected = { barcodeData ->
                lastDetected = barcodeData
                if (!activeConfig.continuousScan) {
                    scannerState.resumeScanning()
                }
            },
            modifier = Modifier.fillMaxSize(),
            overlay = {
                DefaultScannerOverlay()

                if (frozenBarcodes.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(onClick = onBack) {
                            Text(text = "返回")
                        }
                        Surface(
                            color = Color(0x88111827),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            val zoomText = String.format(Locale.US, "%.1fx", cameraState.zoomRatio)
                            val engineText = cameraState.activeEngineName.ifEmpty { "Compose" }
                            Text(
                                text = "$engineText · $zoomText",
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        FilledTonalButton(onClick = { iosMode = !iosMode }) {
                            val modeLabel = if (iosMode) {
                                "贴附模式"
                            } else {
                                "标准模式"
                            }
                            Text(text = modeLabel)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (cameraState.hasFlashUnit) {
                            FilledTonalButton(onClick = { scannerState.toggleTorch() }) {
                                val flashLabel = if (cameraState.isTorchEnabled) {
                                    "关闭手电筒"
                                } else {
                                    "打开手电筒"
                                }
                                Text(text = flashLabel)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        val result = lastDetected
                        if (result != null) {
                            val parsed = BarcodeContentParser.parse(result.content)
                            Surface(
                                color = Color(0xCC0F172A),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "${result.format} · ${parsed.displayLabel}",
                                        color = Color(0xFF4ADE80),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = result.content,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun PermissionFallback(
    onRequestAgain: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "需要相机权限才能使用扫码功能", color = Color.White)
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onBack) {
                Text(text = "返回")
            }
            Button(onClick = onRequestAgain) {
                Text(text = "重新授权")
            }
        }
    }
}
