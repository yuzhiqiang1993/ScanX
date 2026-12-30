package com.yzq.zxing.sample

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
import com.yzq.zxing.compose.BarcodeScanner
import com.yzq.zxing.compose.rememberBarcodeScannerState
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanConfig

/**
 * 原生 Jetpack Compose 扫码演示页（基于 `zxing-compose` + `CameraXViewfinder`）
 */
class ComposeScanActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val factoryClass = intent.getStringExtra(MainActivity.EXTRA_FACTORY_CLASS)
        val fullScreen = intent.getBooleanExtra(MainActivity.EXTRA_FULL_SCREEN, true)

        setContent {
            MaterialTheme {
                ComposeScanScreen(
                    factoryClassName = factoryClass,
                    fullScreenScan = fullScreen,
                    onBack = { finish() },
                )
            }
        }
    }
}

@Composable
private fun ComposeScanScreen(
    factoryClassName: String?,
    fullScreenScan: Boolean,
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
    val cameraState by scannerState.cameraState.collectAsState()
    var lastDetected by remember { mutableStateOf<BarcodeData?>(null) }
    val scanConfig = remember(factoryClassName, fullScreenScan) {
        ScanConfig.create {
            continuousScan(true)
            fullScreenScan(fullScreenScan)
            decoderFactoryClassName(factoryClassName)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        BarcodeScanner(
            state = scannerState,
            config = scanConfig,
            onBarcodeDetected = { barcodeData -> lastDetected = barcodeData },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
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
                Text(
                    text = cameraState.activeEngineName.ifEmpty { "Compose" },
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (cameraState.hasFlashUnit) {
                FilledTonalButton(onClick = { scannerState.toggleTorch() }) {
                    val label = if (cameraState.isTorchEnabled) {
                        "关灯"
                    } else {
                        "手电筒"
                    }
                    Text(text = label)
                }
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
            val result = lastDetected
            if (result != null) {
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "${result.format}",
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
