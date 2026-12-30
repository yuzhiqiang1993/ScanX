# ScanX

[![Android CI](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml/badge.svg)](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/badge/Maven%20Central-com.xeonyu%3Ascanx-blue)](https://central.sonatype.com/search?q=com.xeonyu+scanx)
[![API](https://img.shields.io/badge/API-24%2B-brightgreen.svg)](https://android-arsenal.com/api?level=24)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF.svg)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE.txt)

原 `yuzhiqiang1993/zxing` 的 3.0 重构版。

老仓库写于 2017 年，Camera1、旧版存储权限和单引擎这套东西放到今天确实老了。这次直接基于 Kotlin + CameraX 重新来过，并正式更名为 **ScanX**——它早就不是单纯给 ZXing 套壳了。

> [一键复制给 AI 接入](#一键复制给-ai-接入) · [模块与引擎怎么选](#模块与引擎怎么选) · [快速上手](#快速上手) · [怎么改 UI](#怎么改-ui不用拷源码) · [配置速查](#配置速查) · [从 2.x 升级](MIGRATION.md) · [贡献与发版](CONTRIBUTING.md)
>
> 老项目如果还在用 2.x，历史代码和全部 Tag 都留在 [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) 分支。

---

## 这次做了什么

- **解码引擎按需插拔**：`scanx-core` 自带一份纯 Java ZXing 兜底，零 `.so` 体积增加。想要更快的识别速度，多加一行 `scanx-zxingcpp`（C++20 原生，已适配 16KB 内存页对齐）或者 `scanx-mlkit`（离线 Bundled，没装 Google Play 的国产机也能直接跑），引入后通过 SPI 自动生效，不需要改业务代码。
- **把扫码里最常见的一批痛点一起解决了**：
  - 画面里同时出现多个码，自动定格并在每个码上标出圆点，点哪个返回哪个；
  - 远距离小码自动拉近变焦，同时支持双指缩放和双击 1x/2x 切换，手动操作时自动变焦立即让权，不跟手抢焦；
  - 类似 iOS 相机的实时贴附四角框和底部操作胶囊，默认自动确认返回，也可以切到点击确认；
  - 连续扫码给了 4 种去重方式（按内容冷却、会话唯一、移出画面再入重置、不去重），做盘点、核销时不会对着一个码连扫十次；
  - 一维码单独配了宽取景框、1080p 清晰度档位、ZXing-Java 横竖屏 90° 自动补解和默认 2 帧防误读；
  - 自带零依赖的 `BarcodeContentParser`，扫完直接把 URL、Wi-Fi、电话、短信、邮件、经纬度、名片解成结构化对象。
- **View 和 Jetpack Compose 都给原生写法**：View 侧有两行代码拉起的 `CaptureActivity` / `ScanBarcodeContract` 和可内嵌的 `BarcodeScannerView`；Compose 侧直接基于 `androidx.camera:camera-compose` 的 `CameraXViewfinder` 写，不拿 `AndroidView` 套壳。
- **权限和接入成本压到最低**：`minSdk 24` / `compileSdk 35`，库里只声明 `CAMERA` 一个权限，不往宿主里塞存储、震动或唤醒锁权限；相册识图走系统 Photo Picker（支持单图多码）；各模块自带 ProGuard/R8 规则，不用手动配混淆。

---

## 一键复制给 AI 接入

平时用 **Cursor、Claude Code、Codex 或 Antigravity** 写代码的话，点代码块右上角复制下面这段，贴给 AI 并在最后一行写上你的具体需求就行。提示词里已经把坐标、包名、权限边界和真实 API 锁死了，省得 AI 凭旧记忆给你编出 2.x 的老写法。

```markdown
请在当前 Android 项目里帮我接入 ScanX 3.0（原 yuzhiqiang1993/zxing 的 3.0 重构版）实现扫码/生码功能。

【硬性要求】
1. 只能使用 Maven Central 坐标 `com.xeonyu:scanx-*:3.0.0` 和包名 `com.yzq.scanx.*`。禁止使用废弃的 JitPack `com.github.yuzhiqiang1993:zxing`、`com.yzq.zxinglibrary`、`ZxingConfig` 或 `startActivityForResult`。
2. 动手前先看一遍项目的 Gradle 配置（`libs.versions.toml` 或 `build.gradle(.kts)`）、`minSdk`（要求 >= 24）以及目标页面是 View 还是 Jetpack Compose，按实际需要添加最小依赖：
   - UI 层按需选（都会自动传递 `scanx-core`）：
     - View 页面：`com.xeonyu:scanx-view:3.0.0`
     - Compose 页面：`com.xeonyu:scanx-compose:3.0.0`
     - 只要生码、相册识图或无头相机：`com.xeonyu:scanx-core:3.0.0`
   - 解码引擎（推荐选一项，引入后 SPI 自动生效，不加则用内置 ZXing-Java）：
     - 默认推荐：`com.xeonyu:scanx-zxingcpp:3.0.0`（优先级 200，C++20，16KB 对齐）
     - 弱光/远距备选：`com.xeonyu:scanx-mlkit:3.0.0`（优先级 180，离线无需 GMS，带原生自动变焦）
3. 权限与混淆边界：
   - 所有模块已内置 `consumer-rules.pro`，不要重复写混淆规则；也不要给宿主 Manifest 塞存储或震动权限。
   - 用全屏 `ScanBarcodeContract` 启动 `CaptureActivity` 时，相机权限申请已内置，宿主不用再手写申请流程。
   - 直接内嵌 `BarcodeScannerView` 或 Compose `BarcodeScanner` 时，必须由宿主先确保拿到 `Manifest.permission.CAMERA` 权限再绑定或渲染。
   - 相册识图使用 `ActivityResultContracts.PickVisualMedia` + `ImageBarcodeDecoder.decode(context, uri)`（多码用 `decodeAll`），不要查 `MediaStore.DATA`。
4. 改 UI 不要拷贝库源码：优先用 `ScanOverlayStyle` 调预设/配色，其次继承 `open class CaptureActivity` 重写钩子或在 Compose `BarcodeScanner(overlay = { ... })` 叠加 HUD，需要完全自绘时实现 `ScannerOverlay` 配合 `scannerView.setCustomOverlay(...)` 或在 Compose 插槽里自绘。

【真实 API 速查】
- 配置：`com.yzq.scanx.core.model.ScanConfig`（`ScanConfig.create { ... }` 或 `ScanConfig.Builder`）
  - 常用项：`formats(BarcodeFormat.ALL / QR_ONLY / ONE_D / TWO_D)`、`fullScreenScan(Boolean)`、`continuousScan(Boolean)`、`deduplicationStrategy(ScanDeduplicationStrategy.Cooldown / DistinctInSession / UntilDisappeared / None)`、`interactionMode(ScanInteractionMode.AUTO_RETURN / TAP_TO_CONFIRM)`、`multiCodeSelectionEnabled(Boolean)`、`autoZoomEnabled(Boolean)`、`doubleTapZoomEnabled(Boolean)`、`resolutionMode(AnalysisResolutionMode.BALANCED / HIGH_ACCURACY)`、`oneDStableFrameCount(Int)`、`overlayStyle(ScanOverlayStyle)`、`decoderFactoryClassName(String?)`
- 样式：`com.yzq.scanx.core.model.ScanOverlayStyle`（预设 `ScanOverlayPreset.MODERN_BEAM / CLASSIC_FRAME / IOS_TRACKING / MINIMAL`，快捷构造 `ScanOverlayStyle.iosTrackingPreset()`、`ScanOverlayStyle.oneDBarcodePreset()`）
- 全屏契约：`com.yzq.scanx.view.ScanBarcodeContract` -> 返回 `com.yzq.scanx.core.model.ScanResult`（`Success(data: BarcodeData)` / `Cancelled` / `Error(error: ScanError)`）
- View 内嵌：`com.yzq.scanx.view.BarcodeScannerView`，调用 `bindToLifecycle(lifecycleOwner, config, decoder, onResult)`；提供 `setCustomOverlay(view)`、`toggleTorch()`、`pauseScanning()`、`resumeScanning()`、`resetDeduplication()`、`cameraState`、`trackedBarcodes`、`isMultiCodeFrozen`
- View 全屏扩展：继承 `open class com.yzq.scanx.view.CaptureActivity`（Manifest 里记得配 `android:theme="@style/ScanXTheme.Capture"`），可重写 `onCreateScanConfig`、`onCreateCustomOverlay`、`onBarcodeConfirmed`、`onGalleryMultiBarcodesDecoded`
- Compose 内嵌：`com.yzq.scanx.compose.BarcodeScanner(onBarcodeDetected, modifier, state = rememberBarcodeScannerState(), config, decoder, onError, overlay = { DefaultScannerOverlay() })`；`overlay` 的 `ScannerOverlayScope` 直接暴露 `scannerState`、`cameraState`、`config`、`trackedBarcodes`、`frozenBarcodes`、`focusIndicator`、`onSelectBarcode`、`onRescan`、`onFramingRectChanged`
- 图片识图：`com.yzq.scanx.core.decoder.ImageBarcodeDecoder` -> `suspend fun decode / decodeAll(context, uri)`、`decodeBitmap / decodeBitmapAll(bitmap)`
- 语义解析：`com.yzq.scanx.core.decoder.BarcodeContentParser.parse(content)` -> `ParsedBarcodeContent`（`Url` / `Wifi` / `Email` / `Phone` / `Sms` / `Geo` / `Contact` / `PlainText`）
- 生码：`com.yzq.scanx.core.encode.QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))` / `generateBarcode(content, BarcodeOptions(...))` -> `Result<Bitmap>`

【我的需求】
（在这里补充你的业务场景，例如：在首页加一个扫一扫按钮，拉起全屏扫码，开启多码选择和相册识图，扫完用 BarcodeContentParser 解析网址或 Wi-Fi。）
```

---

## 模块与引擎怎么选

全部模块发布在 Maven Central 的 `com.xeonyu` 组下，根包名统一为 `com.yzq.scanx`。

| 模块 | 坐标 | 负责什么 |
| :--- | :--- | :--- |
| `scanx-core` | `com.xeonyu:scanx-core:3.0.0` | 核心底座：CameraX 封装、自动变焦、去重、SPI 注册中心、内置 ZXing-Java 引擎、图片识图、语义解析、生码 |
| `scanx-view` | `com.xeonyu:scanx-view:3.0.0` | View 体系：`open class CaptureActivity`、`ScanBarcodeContract`、`BarcodeScannerView`、`ScannerOverlay`（传递 `scanx-core`） |
| `scanx-compose` | `com.xeonyu:scanx-compose:3.0.0` | Compose 体系：`BarcodeScanner`、`ScannerOverlayScope` 及可拆分组合的 4 个覆盖层（传递 `scanx-core`） |
| `scanx-zxingcpp` | `com.xeonyu:scanx-zxingcpp:3.0.0` | C++20 原生引擎，基于官方 `io.github.zxing-cpp:android` |
| `scanx-mlkit` | `com.xeonyu:scanx-mlkit:3.0.0` | 离线 Bundled Google ML Kit 引擎 |

### 三个引擎的取舍

| 引擎 | 模块 | SPI 优先级 | 16KB 对齐 | 依赖 GMS | 同帧多码 | 自动变焦通道 | 怎么选 |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- | :--- |
| **ZXing-C++** | `scanx-zxingcpp` | `200` | 是 | 否 | 是 | 面积占比拉近 | **大多数项目直接选它**：快、码制全、体积适中 |
| **ML Kit（离线）** | `scanx-mlkit` | `180` | 是 | 否 | 是 | **原生预放大** + 面积拉近 | 经常扫弱光、畸变或远距离小码时选它，就是安装包会大几 MB |
| **ZXing-Java** | `scanx-core` 自带 | `100` | 纯 Java | 否 | 是 | 面积占比拉近 | 死卡包体积、不想加任何 `.so` 时直接用默认即可 |

### 添加依赖

`build.gradle.kts`：

```kotlin
dependencies {
    val scanxVersion = "3.0.0"

    // 1. UI 层二选一（会自动传递 scanx-core）
    implementation("com.xeonyu:scanx-view:$scanxVersion")
    // implementation("com.xeonyu:scanx-compose:$scanxVersion")

    // 2. 解码引擎按需加（不加就用 scanx-core 自带的纯 Java ZXing）
    implementation("com.xeonyu:scanx-zxingcpp:$scanxVersion")
    // implementation("com.xeonyu:scanx-mlkit:$scanxVersion")
}
```

如果项目用 `gradle/libs.versions.toml`：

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

R8 / ProGuard 规则已经随各个 AAR 的 `consumer-rules.pro` 一起打进去了，混淆时不需要自己补规则。

---

## 快速上手

### 1. 两行代码拉起全屏扫码

Activity、Fragment 里直接注册 `ScanBarcodeContract`，Compose 里用 `rememberLauncherForActivityResult(ScanBarcodeContract())` 一样能调。相机权限申请、拒绝跳转设置、相册多码识图、暗光亮灯提示、多码选点和自动变焦都已经配好。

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

// 按需微调配置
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
                .cornerColor(0xFF10B981.toInt())
                .scanLineColor(0xFF10B981.toInt())
                .hintText("对准二维码或条形码")
                .build()
        )
    }
)
```

### 2. iOS 贴附确认 & 一维码宽框预设

这两个高频场景不用自己一项项凑参数，直接套预设就行：

```kotlin
// 类似 iOS 相机：无遮罩，实时黄色四角框贴着码走，点码或下方胶囊确认返回
val iosConfig = ScanConfig.create {
    interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
    overlayStyle(ScanOverlayStyle.iosTrackingPreset())
}

