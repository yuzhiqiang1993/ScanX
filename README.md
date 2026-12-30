# ZXing 3.0 for Android

基于 **Kotlin + CameraX + 可插拔解码引擎** 重构的现代 Android 扫码与生码库。

- **多引擎自由插拔**：默认纯 Java ZXing 零 native 体积兜底；按需引入 `zxing-zxingcpp`（C++20 原生高速引擎，支持 16KB 内存页对齐）或 `zxing-mlkit`（离线 Bundled ML Kit），通过 SPI 自动生效，也支持自定义 `BarcodeDecoder`。
- **View 与 Compose 双一等公民**：提供两行代码拉起的 `CaptureActivity` / `ScanBarcodeContract`、可任意内嵌的 `BarcodeScannerView`，以及基于 `androidx.camera:camera-compose`（`CameraXViewfinder`）无 `AndroidView` 套壳的原生 `BarcodeScanner` Composable。
- **现代 Android 完整适配**：`minSdk 24` / `compileSdk 35`，内置 Android 15 Edge-to-Edge 安全区适配、Photo Picker 免存储权限相册识图、点击对焦、双指缩放、暗光自动提示手电筒、反色二维码识别与静音感知提示音。
- **极小权限面**：库 Manifest 仅声明 `CAMERA` 权限，不向宿主注入 `WRITE_EXTERNAL_STORAGE`、`READ_EXTERNAL_STORAGE`、`WAKE_LOCK` 或 `VIBRATE`。

> 2.x 旧版本代码保留在 [`2.x`](../../tree/2.x) 分支；老项目升级请参考 [MIGRATION.md](MIGRATION.md)，分支管理与发版规范见 [CONTRIBUTING.md](CONTRIBUTING.md)。

---

## 模块矩阵

| 模块 | Maven Central 坐标 | 职责与适用场景 |
| :--- | :--- | :--- |
| `zxing-core` | `io.github.yuzhiqiang1993:zxing-core:3.0.0` | 核心底座：CameraX 会话控制、可插拔 `BarcodeDecoder` / SPI 注册中心、默认 ZXing-Java 引擎、免权限图片识图、二维码/条码生成 |
| `zxing-view` | `io.github.yuzhiqiang1993:zxing-view:3.0.0` | 传统 View 体系：开箱全屏 `CaptureActivity`、`ScanBarcodeContract`、可内嵌 `BarcodeScannerView` 与 `ScanOverlayView` |
| `zxing-compose` | `io.github.yuzhiqiang1993:zxing-compose:3.0.0` | Jetpack Compose 原生 `BarcodeScanner` / `ScanOverlay`（基于 `CameraXViewfinder`） |
| `zxing-zxingcpp` | `io.github.yuzhiqiang1993:zxing-zxingcpp:3.0.0` | **推荐引擎**：基于官方 `io.github.zxing-cpp:android` 的 C++20 原生引擎，SPI 优先级最高（200），支持 16KB 对齐 |
| `zxing-mlkit` | `io.github.yuzhiqiang1993:zxing-mlkit:3.0.0` | **可选引擎**：离线 Bundled Google ML Kit（无需 Play Services），SPI 优先级 180，弱光与远距离表现优秀 |

### 按需组合

```kotlin
dependencies {
    val zxingVersion = "3.0.0"

    // 1. 选择 UI 层（二选一或按需同用，会自动传递 zxing-core）
    implementation("io.github.yuzhiqiang1993:zxing-view:$zxingVersion")
    // implementation("io.github.yuzhiqiang1993:zxing-compose:$zxingVersion")

    // 2. 选择高性能解码引擎（不加则默认使用 zxing-core 内置的纯 Java ZXing）
    implementation("io.github.yuzhiqiang1993:zxing-zxingcpp:$zxingVersion")
    // implementation("io.github.yuzhiqiang1993:zxing-mlkit:$zxingVersion")
}
```

---

## 快速上手

### 1. 两行代码拉起全屏扫码（Activity / Fragment 通用）

`CaptureActivity` 已内置相机权限申请、拒绝引导、Photo Picker 相册识图、手电筒与暗光提示。

