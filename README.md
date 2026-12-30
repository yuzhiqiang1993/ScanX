# ScanX

[![Android CI](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml/badge.svg)](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/badge/Maven%20Central-com.xeonyu%3Ascanx-blue)](https://central.sonatype.com/search?q=com.xeonyu+scanx)
[![API](https://img.shields.io/badge/API-24%2B-brightgreen.svg)](https://android-arsenal.com/api?level=24)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF.svg)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE.txt)

面向现代 Android 的**多引擎扫码与生码框架**（原 `yuzhiqiang1993/zxing` 3.0 全面演进版），基于 **Kotlin + CameraX + 可插拔解码引擎** 构建，原生支持 **View** 与 **Jetpack Compose**，且支持 **4 级无侵入 UI 定制**。

> **导航**：[一键复制给 AI 接入](#一键复制给-ai-接入) · [模块与引擎选型](#模块矩阵与引擎选型) · [快速上手](#快速上手) · [4 级 UI 定制](#4-级-ui-定制指南无需拷源码) · [配置速查](#配置速查) · [2.x 迁移指南](MIGRATION.md) · [贡献与发版](CONTRIBUTING.md)
>
> 2.x 旧版本（`zxing`）代码与 Tag 完整保留在 [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) 分支。

---

## 核心特性

- **多引擎 SPI 自由插拔**：默认内置纯 Java ZXing（零 native 体积兜底）；按需引入 `scanx-zxingcpp`（C++20 原生高速引擎，16KB 内存页对齐）或 `scanx-mlkit`（离线 Bundled ML Kit，无 GMS 可用），自动按优先级生效，也支持自定义 `BarcodeDecoder`。
- **完整现代扫码交互**：
  - **多码同屏选择**：单帧命中多个条码时自动冻结预览帧并绘制呼吸标点，点击指定码直接返回或点击重扫。
  - **iOS 风格实时贴附**：无遮罩沉浸预览 + 平滑四角贴附框 + 浮动操作胶囊，支持自动落点返回（`AUTO_RETURN`）与点击确认（`TAP_TO_CONFIRM`）两种模式。
  - **远距离小码自动变焦**：支持 ML Kit 原生变焦建议 + 通用面积占比拉近双通道，手动双指缩放或双击 1x/2x 变焦时自动让权。
  - **连续扫码 4 策略去重**：`Cooldown`（按内容冷却）、`DistinctInSession`（会话唯一盘点）、`UntilDisappeared`（移出画面重置）、`None`（每帧回调）。
  - **一维码专项优化**：宽矩形取景框预设、1080p 高清分析帧档位、ZXing-Java 0°/90° 横竖屏正交补解、默认 2 帧一致防误读。
  - **零依赖语义解析**：内置 `BarcodeContentParser`，一键解析 URL、Wi-Fi、Email、Phone、SMS、Geo、vCard/MeCard。
- **View & Compose 双一等公民**：开箱全屏 `CaptureActivity` / `ScanBarcodeContract`、可内嵌 `BarcodeScannerView`，以及基于 `androidx.camera:camera-compose`（`CameraXViewfinder`）无 `AndroidView` 套壳的原生 `BarcodeScanner`。
- **现代 Android 规范 & 极小权限面**：`minSdk 24` / `compileSdk 35`，Android 15 Edge-to-Edge 适配，Photo Picker 免存储权限相册识图（支持单图多码），内置 ProGuard/R8 规则零配置；库 Manifest **仅声明 `CAMERA` 权限**。

---

## 一键复制给 AI 接入

如果你正在使用 **Cursor / Claude Code / Codex / Antigravity** 等 AI 编程助手，直接点击下方代码块右上角的 **Copy** 按钮粘贴给 AI，并在最后一行补充你的具体业务需求即可一次正确接入：

```markdown
请帮我在当前 Android 项目中接入 ScanX 3.0（原 yuzhiqiang1993/zxing 3.0 演进版）实现扫码/生码功能。

【严格约束】
1. 必须使用 Maven Central 坐标 `com.xeonyu:scanx-*:3.0.0` 和包名 `com.yzq.scanx.*`；严禁使用已废弃的 JitPack `com.github.yuzhiqiang1993:zxing`、`com.yzq.zxinglibrary`、`ZxingConfig` 或 `startActivityForResult`。
2. 先检查本项目的 Gradle 版本目录（`libs.versions.toml` 或 `build.gradle(.kts)`）、`minSdk`（要求 >= 24）以及当前页面使用的是 View 还是 Jetpack Compose，再按需添加最小依赖：
   - UI 层二选一（均会自动传递 `scanx-core`）：
     - View 项目：`com.xeonyu:scanx-view:3.0.0`
     - Compose 项目：`com.xeonyu:scanx-compose:3.0.0`
     - 仅生码/相册识图/无头相机：`com.xeonyu:scanx-core:3.0.0`
   - 引擎层（推荐加一项，引入后通过 SPI 自动生效，不加则用内置 ZXing-Java）：
     - 首选高速引擎：`com.xeonyu:scanx-zxingcpp:3.0.0`（优先级 200，C++20，16KB 对齐）
     - 备选离线 ML Kit：`com.xeonyu:scanx-mlkit:3.0.0`（优先级 180，无 GMS 可用，原生自动变焦）
3. 权限与混淆：
   - 各模块已内置 `consumer-rules.pro`，无需手动加混淆规则；库内仅声明 `CAMERA` 权限，不要给宿主添加存储/震动权限。
   - 使用全屏 `ScanBarcodeContract` 启动 `CaptureActivity` 时，无需宿主手写相机权限申请（内置申请与拒绝引导）。
   - 使用内嵌 `BarcodeScannerView` 或 Compose `BarcodeScanner` 时，必须由宿主在绑定/渲染前确认已获 `Manifest.permission.CAMERA` 权限。
   - 相册识图使用 `ActivityResultContracts.PickVisualMedia` + `ImageBarcodeDecoder.decode(context, uri)`（或 `decodeAll`），不要用 `MediaStore.DATA`。
4. 禁止拷贝库源码改 UI：优先用 `ScanOverlayStyle`（L1）→ 继承 `open class CaptureActivity` 重写钩子或 Compose `BarcodeScanner(overlay = { ... })`（L2）→ 实现 `ScannerOverlay` 配合 `scannerView.setCustomOverlay(...)` 或 Compose 完全自绘（L3）。

【核心 API 速查（真实包路径）】
- 核心配置：`com.yzq.scanx.core.model.ScanConfig`（`ScanConfig.create { ... }` DSL 或 `ScanConfig.Builder`）
  - 常用项：`formats(BarcodeFormat.ALL / QR_ONLY / ONE_D / TWO_D)`、`fullScreenScan(Boolean)`、`continuousScan(Boolean)`、`deduplicationStrategy(ScanDeduplicationStrategy.Cooldown / DistinctInSession / UntilDisappeared / None)`、`interactionMode(ScanInteractionMode.AUTO_RETURN / TAP_TO_CONFIRM)`、`multiCodeSelectionEnabled(Boolean)`、`autoZoomEnabled(Boolean)`、`doubleTapZoomEnabled(Boolean)`、`resolutionMode(AnalysisResolutionMode.BALANCED / HIGH_ACCURACY)`、`oneDStableFrameCount(Int)`、`overlayStyle(ScanOverlayStyle)`、`decoderFactoryClassName(String?)`
- 样式预设：`com.yzq.scanx.core.model.ScanOverlayStyle`（`ScanOverlayPreset.MODERN_BEAM / CLASSIC_FRAME / IOS_TRACKING / MINIMAL`，快捷工厂 `ScanOverlayStyle.iosTrackingPreset()`、`ScanOverlayStyle.oneDBarcodePreset()`）
- 全屏扫码契约：`com.yzq.scanx.view.ScanBarcodeContract` -> 返回 `com.yzq.scanx.core.model.ScanResult`（`Success(data: BarcodeData)` / `Cancelled` / `Error(error: ScanError)`）
- View 内嵌：`com.yzq.scanx.view.BarcodeScannerView`，调用 `bindToLifecycle(lifecycleOwner, config, decoder, onResult)`；支持 `setCustomOverlay(view)`、`toggleTorch()`、`pauseScanning()`、`resumeScanning()`、`resetDeduplication()`、`cameraState`、`trackedBarcodes`、`isMultiCodeFrozen`
- View 全屏扩展：继承 `open class com.yzq.scanx.view.CaptureActivity`（Manifest 需配 `android:theme="@style/ScanXTheme.Capture"`），可重写 `onCreateScanConfig`、`onCreateCustomOverlay`、`onBarcodeConfirmed`、`onGalleryMultiBarcodesDecoded`
- Compose 内嵌：`com.yzq.scanx.compose.BarcodeScanner(onBarcodeDetected, modifier, state = rememberBarcodeScannerState(), config, decoder, onError, overlay = { DefaultScannerOverlay() })`；`overlay` 作用域 `ScannerOverlayScope` 提供 `scannerState`、`cameraState`、`config`、`trackedBarcodes`、`frozenBarcodes`、`focusIndicator`、`onSelectBarcode`、`onRescan`、`onFramingRectChanged`
- 图片识图：`com.yzq.scanx.core.decoder.ImageBarcodeDecoder` -> `suspend fun decode / decodeAll(context, uri)`、`decodeBitmap / decodeBitmapAll(bitmap)`
- 语义解析：`com.yzq.scanx.core.decoder.BarcodeContentParser.parse(content)` -> `ParsedBarcodeContent`（`Url` / `Wifi` / `Email` / `Phone` / `Sms` / `Geo` / `Contact` / `PlainText`）
- 生码：`com.yzq.scanx.core.encode.QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))` / `generateBarcode(content, BarcodeOptions(...))` -> `Result<Bitmap>`

【我的具体需求】
（在这里写你的接入场景，例如：在首页新增一个扫一扫按钮，拉起全屏扫码，支持多码选择和相册识图，识别后用 BarcodeContentParser 解析 URL 或 Wi-Fi 并展示结果。）
```

---

## 模块矩阵与引擎选型

Maven Central 统一发布在 `com.xeonyu` 坐标族下，根包名为 `com.yzq.scanx`。

### 模块清单

| 模块 | Maven Central 坐标 | 职责与适用场景 |
| :--- | :--- | :--- |
| `scanx-core` | `com.xeonyu:scanx-core:3.0.0` | 核心底座：CameraX 会话与自动变焦控制、`BarcodeDecoder` / SPI 注册中心、4 策略去重、内置 ZXing-Java 引擎、免权限图片识图（单码/多码）、结构化语义解析、二维码/条码生成 |
| `scanx-view` | `com.xeonyu:scanx-view:3.0.0` | View 体系：可扩展 `open class CaptureActivity`、`ScanBarcodeContract`、可内嵌 `BarcodeScannerView`、`ScanOverlayView` 与 `ScannerOverlay` 协议（传递 `scanx-core`） |
| `scanx-compose` | `com.xeonyu:scanx-compose:3.0.0` | Compose 原生 `BarcodeScanner`、`ScannerOverlayScope` 与可自由组合的 `ScanOverlay` / `BarcodeTrackingOverlay` / `MultiBarcodeMarkerOverlay` / `FocusIndicatorOverlay`（传递 `scanx-core`） |
| `scanx-zxingcpp` | `com.xeonyu:scanx-zxingcpp:3.0.0` | **推荐引擎**：基于官方 `io.github.zxing-cpp:android` 的 C++20 原生引擎 |
| `scanx-mlkit` | `com.xeonyu:scanx-mlkit:3.0.0` | **可选引擎**：离线 Bundled Google ML Kit 引擎 |

### 三引擎选型对比

| 引擎 | 对应模块 | SPI 优先级 | 16KB 页对齐 | 依赖 GMS | 同帧多码 | 自动变焦通道 | 适用场景 |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- | :--- |
| **ZXing-C++**（推荐） | `scanx-zxingcpp` | `200` | ✅ | 否 | ✅ | 通用面积占比拉近 | 绝大多数项目的默认首选：速度极快、码制全、体积可控 |
| **ML Kit（离线）** | `scanx-mlkit` | `180` | ✅ | 否（Bundled） | ✅ | **ML Kit 原生预放大** + 通用兜底 | 弱光、远距离小码、倾斜畸变二维码场景 |
| **ZXing-Java**（内置） | `scanx-core` 自带 | `100` | 纯 Java | 否 | ✅ | 通用面积占比拉近 | 极致包体积要求（零 `.so` 增加）或兜底使用 |

### 添加依赖

#### 方式 A：Gradle Kotlin DSL（`build.gradle.kts`）

```kotlin
dependencies {
    val scanxVersion = "3.0.0"

    // 1. 选择 UI 层（二选一或按需同用，会自动传递 scanx-core）
    implementation("com.xeonyu:scanx-view:$scanxVersion")
    // implementation("com.xeonyu:scanx-compose:$scanxVersion")

    // 2. 选择高性能解码引擎（不加则默认使用 scanx-core 内置纯 Java ZXing）
    implementation("com.xeonyu:scanx-zxingcpp:$scanxVersion")
    // implementation("com.xeonyu:scanx-mlkit:$scanxVersion")
}
```

#### 方式 B：Version Catalog（`gradle/libs.versions.toml`）

```toml
[versions]
scanx = "3.0.0"

[libraries]
scanx-core = { group = "com.xeonyu", name = "scanx-core", version.ref = "scanx" }
scanx-view = { group = "com.xeonyu", name = "scanx-view", version.ref = "scanx" }
scanx-compose = { group = "com.xeonyu", name = "scanx-compose", version.ref = "scanx" }
scanx-zxingcpp = { group = "com.xeonyu", name = "scanx-zxingcpp", version.ref = "scanx" }
scanx-mlkit = { group = "com.xeonyu", name = "scanx-mlkit", version.ref = "scanx" }
```

> **混淆配置**：所有模块均内置 `consumer-rules.pro`（保留 Parcelable 模型、SPI 工厂、`CaptureActivity` 与 native 桥接类），R8 / ProGuard 启用时自动生效，**宿主无需额外添加混淆规则**。

---

## 快速上手

### 1. 两行代码拉起全屏扫码（Activity / Fragment / Compose 通用）

`CaptureActivity` 已内置相机权限申请、拒绝跳转设置引导、Photo Picker 相册多码识图、手电筒与暗光提示、多码同屏冻结标点选择与远距离自动变焦。

```kotlin
private val scanLauncher = registerForActivityResult(ScanBarcodeContract()) { result ->
    when (result) {
        is ScanResult.Success -> {
            val content = result.data.content
            val format = result.data.format
            val parsed = BarcodeContentParser.parse(content)
        }
        ScanResult.Cancelled -> Unit
        is ScanResult.Error -> {
            // ScanError.PermissionDenied / CameraUnavailable / DecodeFailed
        }
    }
}

// 默认配置直接启动（已默认开启自动变焦、双击变焦与多码同屏选择）
scanLauncher.launch(ScanConfig())

// 或使用 Kotlin DSL 按场景定制
scanLauncher.launch(
    ScanConfig.create {
        formats(BarcodeFormat.ALL)
        fullScreenScan(true)
        autoZoomEnabled(true)
        multiCodeSelectionEnabled(true)
        interactionMode(ScanInteractionMode.AUTO_RETURN)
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

> 在 Jetpack Compose 中同样可以直接复用全屏契约：`val launcher = rememberLauncherForActivityResult(ScanBarcodeContract()) { ... }`。

### 2. iOS 贴附追踪与一维码宽框预设

```kotlin
// iOS 相机沉浸贴附：无遮罩，实时黄色四角框吸附条码 + 底部浮动操作胶囊，点击确认返回
val iosConfig = ScanConfig.create {
    interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
    overlayStyle(ScanOverlayStyle.iosTrackingPreset())
}

// 一维码宽矩形取景 + 1080p 高清分析帧 + 2 帧一致防抖（兼容横竖屏方向条码）
val oneDConfig = ScanConfig.create {
    formats(BarcodeFormat.ONE_D)
    fullScreenScan(false)
    resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
    oneDStableFrameCount(2)
    overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
}
```

### 3. Jetpack Compose 原生内嵌扫码

> **权限提示**：直接内嵌 `BarcodeScanner` 时，请先确保宿主已取得 `Manifest.permission.CAMERA` 权限后再渲染该组件。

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

            // 在同一个 ScannerOverlayScope 中叠加任意业务 HUD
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

也可以不调用 `DefaultScannerOverlay()`，在 `overlay` 插槽里自由组合 `ScanOverlay`、`BarcodeTrackingOverlay`、`MultiBarcodeMarkerOverlay`、`FocusIndicatorOverlay` 或 100% 自定义 Composable。

### 4. View 页面内嵌扫码与连续去重

> **权限提示**：直接内嵌 `BarcodeScannerView` 时，请先确保宿主已取得 `Manifest.permission.CAMERA` 权限后再调用 `bindToLifecycle`。

```xml
<com.yzq.scanx.view.BarcodeScannerView
    android:id="@+id/scannerView"
    android:layout_width="match_parent"
    android:layout_height="match_parent" />
```

```kotlin
binding.scannerView.bindToLifecycle(
    lifecycleOwner = this,
    config = ScanConfig.create {
        continuousScan(true)
        // 支持 4 种去重策略：Cooldown(1500L) / DistinctInSession / UntilDisappeared(6) / None
        deduplicationStrategy(ScanDeduplicationStrategy.DistinctInSession)
    },
    onResult = { data -> /* 处理连续扫码结果 */ },
)

// 盘点切换批次时清空已扫去重历史
binding.scannerView.resetDeduplication()
```

### 5. 相册 / Bitmap 免权限识图（支持单图多码）

```kotlin
val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
        lifecycleScope.launch {
            // 单码便捷入口
            val single: Result<BarcodeData> = ImageBarcodeDecoder.decode(this@MainActivity, uri)

            // 或一次识别图中全部条码（含位置信息）
            val all: Result<BarcodeFrameResult> = ImageBarcodeDecoder.decodeAll(this@MainActivity, uri)
            all.onSuccess { frame -> /* frame.barcodes */ }
        }
    }
}
photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
```

### 6. 结构化语义解析（零第三方依赖）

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

### 7. 生成二维码与一维条码

```kotlin
val qrResult: Result<Bitmap> = QrCodeGenerator.generateQrCode(
    content = "https://github.com/yuzhiqiang1993/ScanX",
    options = QrCodeOptions(
        sizePx = 560,
        margin = 1,
        logo = logoBitmap,
        logoRatio = 0.2f,
    ),
)