// 扫一维商品/快递条码：宽矩形取景框 + 1080p 清晰度 + 连续 2 帧一致防误读
val oneDConfig = ScanConfig.create {
    formats(BarcodeFormat.ONE_D)
    fullScreenScan(false)
    resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
    oneDStableFrameCount(2)
    overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
}
```

### 3. Jetpack Compose 原生内嵌扫码

这里有个细节：直接内嵌 `BarcodeScanner` 时，记得先由宿主申请好 `Manifest.permission.CAMERA` 再渲染它。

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
            // 先画默认覆盖层（取景框、实时贴附框、多码呼吸标点、对焦圈）
            DefaultScannerOverlay()

            // 再直接叠业务自己的按钮或信息条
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

如果不想要默认覆盖层，删掉 `DefaultScannerOverlay()`，直接在 `overlay` 里拼 `ScanOverlay`、`BarcodeTrackingOverlay`、`MultiBarcodeMarkerOverlay`、`FocusIndicatorOverlay` 或者自己写 Composable 都可以。

### 4. View 页面内嵌扫码和连续去重

和 Compose 一样，内嵌 `BarcodeScannerView` 前需要先保证已拿到相机权限。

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
        // 4 种去重策略：Cooldown(1500L) / DistinctInSession / UntilDisappeared(6) / None
        deduplicationStrategy(ScanDeduplicationStrategy.DistinctInSession)
    },
    onResult = { data -> /* 处理连续扫码结果 */ },
)

// 盘点换一批货时，清空已扫记录
binding.scannerView.resetDeduplication()
```

