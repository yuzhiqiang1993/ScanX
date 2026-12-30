# ZXing 3.0 for Android

基于 **Kotlin + CameraX + 可插拔解码引擎** 重构的现代 Android 扫码与生码库。

- **多引擎自由插拔**：默认纯 Java ZXing 零 native 体积兜底；按需引入 `zxing-zxingcpp`（C++20 原生高速引擎，支持 16KB 内存页对齐）或 `zxing-mlkit`（离线 Bundled ML Kit），通过 SPI 自动生效，也支持自定义 `BarcodeDecoder`。
- **完整现代扫码体验**：同屏多码冻结标点选择、iOS 风格实时贴附四角框与操作胶囊、远距离小码自动变焦（含手动手势让权与双击 1x/2x 变焦）、连续扫码 4 种去重策略、一维码宽框与横竖屏 90° 自动补解、零依赖结构化语义解析。
- **View 与 Compose 双一等公民 & 4 级 UI 定制**：开箱 `CaptureActivity` / `ScanBarcodeContract`、可内嵌 `BarcodeScannerView`，以及基于 `androidx.camera:camera-compose`（`CameraXViewfinder`）无 `AndroidView` 套壳的原生 `BarcodeScanner`；从预设样式到插槽组合、自定义 `ScannerOverlay` / `CaptureActivity` 钩子，直到 Headless 核心底座，无需拷贝源码即可定制任意界面。
- **现代 Android 完整适配 & 极小权限面**：`minSdk 24` / `compileSdk 35`，内置 Android 15 Edge-to-Edge 安全区适配、Photo Picker 免存储权限相册识图（支持单图多码）、点击对焦波纹、双指缩放、暗光自动提示手电筒与静音感知提示音；库 Manifest 仅声明 `CAMERA` 权限。

> 2.x 旧版本代码保留在 [`2.x`](../../tree/2.x) 分支；老项目升级请参考 [MIGRATION.md](MIGRATION.md)，分支管理与发版规范见 [CONTRIBUTING.md](CONTRIBUTING.md)。

---

## 模块矩阵

| 模块 | Maven Central 坐标 | 职责与适用场景 |
| :--- | :--- | :--- |
| `zxing-core` | `io.github.yuzhiqiang1993:zxing-core:3.0.0` | 核心底座：CameraX 会话与自动变焦控制、可插拔 `BarcodeDecoder` / SPI 注册中心、多策略去重、默认 ZXing-Java 引擎、免权限图片识图（单码/多码）、结构化语义解析、二维码/条码生成 |
| `zxing-view` | `io.github.yuzhiqiang1993:zxing-view:3.0.0` | 传统 View 体系：可扩展 `open class CaptureActivity`、`ScanBarcodeContract`、可内嵌 `BarcodeScannerView`、`ScanOverlayView` 与可替换 `ScannerOverlay` 协议 |
| `zxing-compose` | `io.github.yuzhiqiang1993:zxing-compose:3.0.0` | Jetpack Compose 原生 `BarcodeScanner`、`ScannerOverlayScope` 与可自由组合的 `ScanOverlay` / `BarcodeTrackingOverlay` / `MultiBarcodeMarkerOverlay` / `FocusIndicatorOverlay` |
| `zxing-zxingcpp` | `io.github.yuzhiqiang1993:zxing-zxingcpp:3.0.0` | **推荐引擎**：基于官方 `io.github.zxing-cpp:android` 的 C++20 原生引擎，SPI 优先级最高（200），支持多码同帧解码与 16KB 对齐 |
| `zxing-mlkit` | `io.github.yuzhiqiang1993:zxing-mlkit:3.0.0` | **可选引擎**：离线 Bundled Google ML Kit（无需 Play Services），SPI 优先级 180，内置原生自动变焦建议，弱光与远距离表现优秀 |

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

`CaptureActivity` 已内置相机权限申请、拒绝引导、Photo Picker 相册多码识图、手电筒与暗光提示、多码同屏冻结标点选择与远距离自动变焦。

```kotlin
private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
    when (result) {
        is ScanResult.Success -> {
            val content = result.data.content
            val format = result.data.format
            val parsed = BarcodeContentParser.parse(content) // URL / Wi-Fi / Contact / ...
        }
        ScanResult.Cancelled -> Unit
        is ScanResult.Error -> {
            // PermissionDenied / CameraUnavailable / DecodeFailed
        }
    }
}

// 默认配置直接启动（已启用自动变焦、双击变焦与多码同屏选择）
scanLauncher.launch(ScanConfig())

// 或使用 Kotlin DSL 按场景定制
scanLauncher.launch(
    ScanConfig.create {
        formats(BarcodeFormat.ALL)
        fullScreenScan(true)
        autoZoomEnabled(true)
        multiCodeSelectionEnabled(true)
        interactionMode(ScanInteractionMode.AUTO_RETURN) // 或 TAP_TO_CONFIRM（iOS 贴附点击确认）
        overlayStyle(
            ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.MODERN_BEAM) // MODERN_BEAM / CLASSIC_FRAME / IOS_TRACKING / MINIMAL
                .cornerColor(0xFF22C55E.toInt())
                .scanLineColor(0xFF22C55E.toInt())
                .hintText("将二维码或条码放入画面中")
                .build()
        )
    }
)
```

### 2. iOS 贴附追踪与一维码宽框预设