val barcodeResult: Result<Bitmap> = QrCodeGenerator.generateBarcode(
    content = "SCANX-300",
    options = BarcodeOptions(format = BarcodeFormat.CODE_128),
)
```

---

## 4 级 UI 定制指南（无需拷源码）

| 定制级别 | View 体系 | Compose 体系 | 适用场景 |
| :--- | :--- | :--- | :--- |
| **L1 预设与样式** | `ScanOverlayPreset` + `ScanOverlayStyle.Builder` | 同左 | 改主色/圆角/提示文案，切换现代光束、经典框、iOS 贴附、一维码宽框 |
| **L2 钩子与插槽** | 继承 `open class CaptureActivity`，重写 `onCreateScanConfig` / `onCreateCustomOverlay` / `onBarcodeConfirmed` / `onGalleryMultiBarcodesDecoded` | `BarcodeScanner(overlay = { DefaultScannerOverlay(); ... })` | 保留扫码全流程，叠加业务角标、拦截结果或定制相册多码选择弹窗 |
| **L3 完整替换覆盖层** | 实现 `ScannerOverlay` 接口并调用 `scannerView.setCustomOverlay(view)` | `BarcodeScanner(overlay = { ... })` 自由拼装子图层或完全自绘 | 品牌级完全自定义取景框、实时贴附动效、多码选点与对焦圈 |
| **L4 无头核心引擎** | 直接依赖 `scanx-core` 组合 `CameraSessionController` + `BarcodeFrameAnalyzer` + `BarcodeDecoder` | 同左 | 已有自研相机预览管线，仅复用多引擎解码、坐标映射、自动变焦与去重 |

### View 侧 L2/L3 极简示例（替换整个覆盖层）

```kotlin
// 1. 继承 open class CaptureActivity，按需重写钩子
class CustomCaptureActivity : CaptureActivity() {
    override fun onCreateCustomOverlay(): View = MyCustomOverlayView(this) // 实现 ScannerOverlay
}
```

```xml
<!-- 2. 在宿主 AndroidManifest.xml 中注册并复用沉浸主题 -->
<activity
    android:name=".CustomCaptureActivity"
    android:exported="false"
    android:theme="@style/ScanXTheme.Capture" />