### 5. 相册 / Bitmap 识图（支持单图多码）

```kotlin
val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
        lifecycleScope.launch {
            // 只要第一个码
            val single: Result<BarcodeData> = ImageBarcodeDecoder.decode(this@MainActivity, uri)

            // 或者把图里所有码一次全解出来
            val all: Result<BarcodeFrameResult> = ImageBarcodeDecoder.decodeAll(this@MainActivity, uri)
            all.onSuccess { frame -> /* frame.barcodes */ }
        }
    }
}
photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
```

### 6. 结构化语义解析

不想为了区分二维码是网址还是 Wi-Fi 再多引一个库，直接调 `BarcodeContentParser`：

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

### 7. 生成二维码和一维码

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

## 怎么改 UI（不用拷源码）

以前用老版本最头疼的事就是产品改个扫描框或加个按钮，只能把 `CaptureActivity` 整套源码拷进项目里改。3.0 按改动幅度分了四层：

| 想要什么改动 | View 写法 | Compose 写法 |
| :--- | :--- | :--- |
| 换配色、圆角、光束/经典/iOS/宽框样式 | `ScanOverlayPreset` + `ScanOverlayStyle.Builder` | 同左 |
| 保留扫码页流程，改配置、拦截结果或换多码弹窗 | 继承 `open class CaptureActivity`，重写对应钩子 | `BarcodeScanner(overlay = { DefaultScannerOverlay(); ... })` |
| 彻底换掉扫描框、贴附动效和多码选点样式 | 实现 `ScannerOverlay`，调 `scannerView.setCustomOverlay(view)` | 在 `overlay` 插槽里自由组合子图层或全部自绘 |
| 项目里已有相机预览，只要解码、变焦和去重能力 | 只依赖 `scanx-core`，直接组合 `CameraSessionController` / `BarcodeFrameAnalyzer` | 同左 |