```kotlin
// iOS 相机沉浸贴附：无遮罩，实时黄色四角框吸附条码 + 底部浮动操作胶囊，点击确认返回
val iosConfig = ScanConfig.create {
    interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
    overlayStyle(ScanOverlayStyle.iosTrackingPreset())
}

// 一维码宽矩形取景 + 1080p 高清分析帧 + 2 帧一致防抖（支持横竖方向条码）
val oneDConfig = ScanConfig.create {
    formats(BarcodeFormat.ONE_D)
    fullScreenScan(false)
    resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
    oneDStableFrameCount(2)
    overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
}
```

### 3. Jetpack Compose 原生扫码与 `ScannerOverlayScope` 插槽定制

`BarcodeScanner` 默认使用 `DefaultScannerOverlay()`，也允许在 `overlay` 插槽里按需组合内置图层或完全自绘。

```kotlin
@Composable
fun MyScannerScreen(onScanned: (BarcodeData) -> Unit) {
    val scannerState = rememberBarcodeScannerState()

    BarcodeScanner(
        state = scannerState,
        config = ScanConfig.create {
            continuousScan(true)
            deduplicationStrategy(ScanDeduplicationStrategy.UntilDisappeared())
        },
        onBarcodeDetected = onScanned,
        modifier = Modifier.fillMaxSize(),
        overlay = {
            // 复用默认覆盖层（自动编排取景框、贴附框、多码呼吸标点与对焦圈）
            DefaultScannerOverlay()

            // 叠加业务自定义 HUD（直接访问 cameraState / trackedBarcodes / frozenBarcodes / scannerState）
            if (cameraState.hasFlashUnit) {
                Button(
                    onClick = { scannerState.toggleTorch() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Text(if (cameraState.isTorchEnabled) "关闭手电筒" else "打开手电筒")
                }
            }
        },
    )
}
```

也可以跳过 `DefaultScannerOverlay()`，直接按需拼装 `ScanOverlay`、`BarcodeTrackingOverlay`、`MultiBarcodeMarkerOverlay`、`FocusIndicatorOverlay` 或任意自定义 Composable。

### 4. View 页面内嵌扫码、连续去重与自定义覆盖层

```xml
<com.yzq.zxing.view.BarcodeScannerView
    android:id="@+id/scannerView"
    android:layout_width="match_parent"
    android:layout_height="match_parent" />
```

```kotlin
binding.scannerView.bindToLifecycle(
    lifecycleOwner = this,
    config = ScanConfig.create {
        continuousScan(true)
        // 支持 4 种去重策略：Cooldown / DistinctInSession / UntilDisappeared / None
        deduplicationStrategy(ScanDeduplicationStrategy.DistinctInSession)
    },
    onResult = { data -> /* 处理连续扫码结果 */ },
)

// 需要重新扫描已记录过的条码时（例如切换批次/盘点重置）
binding.scannerView.resetDeduplication()
```

### 5. 4 级 UI 定制体系（无需拷源码）

| 定制级别 | View 体系 | Compose 体系 | 适用场景 |
| :--- | :--- | :--- | :--- |
| **L1 预设与配色** | `ScanOverlayPreset` + `ScanOverlayStyle.Builder` | 同左 | 改色、改圆角、切光束/经典/iOS/一维码宽框 |
| **L2 钩子与插槽** | 继承 `open class CaptureActivity`，重写 `onCreateScanConfig` / `onCreateCustomOverlay` / `onBarcodeConfirmed` / `onGalleryMultiBarcodesDecoded` | `BarcodeScanner(overlay = { DefaultScannerOverlay(); ... })` | 保留扫码流，定制顶/底栏、结果拦截或叠加业务 HUD |
| **L3 完整替换覆盖层** | 实现 `ScannerOverlay` 并调用 `scannerView.setCustomOverlay(view)` | `BarcodeScanner(overlay = { ... })` 完全自绘或自由拼装子图层 | 品牌级完全定制取景框、追踪动效与多码选点交互 |
| **L4 无头核心引擎** | 直接依赖 `zxing-core` 组合 `CameraSessionController` + `BarcodeFrameAnalyzer` + `BarcodeDecoder` | 同左 | 已有自研相机管线，仅复用解码、坐标映射、自动变焦与去重能力 |

### 6. 相册 / Uri 免权限识图（支持单图多码）

```kotlin
val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
        lifecycleScope.launch {
            // 单码便捷入口
            val single: Result<BarcodeData> = ImageBarcodeDecoder.decode(this@MainActivity, uri)

            // 或一次识别图中全部条码
            val all: Result<BarcodeFrameResult> = ImageBarcodeDecoder.decodeAll(this@MainActivity, uri)
            all.onSuccess { frame -> /* frame.barcodes */ }
        }
    }
}
photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
```

### 7. 结构化语义解析（零第三方依赖）

```kotlin
when (val parsed = BarcodeContentParser.parse(data.content)) {
    is ParsedBarcodeContent.Url -> openBrowser(parsed.url)
    is ParsedBarcodeContent.Wifi -> connectWifi(parsed.ssid, parsed.password, parsed.encryptionType)
    is ParsedBarcodeContent.Email -> composeEmail(parsed.address, parsed.subject, parsed.body)
    is ParsedBarcodeContent.Phone -> dial(parsed.number)
    is ParsedBarcodeContent.Sms -> sendSms(parsed.number, parsed.message)
    is ParsedBarcodeContent.Geo -> openMap(parsed.latitude, parsed.longitude)
    is ParsedBarcodeContent.Contact -> saveContact(parsed.name, parsed.phone, parsed.email)
    is ParsedBarcodeContent.PlainText -> copyText(parsed.text)
}
```

### 8. 生成二维码与一维条码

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

### 9. 自定义或切换解码引擎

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