```kotlin
private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
    when (result) {
        is ScanResult.Success -> {
            val content = result.data.content
            val format = result.data.format
        }
        ScanResult.Cancelled -> Unit
        is ScanResult.Error -> {
            // PermissionDenied / CameraUnavailable / DecodeFailed
        }
    }
}

// 默认配置直接启动
scanLauncher.launch(ScanConfig())

// 或使用 Kotlin DSL 自定义配置
scanLauncher.launch(
    ScanConfig.create {
        formats(BarcodeFormat.ALL)
        fullScreenScan(false)
        showAlbum(true)
        showFlashlight(true)
        playBeep(true)
        vibrate(true)
        overlayStyle(
            ScanOverlayStyle.Builder()
                .cornerColor(0xFF22C55E.toInt())
                .scanLineColor(0xFF22C55E.toInt())
                .hintText("将二维码放入框内")
                .build()
        )
    }
)
```

### 2. Jetpack Compose 原生内嵌扫码

```kotlin
@Composable
fun MyScannerScreen(onScanned: (BarcodeData) -> Unit) {
    val scannerState = rememberBarcodeScannerState()
    val cameraState by scannerState.cameraState.collectAsState()

    Box(Modifier.fillMaxSize()) {
        BarcodeScanner(
            state = scannerState,
            config = ScanConfig.create { continuousScan(true) },
            onBarcodeDetected = onScanned,
            modifier = Modifier.fillMaxSize(),
        )
        if (cameraState.hasFlashUnit) {
            Button(
                onClick = { scannerState.toggleTorch() },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Text(if (cameraState.isTorchEnabled) "关闭手电筒" else "打开手电筒")
            }
        }
    }
}
```

### 3. View 页面内嵌扫码（无需拷源码改 UI）

```xml
<com.yzq.zxing.view.BarcodeScannerView
    android:id="@+id/scannerView"
    android:layout_width="match_parent"
    android:layout_height="match_parent" />
```

```kotlin
binding.scannerView.bindToLifecycle(
    lifecycleOwner = this,
    config = ScanConfig.create { continuousScan(true) },
    onResult = { data -> /* 处理连续扫码结果 */ },
)
```

### 4. 相册 / Uri 免权限识图

```kotlin
val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
        lifecycleScope.launch {
            val result: Result<BarcodeData> = ImageBarcodeDecoder.decode(this@MainActivity, uri)
            result.onSuccess { data -> /* data.content */ }
        }
    }
}
photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
```

### 5. 生成二维码（支持静区、自定义配色、圆角白底 Logo）与一维条码

```kotlin
val qrResult: Result<Bitmap> = QrCodeGenerator.generateQrCode(
    content = "https://github.com/yuzhiqiang1993/zxing",
    options = QrCodeOptions(
        sizePx = 560,
        margin = 1,
        logo = logoBitmap,
        logoRatio = 0.2f,
    ),
)

val barcodeResult: Result<Bitmap> = QrCodeGenerator.generateBarcode(
    content = "ZXING-300",
    options = BarcodeOptions(format = BarcodeFormat.CODE_128),
)
```

### 6. 自定义或切换解码引擎

引入引擎模块后会自动按优先级生效（`ZXing-C++ (200) > ML Kit (180) > ZXing Java (100)`），也可以按需覆盖：

```kotlin
// 全局指定默认引擎
BarcodeDecoderRegistry.setDefaultFactory(MlKitDecoderFactory())

// 或仅在单次扫码配置中指定
ScanConfig.create {
    decoderFactoryClassName(ZxingCppDecoderFactory::class.java.name)
}
```

---

## 本地构建与发布

- **环境要求**：JDK 17 或 21、Android SDK 35
- **运行单测**：`./gradlew :zxing-core:testDebugUnitTest`
- **运行全模块 Lint**：`./gradlew lintDebug`
- **发布到本地 Maven 验证**：`./gradlew publishToMavenLocal`
- **发布到 Maven Central（Central Portal）**：配置 `mavenCentralUsername`、`mavenCentralPassword` 与 GPG 签名属性后执行 `./gradlew publishAndReleaseToMavenCentral`

---

## License

MIT License. See [LICENSE.txt](LICENSE.txt).