View 侧如果只是想换掉默认取景覆盖层，继承 `CaptureActivity` 写三行就够了：

```kotlin
class CustomCaptureActivity : CaptureActivity() {
    override fun onCreateCustomOverlay(): View = MyCustomOverlayView(this) // 实现 ScannerOverlay
}
```

注册 Activity 时记得挂上库里的沉浸主题：

```xml
<activity
    android:name=".CustomCaptureActivity"
    android:exported="false"
    android:theme="@style/ScanXTheme.Capture" />
```

Demo 里已经把几种常见改法都写成了可运行的参考代码：
- 自定义 View 覆盖层：[MinimalCrosshairOverlayView.kt](app/src/main/java/com/yzq/scanx/sample/MinimalCrosshairOverlayView.kt) / [CustomStyledCaptureActivity.kt](app/src/main/java/com/yzq/scanx/sample/CustomStyledCaptureActivity.kt)
- Compose 插槽叠加状态条与模式切换：[ComposeScanActivity.kt](app/src/main/java/com/yzq/scanx/sample/ComposeScanActivity.kt)
- 内嵌 View 连续扫码与去重切换：[EmbeddedViewScanActivity.kt](app/src/main/java/com/yzq/scanx/sample/EmbeddedViewScanActivity.kt)

---

## 切换或扩展解码引擎

