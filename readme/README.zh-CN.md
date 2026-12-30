<div align="center">

<img src="../assets/icon.png" alt="ScanX" width="88">

# ScanX

面向现代 Android 的多引擎扫码与生码框架（原 `yuzhiqiang1993/zxing` 的 3.0 重构版）：ZXing-C++ / 离线 ML Kit / 纯 Java 引擎通过 SPI 自由切换，原生支持 View 与 Jetpack Compose，自带多码同屏选点、iOS 贴附追踪、远距离自动变焦和 4 级无源码拷贝 UI 定制。

[English](../README.md) · **简体中文**

[![Android CI](https://img.shields.io/github/actions/workflow/status/yuzhiqiang1993/ScanX/ci.yml?branch=master&style=flat-square&label=CI)](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.xeonyu/scanx-core?style=flat-square&label=Maven%20Central&color=2ea44f)](https://central.sonatype.com/search?q=com.xeonyu+scanx)
[![API](https://img.shields.io/badge/API-24%2B-10B981?style=flat-square)](https://android-arsenal.com/api?level=24)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat-square)](https://kotlinlang.org)
[![License](https://img.shields.io/github/license/yuzhiqiang1993/ScanX?style=flat-square)](../LICENSE.txt)

[AI 一键接入](#ai-setup) · [核心能力](#features) · [工作原理](#how-it-works) · [模块与引擎](#modules) · [快速上手](#quick-start) · [怎么改 UI](#ui-customization) · [实拍截图](#screenshots) · [常见问题](#faq) · [2.x 升级](../MIGRATION.md)

</div>

<p align="center">
  <img src="../assets/screenshots/zh/home.png" alt="ScanX 场景目录与引擎切换" width="28%">&nbsp;&nbsp;
  <img src="../assets/screenshots/zh/multi-code.png" alt="多码同屏冻结选点" width="28%">&nbsp;&nbsp;
  <img src="../assets/screenshots/zh/generate-logo.png" alt="带 Logo 二维码与验码" width="28%">
</p>

<a name="ai-setup"></a>

## 懒得自己翻文档接入？复制下面这段话发给 AI

把下面这段提示词直接发给手头的 AI 编程助手（Antigravity、Claude Code、Codex、Cursor 等），并在最后一行补上你的业务需求。提示词里把坐标、包名、权限边界和真实 API 锁死了，省得 AI 凭旧记忆给你写出 2.x 的老代码：

```text
请在当前 Android 项目里帮我接入 ScanX 3.0（https://github.com/yuzhiqiang1993/ScanX ，原 yuzhiqiang1993/zxing 的 3.0 重构版）实现扫码/生码功能。

【硬性要求】
1. 只能使用 Maven Central 坐标 `com.xeonyu:scanx-*:3.1.0` 和包名 `com.yzq.scanx.*`。禁止使用废弃的 JitPack `com.github.yuzhiqiang1993:zxing`、`com.yzq.zxinglibrary`、`ZxingConfig` 或 `startActivityForResult`。
2. 动手前先看一遍项目的 Gradle 配置（`libs.versions.toml` 或 `build.gradle(.kts)`）、`minSdk`（要求 >= 24）以及目标页面是 View 还是 Jetpack Compose，按实际需要添加最小依赖：
   - UI 层按需选（都会自动传递 `scanx-core`）：
     - View 页面：`com.xeonyu:scanx-view:3.1.0`
     - Compose 页面：`com.xeonyu:scanx-compose:3.1.0`
     - 只要生码、相册识图或无头相机：`com.xeonyu:scanx-core:3.1.0`
   - 解码引擎（推荐选一项，引入后 SPI 自动生效，不加则用内置 ZXing-Java）：
     - 默认推荐：`com.xeonyu:scanx-zxingcpp:3.1.0`（优先级 200，C++20，16KB 对齐）
     - 弱光/远距备选：`com.xeonyu:scanx-mlkit:3.1.0`（优先级 180，离线无需 GMS，带原生自动变焦）
3. 权限与混淆边界：
   - 所有模块已内置 `consumer-rules.pro`，不要重复写混淆规则；也不要给宿主 Manifest 塞存储或震动权限。
   - 用全屏 `ScanBarcodeContract` 启动 `CaptureActivity` 时，相机权限申请已内置，宿主不用再手写申请流程。
   - 直接内嵌 `BarcodeScannerView` 或 Compose `BarcodeScanner` 时，必须由宿主先确保拿到 `Manifest.permission.CAMERA` 权限再绑定或渲染。
   - 相册识图使用 `ActivityResultContracts.PickVisualMedia` + `ImageBarcodeDecoder.decode(context, uri)`（多码用 `decodeAll`），不要查 `MediaStore.DATA`。
4. 改 UI 不要拷贝库源码：优先用 `ScanOverlayStyle` 调预设/配色，其次继承 `open class CaptureActivity` 重写钩子或在 Compose `BarcodeScanner(overlay = { ... })` 叠加 HUD，需要完全自绘时实现 `ScannerOverlay` 配合 `scannerView.setCustomOverlay(...)` 或在 Compose 插槽里自绘。

【真实 API 速查】
- 配置：`com.yzq.scanx.core.model.ScanConfig`（`ScanConfig.create { ... }` 或 `ScanConfig.Builder`）
  - 常用项：`formats(BarcodeFormat.ALL / QR_ONLY / ONE_D / TWO_D)`、`fullScreenScan(Boolean)`、`continuousScan(Boolean)`、`deduplicationStrategy(ScanDeduplicationStrategy.Cooldown / DistinctInSession / UntilDisappeared / None)`、`interactionMode(ScanInteractionMode.AUTO_RETURN / TAP_TO_CONFIRM)`、`multiCodeSelectionEnabled(Boolean)`、`autoZoomEnabled(Boolean)`、`doubleTapZoomEnabled(Boolean)`、`resolutionMode(AnalysisResolutionMode.BALANCED / HIGH_ACCURACY)`、`lensFacing(CameraLensFacing.BACK / FRONT)`、`oneDStableFrameCount(Int)`、`overlayStyle(ScanOverlayStyle)`、`decoderFactoryClassName(String?)`
- 样式：`com.yzq.scanx.core.model.ScanOverlayStyle`（预设 `ScanOverlayPreset.MODERN_BEAM / GRID_BEAM / CLASSIC_FRAME / IOS_TRACKING / MINIMAL`，快捷构造 `ScanOverlayStyle.iosTrackingPreset()`、`ScanOverlayStyle.oneDBarcodePreset()`、`ScanOverlayStyle.gridScanPreset()`）
- 全屏契约：`com.yzq.scanx.view.ScanBarcodeContract` -> 返回 `com.yzq.scanx.core.model.ScanResult`（`Success(data: BarcodeData)` / `Cancelled` / `Error(error: ScanError)`）
- View 内嵌：`com.yzq.scanx.view.BarcodeScannerView`，调用 `bindToLifecycle(lifecycleOwner, config, decoder, onResult)`；提供 `setCustomOverlay(view)`、`toggleTorch()`、`pauseScanning()`、`resumeScanning()`、`resetDeduplication()`、`capturePreviewSnapshot()`、`cameraState`、`trackedBarcodes`、`isMultiCodeFrozen`
- View 全屏扩展：继承 `open class com.yzq.scanx.view.CaptureActivity`（Manifest 里记得配 `android:theme="@style/ScanXTheme.Capture"`），可重写 `onCreateScanConfig`、`onCreateCustomOverlay`、`onCreateBottomExtensionView`、`onBarcodeConfirmed`、`onGalleryMultiBarcodesDecoded`
- Compose 内嵌：`com.yzq.scanx.compose.BarcodeScanner(onBarcodeDetected, modifier, state = rememberBarcodeScannerState(), config, decoder, onError, overlay = { DefaultScannerOverlay() })`；`overlay` 的 `ScannerOverlayScope` 直接暴露 `scannerState`、`cameraState`、`config`、`trackedBarcodes`、`frozenBarcodes`、`focusIndicator`、`onSelectBarcode`、`onRescan`、`onFramingRectChanged`
- 图片识图：`com.yzq.scanx.core.decoder.ImageBarcodeDecoder` -> `suspend fun decode / decodeAll(context, uri)`、`decodeBitmap / decodeBitmapAll(bitmap)`
- 语义解析：`com.yzq.scanx.core.decoder.BarcodeContentParser.parse(content)` -> `ParsedBarcodeContent`（`Url` / `Wifi` / `Email` / `Phone` / `Sms` / `Geo` / `Contact` / `PlainText`）
- 生码：`com.yzq.scanx.core.encode.QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))` / `generateBarcode(content, BarcodeOptions(...))` -> `Result<Bitmap>`

【我的需求】
（在这里写你的业务场景，例如：在首页加一个扫一扫按钮，拉起全屏扫码，开启多码选择和相册识图，扫完用 BarcodeContentParser 解析网址或 Wi-Fi。）
```

<a name="features"></a>

## 这次做了什么

老仓库写于 2017 年，Camera1、旧版存储权限和单引擎这套东西放到今天确实跟不上了。这次直接基于 Kotlin + CameraX 重新来过，顺带正式改名为 **ScanX**（2.x 历史代码与全部 Tag 完整保留在 [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) 分支）。

- **解码引擎按需插拔**：`scanx-core` 自带一份纯 Java ZXing 兜底，零 `.so` 体积增加；想要速度和识别率，直接多加一行 `scanx-zxingcpp`（C++20 原生，已适配 16KB 页对齐）或者 `scanx-mlkit`（离线 Bundled，无 GMS 国产机照跑），引入后 SPI 自动接管。
- **同屏多码冻结选点**：画面里同时出现 2 个以上的码会自动定格并在每个码中心标出呼吸圆点，点哪个返回哪个；相册识图同样支持单图多码弹窗选择。
- **类似 iOS 相机的实时贴附交互**：实时平滑四角框跟着条码走，底部浮出语义操作胶囊；默认命中自动返回（`AUTO_RETURN`），也可以一键切到点击确认（`TAP_TO_CONFIRM`）。
- **远距离小码自动拉近变焦**：ML Kit 原生变焦建议 + 通用面积占比拉近双通道；同时支持双指缩放与双击 1x/2x 切换，手动操作时自动变焦立即让权，不跟手抢焦。
- **连续扫码 4 种去重策略**：`Cooldown`（按内容独立冷却）、`DistinctInSession`（会话唯一盘点，支持一键重置）、`UntilDisappeared`（移出画面连续几帧后重置）、`None`（每帧回调）。
- **一维码专项优化**：宽矩形取景框预设（`2.2:1`）、1080p 高清分析帧档位、ZXing-Java 横竖屏 90° 自动补解和默认 2 帧一致防误读。
- **View 与 Jetpack Compose 都是原生写法**：View 侧有两行代码拉起的 `CaptureActivity` / `ScanBarcodeContract` 和可内嵌的 `BarcodeScannerView`；Compose 侧直接用 `androidx.camera:camera-compose` 的 `CameraXViewfinder` 写，不拿 `AndroidView` 套壳。
- **权限极简 + 零依赖语义解析**：库 Manifest 只声明 `CAMERA` 一个权限，不塞存储、震动或唤醒锁权限；相册识图走系统 Photo Picker；自带 `BarcodeContentParser` 解析 URL、Wi-Fi、电话、短信、邮件、经纬度与名片。

<a name="how-it-works"></a>

## 工作原理

```text
  宿主应用 UI
  ├── 全屏开箱：ScanBarcodeContract -> CaptureActivity（open class 钩子）
  ├── View 内嵌：BarcodeScannerView + ScannerOverlay（可插拔覆盖层）
  ├── Compose：  BarcodeScanner + ScannerOverlayScope（CameraXViewfinder）
  └── 无头接入：直接调 scanx-core（ImageBarcodeDecoder / QrCodeGenerator）
                                   │
                                   ▼
                        scanx-core 核心管线
      CameraSessionController · AutoZoomController · BarcodeFrameAnalyzer
        PreviewCoordinateMapper · ScanDeduplicator · BarcodeContentParser
                                   │
                      SPI：BarcodeDecoderRegistry
         ┌─────────────────────────┼─────────────────────────┐
         ▼                         ▼                         ▼
   scanx-zxingcpp             scanx-mlkit               scanx-core
  C++20（优先级 200）       离线 ML Kit（180）        ZXing-Java（100）
```

<a name="modules"></a>

## 模块与引擎怎么选

全部模块发布在 Maven Central 的 `com.xeonyu` 坐标族下，根包名为 `com.yzq.scanx`。

| 模块 | 坐标 | 负责什么 |
| :--- | :--- | :--- |
| `scanx-core` | `com.xeonyu:scanx-core:3.1.0` | 核心底座：CameraX 封装、自动变焦、去重、SPI 注册中心、内置 ZXing-Java、图片识图、语义解析、生码 |
| `scanx-view` | `com.xeonyu:scanx-view:3.1.0` | View 体系：`open class CaptureActivity`、`ScanBarcodeContract`、`BarcodeScannerView`、`ScannerOverlay`（传递 `scanx-core`） |
| `scanx-compose` | `com.xeonyu:scanx-compose:3.1.0` | Compose 体系：`BarcodeScanner`、`ScannerOverlayScope` 与可拆分拼装的 4 个覆盖层（传递 `scanx-core`） |
| `scanx-zxingcpp` | `com.xeonyu:scanx-zxingcpp:3.1.0` | C++20 原生引擎，基于官方 `io.github.zxing-cpp:android` |
| `scanx-mlkit` | `com.xeonyu:scanx-mlkit:3.1.0` | 离线 Bundled Google ML Kit 引擎 |

### 三个引擎的取舍

| 引擎 | 模块 | SPI 优先级 | 16KB 对齐 | 依赖 GMS | 同帧多码 | 自动变焦通道 | 怎么选 |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- | :--- |
| **ZXing-C++** | `scanx-zxingcpp` | `200` | 是 | 否 | 是 | 面积占比拉近 | **大多数项目直接选它**：快、码制全、体积适中 |
| **ML Kit（离线）** | `scanx-mlkit` | `180` | 是 | 否 | 是 | **原生预放大** + 面积拉近 | 经常扫弱光、畸变或远距离小码时选它，包体会大几 MB |
| **ZXing-Java** | `scanx-core` 自带 | `100` | 纯 Java | 否 | 是 | 面积占比拉近 | 死卡包体积、不想加任何 `.so` 时直接用默认即可 |

### 添加依赖

`build.gradle.kts`：

```kotlin
dependencies {
    val scanxVersion = "3.1.0"

    // 1. UI 层按需选（会自动传递 scanx-core）
    implementation("com.xeonyu:scanx-view:$scanxVersion")
    // implementation("com.xeonyu:scanx-compose:$scanxVersion")

    // 2. 解码引擎按需加（不加就用 scanx-core 自带的纯 Java ZXing）
    implementation("com.xeonyu:scanx-zxingcpp:$scanxVersion")
    // implementation("com.xeonyu:scanx-mlkit:$scanxVersion")
}
```

Version Catalog（`gradle/libs.versions.toml`）：

```toml
[versions]
scanx = "3.1.0"

[libraries]
scanx-core = { group = "com.xeonyu", name = "scanx-core", version.ref = "scanx" }
scanx-view = { group = "com.xeonyu", name = "scanx-view", version.ref = "scanx" }
scanx-compose = { group = "com.xeonyu", name = "scanx-compose", version.ref = "scanx" }
scanx-zxingcpp = { group = "com.xeonyu", name = "scanx-zxingcpp", version.ref = "scanx" }
scanx-mlkit = { group = "com.xeonyu", name = "scanx-mlkit", version.ref = "scanx" }
```

> R8 / ProGuard 规则已经随各 AAR 的 `consumer-rules.pro` 一起打进去了，混淆不用自己补规则。

<a name="quick-start"></a>

## 快速上手

### 1. 两行代码拉起全屏扫码（Activity / Fragment / Compose 通用）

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
            // PermissionDenied / CameraUnavailable / DecodeFailed
        }
    }
}

// 默认配置直接扫
scanLauncher.launch(ScanConfig())

// 快捷预设：iOS 贴附确认 / 一维码宽框
scanLauncher.launch(
    ScanConfig.create {
        interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
        overlayStyle(ScanOverlayStyle.iosTrackingPreset())
    }
)
scanLauncher.launch(
    ScanConfig.create {
        formats(BarcodeFormat.ONE_D)
        fullScreenScan(false)
        resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
        oneDStableFrameCount(2)
        overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
    }
)
```

### 2. Jetpack Compose 原生内嵌扫码

内嵌 `BarcodeScanner` 前需由宿主确保已授予 `Manifest.permission.CAMERA` 权限。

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
            DefaultScannerOverlay()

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

### 3. View 页面内嵌扫码与连续去重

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
        // Cooldown(1500L) / DistinctInSession / UntilDisappeared(6) / None
        deduplicationStrategy(ScanDeduplicationStrategy.DistinctInSession)
    },
    onResult = { data -> /* 处理连续扫码结果 */ },
)

// 盘点换批时清空去重历史
binding.scannerView.resetDeduplication()
```

### 4. 相册多码识图、语义解析与生码

```kotlin
// Photo Picker 免存储权限识图（单图多码）
val all: Result<BarcodeFrameResult> = ImageBarcodeDecoder.decodeAll(context, uri)

// 零依赖结构化语义解析
when (val parsed = BarcodeContentParser.parse(data.content)) {
    is ParsedBarcodeContent.Url -> openBrowser(parsed.url)
    is ParsedBarcodeContent.Wifi -> connectWifi(parsed.ssid, parsed.password, parsed.encryptionType)
    is ParsedBarcodeContent.Contact -> saveContact(parsed.name, parsed.phone, parsed.email)
    else -> copyText(data.content)
}

// 生成带圆角 Logo 的二维码或一维条码
val qr: Result<Bitmap> = QrCodeGenerator.generateQrCode(
    content = "https://github.com/yuzhiqiang1993/ScanX",
    options = QrCodeOptions(sizePx = 560, margin = 1, logo = logoBitmap, logoRatio = 0.22f),
)
val barcode: Result<Bitmap> = QrCodeGenerator.generateBarcode(
    content = "SCANX-300",
    options = BarcodeOptions(format = BarcodeFormat.CODE_128),
)
```

<a name="ui-customization"></a>

## 怎么改 UI（不用拷源码）

| 想要什么改动 | View 写法 | Compose 写法 |
| :--- | :--- | :--- |
| **L1 配色与预设** | `ScanOverlayPreset` + `ScanOverlayStyle.Builder` | 同左 |
| **L2 钩子与插槽** | 继承 `open class CaptureActivity`，重写 `onCreateScanConfig` / `onCreateCustomOverlay` / `onCreateBottomExtensionView` / `onBarcodeConfirmed` / `onGalleryMultiBarcodesDecoded` | `BarcodeScanner(overlay = { DefaultScannerOverlay(); ... })` |
| **L3 换掉整个覆盖层** | 实现 `ScannerOverlay` 调 `scannerView.setCustomOverlay(view)` | 在 `overlay` 插槽里自由组合子图层或全部自绘 |
| **L4 无头核心引擎** | 只引 `scanx-core`，组合 `CameraSessionController` + `BarcodeFrameAnalyzer` | 同左 |

```kotlin
// View 侧替换覆盖层只需要继承写 3 行（Manifest 注册时挂 @style/ScanXTheme.Capture）
class CustomCaptureActivity : CaptureActivity() {
    override fun onCreateCustomOverlay(): View = MyCustomOverlayView(this)
}
```

仓库自带按场景拆分好的完整示例源码，直接照抄就行：[多码同屏选择](../app/src/main/java/com/yzq/scanx/sample/MultiCodeScanActivity.kt) · [自定义覆盖层](../app/src/main/java/com/yzq/scanx/sample/CustomStyledCaptureActivity.kt) · [Compose 插槽](../app/src/main/java/com/yzq/scanx/sample/ComposeScanActivity.kt) · [内嵌 View 连续去重](../app/src/main/java/com/yzq/scanx/sample/EmbeddedViewScanActivity.kt) · [生码与多码验码](../app/src/main/java/com/yzq/scanx/sample/GenerateCodeActivity.kt)。

<details>
<summary><strong>ScanConfig 完整配置速查 & 支持的 15 种码制</strong></summary>

| 参数 | 默认值 | 作用 |
| :--- | :--- | :--- |
| `formats` | `BarcodeFormat.ALL` | 识别码制集合（内置 `ALL` / `QR_ONLY` / `TWO_D` / `ONE_D`） |
| `fullScreenScan` | `true` | `true` 全屏扫，`false` 只扫取景框内 |
| `continuousScan` | `false` | 是否连续扫码（内嵌组件开启） |
| `deduplicationStrategy` | `Cooldown(1500L)` | `Cooldown` / `DistinctInSession` / `UntilDisappeared` / `None` |
| `interactionMode` | `AUTO_RETURN` | `AUTO_RETURN` 自动返回；`TAP_TO_CONFIRM` iOS 贴附点击确认 |
| `singleCodeConfirmDelayMs` | `160L` | 自动返回前落点脉冲时长（ms），设为 `0` 立即返回 |
| `multiCodeSelectionEnabled` | `true` | 同帧扫到多个码时是否冻结画面并标圆点选择 |
| `maxBarcodesPerFrame` | `5` | 单帧最多解码数（`1..10`） |
| `autoZoomEnabled` | `true` | 远距离小码自动拉近变焦 |
| `maxAutoZoomRatio` | `4.0f` | 自动变焦上限倍率 |
| `doubleTapZoomEnabled` | `true` | 是否允许双击预览在 1x / 2x 之间切换 |
| `stableFrameCount` / `oneDStableFrameCount` | `1` / `2` | 二维码与一维码连续一致确认帧数 |
| `resolutionMode` | `BALANCED` | `BALANCED`（720p）/ `HIGH_ACCURACY`（1080p） |
| `lensFacing` | `BACK` | `CameraLensFacing.BACK`（后置）或 `FRONT`（前置，自动水平镜像对齐坐标） |
| `showAlbum` / `showFlashlight` | `true` / `true` | 默认扫码页是否显示相册与手电筒按钮 |
| `autoPromptFlashlightInLowLight` | `true` | 暗光时提示开灯（默认亮度阈值 `55`） |
| `playBeep` / `vibrate` | `true` / `true` | 静音感知提示音与无权限触觉反馈 |
| `tryInverted` | `true` | 支持暗底白码等反色码 |
| `inactivityTimeoutMs` | `5 分钟` | 无操作自动关闭省电，`<= 0` 关闭 |

**支持码制**：二维（`QR_CODE`、`DATA_MATRIX`、`AZTEC`、`PDF_417`）· 一维（`EAN_13`、`EAN_8`、`UPC_A`、`UPC_E`、`CODE_128`、`CODE_39`、`CODE_93`、`ITF`、`CODABAR`、`RSS_14`、`RSS_EXPANDED`）。

</details>

<a name="screenshots"></a>

## 界面截图

<table>
  <tr>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/home.png" alt="场景目录与三引擎切换" width="92%"><br>
      <sub><b>场景目录与三引擎切换</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/multi-code.png" alt="多码同屏冻结选点" width="92%"><br>
      <sub><b>多码同屏冻结选点</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/ios-tracking.png" alt="iOS 实时贴附与悬浮胶囊" width="92%"><br>
      <sub><b>iOS 实时贴附与悬浮胶囊</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/oned-barcode.png" alt="一维码宽框与自动变焦" width="92%"><br>
      <sub><b>一维码宽框与自动变焦</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/continuous-dedup.png" alt="内嵌连续扫码与 4 种去重" width="92%"><br>
      <sub><b>内嵌连续扫码与 4 种去重</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="../assets/screenshots/zh/generate-logo.png" alt="带 Logo 生码与引擎验码" width="92%"><br>
      <sub><b>带 Logo 生码与引擎验码</b></sub>
    </td>
  </tr>
</table>

<a name="faq"></a>

## 常见问题

<details>
<summary>为什么 3.0 要从 zxing 改名为 ScanX？</summary>

3.0 把 Camera1 和旧版单引擎全换掉了，底层变成 CameraX + 多引擎插拔（ZXing-C++、离线 ML Kit、纯 Java ZXing）。继续叫 `zxing` 既容易被人当成老古董套壳，模块名还会出现 `zxing-zxingcpp` 这种套娃感。2.x 历史代码和全部 Tag 都在 [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) 分支，老项目升级看 [MIGRATION.md](../MIGRATION.md)。

</details>

<details>
<summary>没有 Google Play 服务的国产手机能用 scanx-mlkit 吗？</summary>

可以。`scanx-mlkit` 用的是离线 Bundled 版本（`com.google.mlkit:barcode-scanning:17.3.0`），模型直接打在包里，不依赖 GMS，已在无 GMS 华为真机上实测通过。

</details>

<details>
<summary>怎么手动切引擎，或者接入自己的解码 SDK？</summary>

全局切换调 `BarcodeDecoderRegistry.setDefaultFactory(MlKitDecoderFactory())`；单次扫码切换在 `ScanConfig` 里填 `decoderFactoryClassName(...)`。要接自研或商用 SDK，实现 `BarcodeDecoder` 和 `BarcodeDecoderFactory`，再在 `META-INF/services/com.yzq.scanx.core.decoder.BarcodeDecoderFactory` 里声明全类名即可。

</details>

<details>
<summary>本地构建与发布命令</summary>

需要 JDK 17 或 21 + Android SDK 35：

```bash
./gradlew :scanx-core:testDebugUnitTest
./gradlew lintDebug
./gradlew :app:assembleRelease
./gradlew publishToMavenLocal
./gradlew publishAndReleaseToMavenCentral
```

</details>

## 支持

如果这个库帮你的项目省下了时间，顺手点个 Star 就是最大的鼓励。遇到 Bug 或有新想法欢迎直接提 [GitHub Issues](https://github.com/yuzhiqiang1993/ScanX/issues)，分支与提交约定见 [CONTRIBUTING.md](../CONTRIBUTING.md)。

<a href="https://star-history.com/#yuzhiqiang1993/ScanX&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=yuzhiqiang1993/ScanX&type=Date&theme=dark">
    <img alt="Star History" src="https://api.star-history.com/svg?repos=yuzhiqiang1993/ScanX&type=Date" width="600">
  </picture>
</a>

## License

[MIT License](../LICENSE.txt).