```

完整自定义示例可参考仓库内示例应用：
- View 自定义覆盖层：[MinimalCrosshairOverlayView.kt](app/src/main/java/com/yzq/scanx/sample/MinimalCrosshairOverlayView.kt) & [CustomStyledCaptureActivity.kt](app/src/main/java/com/yzq/scanx/sample/CustomStyledCaptureActivity.kt)
- Compose 插槽定制：[ComposeScanActivity.kt](app/src/main/java/com/yzq/scanx/sample/ComposeScanActivity.kt)
- View 内嵌连续扫码与去重切换：[EmbeddedViewScanActivity.kt](app/src/main/java/com/yzq/scanx/sample/EmbeddedViewScanActivity.kt)

---

## 解码引擎切换与自定义 SPI

引入引擎模块后自动按优先级生效（`ZXing-C++ (200) > ML Kit (180) > ZXing-Java (100)`），也可按需指定：

```kotlin
// 全局切换默认引擎
BarcodeDecoderRegistry.setDefaultFactory(MlKitDecoderFactory())

// 或仅在单次扫码配置中指定
ScanConfig.create {
    decoderFactoryClassName(ZxingCppDecoderFactory::class.java.name)
}
```

如需接入自研/商用引擎，实现 `BarcodeDecoder` 与 `BarcodeDecoderFactory`，并在 `META-INF/services/com.yzq.scanx.core.decoder.BarcodeDecoderFactory` 中注册即可自动被发现。

---

## 配置速查

### `ScanConfig` 核心配置项

| 参数 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `formats` | `BarcodeFormat.ALL` | 允许识别的码制集合（内置 `ALL` / `QR_ONLY` / `TWO_D` / `ONE_D`） |
| `fullScreenScan` | `true` | `true` 全屏识别；`false` 仅识别取景框内部裁剪区 |
| `continuousScan` | `false` | 是否连续扫码（`CaptureActivity` 默认单次返回，内嵌组件可开启连续扫码） |
| `deduplicationStrategy` | `Cooldown(1500L)` | 连续扫码去重策略：`Cooldown` / `DistinctInSession` / `UntilDisappeared` / `None` |
| `interactionMode` | `AUTO_RETURN` | `AUTO_RETURN`（命中微动效后自动返回）/ `TAP_TO_CONFIRM`（iOS 贴附点击确认） |
| `singleCodeConfirmDelayMs` | `160L` | `AUTO_RETURN` 模式下单码落点确认脉冲时长，设 `0` 立即返回 |
| `multiCodeSelectionEnabled` | `true` | 同帧命中多个不同条码时是否冻结画面并显示标点供用户选择 |
| `maxBarcodesPerFrame` | `5` | 单帧最多解码条码数量（范围 `1..10`） |
| `autoZoomEnabled` | `true` | 是否启用远距离小码自动变焦放大 |
| `maxAutoZoomRatio` | `4.0f` | 自动变焦倍率上限 |
| `doubleTapZoomEnabled` | `true` | 是否支持双击预览画面在 1x / 2x 之间快速切换 |
| `stableFrameCount` / `oneDStableFrameCount` | `1` / `2` | 二维码与一维码连续一致确认帧数（一维码默认 2 帧防误读） |
| `resolutionMode` | `BALANCED` | 分析帧分辨率档位：`BALANCED`（720p）/ `HIGH_ACCURACY`（1080p） |
| `showAlbum` / `showFlashlight` | `true` / `true` | 是否展示相册识图与手电筒按钮 |
| `autoPromptFlashlightInLowLight` | `true` | 暗光环境是否提示开启手电筒（默认亮度阈值 `55`） |
| `playBeep` / `vibrate` | `true` / `true` | 成功提示音（遵循系统静音模式）与无权限触觉反馈 |
| `tryInverted` | `true` | 是否支持暗底白码等反色条码识别 |
| `inactivityTimeoutMs` | `5 分钟` | 无操作自动退出省电超时，`<= 0` 关闭 |

### 支持的码制（15 种）

- **二维条码（4 种）**：`QR_CODE`、`DATA_MATRIX`、`AZTEC`、`PDF_417`
- **一维条码（11 种）**：`EAN_13`、`EAN_8`、`UPC_A`、`UPC_E`、`CODE_128`、`CODE_39`、`CODE_93`、`ITF`、`CODABAR`、`RSS_14`、`RSS_EXPANDED`

---

## 本地构建与发布

- **环境要求**：JDK 17 或 21、Android SDK 35
- **运行单元测试**：`./gradlew :scanx-core:testDebugUnitTest`
- **运行全模块 Lint**：`./gradlew lintDebug`
- **构建 R8 Release 示例包**：`./gradlew :app:assembleRelease`
- **发布到本地 Maven 验证**：`./gradlew publishToMavenLocal`
- **发布到 Maven Central（Central Portal）**：配置 `mavenCentralUsername`、`mavenCentralPassword` 与 GPG 签名属性后执行 `./gradlew publishAndReleaseToMavenCentral`

---

## License

MIT License. See [LICENSE.txt](LICENSE.txt).