同时引入多个引擎模块时，默认按优先级自动选（`ZXing-C++ 200 > ML Kit 180 > ZXing-Java 100`）。需要手工指定时可以全局切，也可以只对某一次扫码生效：

```kotlin
// 全局切换默认引擎
BarcodeDecoderRegistry.setDefaultFactory(MlKitDecoderFactory())

// 只在某一次扫码里切引擎
ScanConfig.create {
    decoderFactoryClassName(ZxingCppDecoderFactory::class.java.name)
}
```

如果手里有自研或商用解码 SDK，实现 `BarcodeDecoder` 和 `BarcodeDecoderFactory`，在 `META-INF/services/com.yzq.scanx.core.decoder.BarcodeDecoderFactory` 里声明全类名，ScanX 就能自动接进来。

---

## 配置速查

### `ScanConfig` 常用项

| 参数 | 默认值 | 作用 |
| :--- | :--- | :--- |
| `formats` | `BarcodeFormat.ALL` | 要识别的码制集合（内置 `ALL` / `QR_ONLY` / `TWO_D` / `ONE_D`） |
| `fullScreenScan` | `true` | `true` 全屏扫，`false` 只扫取景框内 |
| `continuousScan` | `false` | 是否连续扫码（`CaptureActivity` 默认单次返回，内嵌组件可打开） |
| `deduplicationStrategy` | `Cooldown(1500L)` | 连续扫码去重策略：`Cooldown` / `DistinctInSession` / `UntilDisappeared` / `None` |
| `interactionMode` | `AUTO_RETURN` | `AUTO_RETURN` 命中后微动效返回；`TAP_TO_CONFIRM` 贴附后点击确认 |
| `singleCodeConfirmDelayMs` | `160L` | 自动返回前落点脉冲时长（ms），设为 `0` 立即返回 |
| `multiCodeSelectionEnabled` | `true` | 同帧扫到多个码时是否冻结画面、出圆点让用户选 |
| `maxBarcodesPerFrame` | `5` | 单帧最多解码条码数（`1..10`） |
| `autoZoomEnabled` | `true` | 远距离小码自动拉近变焦 |
| `maxAutoZoomRatio` | `4.0f` | 自动变焦最大倍率上限 |
| `doubleTapZoomEnabled` | `true` | 是否允许双击预览在 1x / 2x 之间切换 |
| `stableFrameCount` / `oneDStableFrameCount` | `1` / `2` | 二维码与一维码连续一致确认帧数 |
| `resolutionMode` | `BALANCED` | 分析帧清晰度：`BALANCED`（720p）/ `HIGH_ACCURACY`（1080p） |
| `showAlbum` / `showFlashlight` | `true` / `true` | 默认扫码页是否显示相册与手电筒按钮 |
| `autoPromptFlashlightInLowLight` | `true` | 暗光时是否提示开灯（默认亮度阈值 `55`） |
| `playBeep` / `vibrate` | `true` / `true` | 提示音（跟随系统静音）和无权限触觉反馈 |
| `tryInverted` | `true` | 是否尝试识别深底白码等反色码 |
| `inactivityTimeoutMs` | `5 分钟` | 长时间无操作自动关闭省电，`<= 0` 关闭 |

### 支持的码制（15 种）

- **二维码**：`QR_CODE`、`DATA_MATRIX`、`AZTEC`、`PDF_417`
- **一维码**：`EAN_13`、`EAN_8`、`UPC_A`、`UPC_E`、`CODE_128`、`CODE_39`、`CODE_93`、`ITF`、`CODABAR`、`RSS_14`、`RSS_EXPANDED`

---

## 本地构建与发布

需要 JDK 17 或 21 + Android SDK 35：

```bash
# 单元测试
./gradlew :scanx-core:testDebugUnitTest

# 全模块 Lint
./gradlew lintDebug

# R8 混淆 Release 示例包
./gradlew :app:assembleRelease

# 发布到本地 Maven 检查产物
./gradlew publishToMavenLocal

# 配置 Maven Central 凭证与 GPG 签名后发正式版
./gradlew publishAndReleaseToMavenCentral
```

---

## License

MIT License. See [LICENSE.txt](LICENSE.txt).
