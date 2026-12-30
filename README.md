<div align="center">

<img src="assets/icon.png" alt="ScanX" width="88">

# ScanX

A modern, multi-engine barcode & QR scanning and generation framework for Android (the 3.0 evolution of `yuzhiqiang1993/zxing`): pluggable ZXing-C++ / offline ML Kit / pure-Java engines via SPI, first-class View & Jetpack Compose APIs, multi-barcode same-screen selection, iOS-style live tracking, auto-zoom, and 4-level UI customization—without copying library source.

**English** · [简体中文](readme/README.zh-CN.md)

[![Android CI](https://img.shields.io/github/actions/workflow/status/yuzhiqiang1993/ScanX/ci.yml?branch=master&style=flat-square&label=CI)](https://github.com/yuzhiqiang1993/ScanX/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.xeonyu/scanx-core?style=flat-square&label=Maven%20Central&color=2ea44f)](https://central.sonatype.com/search?q=com.xeonyu+scanx)
[![API](https://img.shields.io/badge/API-24%2B-10B981?style=flat-square)](https://android-arsenal.com/api?level=24)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat-square)](https://kotlinlang.org)
[![License](https://img.shields.io/github/license/yuzhiqiang1993/ScanX?style=flat-square)](LICENSE.txt)

[AI Quick Integration](#ai-setup) · [Features](#features) · [How It Works](#how-it-works) · [Modules & Engines](#modules) · [Quick Start](#quick-start) · [UI Customization](#ui-customization) · [Screenshots](#screenshots) · [FAQ](#faq) · [2.x Migration](MIGRATION.md)

</div>

<p align="center">
  <img src="assets/screenshots/en/home.png" alt="ScanX Home & Engine Switcher" width="28%">&nbsp;&nbsp;
  <img src="assets/screenshots/en/multi-code.png" alt="Multi-Barcode Same-Screen Selection" width="28%">&nbsp;&nbsp;
  <img src="assets/screenshots/en/generate-logo.png" alt="QR Code with Custom Logo & Verification" width="28%">
</p>

<a name="ai-setup"></a>

## New to Integrating? Copy This Prompt and Send It to Your AI

Paste the prompt below into any AI coding assistant (Antigravity, Claude Code, Codex, Cursor, etc.) and append your specific requirement at the bottom. It locks down the exact Maven Central coordinates, package names, permission boundaries, and real 3.0 APIs so your AI won't hallucinate deprecated 2.x `ZxingConfig` code:

```text
Please integrate ScanX 3.0 (https://github.com/yuzhiqiang1993/ScanX, the 3.0 rewrite of yuzhiqiang1993/zxing) into this Android project for barcode/QR scanning or generation.

Hard rules:
1. Use ONLY Maven Central coordinates `com.xeonyu:scanx-*:3.1.0` and package `com.yzq.scanx.*`. Never use deprecated JitPack `com.github.yuzhiqiang1993:zxing`, `com.yzq.zxinglibrary`, `ZxingConfig`, or `startActivityForResult`.
2. Inspect this project's Gradle setup (`libs.versions.toml` or `build.gradle(.kts)`), `minSdk` (requires >= 24), and whether the target screen uses View or Jetpack Compose first, then add minimal dependencies:
   - UI module (transitively includes `scanx-core`):
     - View: `com.xeonyu:scanx-view:3.1.0`
     - Compose: `com.xeonyu:scanx-compose:3.1.0`
     - Headless / image decoding / QR generation only: `com.xeonyu:scanx-core:3.1.0`
   - Engine module (optional; discovered automatically via SPI; omitting falls back to built-in pure-Java ZXing):
     - Recommended: `com.xeonyu:scanx-zxingcpp:3.1.0` (priority 200, C++20, 16KB page-aligned)
     - Low-light / distant codes: `com.xeonyu:scanx-mlkit:3.1.0` (priority 180, offline bundled, no GMS required, native auto-zoom)
3. Permissions & R8:
   - Consumer ProGuard/R8 rules are bundled in every AAR; do not add redundant keep rules, and never add storage or vibrate permissions to the host manifest.
   - Full-screen `ScanBarcodeContract` -> `CaptureActivity` already handles `CAMERA` permission requests and denied-settings prompts internally.
   - Embedded `BarcodeScannerView` or Compose `BarcodeScanner` requires the host screen to grant `Manifest.permission.CAMERA` before binding/rendering.
   - For gallery decoding, use `ActivityResultContracts.PickVisualMedia` + `ImageBarcodeDecoder.decode(context, uri)` (or `decodeAll` for multi-code images). Never query `MediaStore.DATA`.
4. Do not copy library source files to customize UI: start with `ScanOverlayStyle` (L1), subclass `open class CaptureActivity` or use Compose `BarcodeScanner(overlay = { ... })` (L2), or implement `ScannerOverlay` with `scannerView.setCustomOverlay(view)` / custom Compose overlay (L3).

Exact 3.0 API reference:
- Config: `com.yzq.scanx.core.model.ScanConfig` (`ScanConfig.create { ... }` or `ScanConfig.Builder`)
  - Key options: `formats(BarcodeFormat.ALL / QR_ONLY / ONE_D / TWO_D)`, `fullScreenScan(Boolean)`, `continuousScan(Boolean)`, `deduplicationStrategy(ScanDeduplicationStrategy.Cooldown / DistinctInSession / UntilDisappeared / None)`, `interactionMode(ScanInteractionMode.AUTO_RETURN / TAP_TO_CONFIRM)`, `multiCodeSelectionEnabled(Boolean)`, `autoZoomEnabled(Boolean)`, `doubleTapZoomEnabled(Boolean)`, `resolutionMode(AnalysisResolutionMode.BALANCED / HIGH_ACCURACY)`, `lensFacing(CameraLensFacing.BACK / FRONT)`, `oneDStableFrameCount(Int)`, `overlayStyle(ScanOverlayStyle)`, `decoderFactoryClassName(String?)`
- Style: `com.yzq.scanx.core.model.ScanOverlayStyle` (`ScanOverlayPreset.MODERN_BEAM / GRID_BEAM / CLASSIC_FRAME / IOS_TRACKING / MINIMAL`; presets `ScanOverlayStyle.iosTrackingPreset()`, `ScanOverlayStyle.oneDBarcodePreset()`, `ScanOverlayStyle.gridScanPreset()`)
- Full-screen contract: `com.yzq.scanx.view.ScanBarcodeContract` -> `com.yzq.scanx.core.model.ScanResult` (`Success(data: BarcodeData)` / `Cancelled` / `Error(error: ScanError)`)
- View embedded: `com.yzq.scanx.view.BarcodeScannerView` (`bindToLifecycle(lifecycleOwner, config, decoder, onResult)`, `setCustomOverlay(view)`, `toggleTorch()`, `pauseScanning()`, `resumeScanning()`, `resetDeduplication()`, `capturePreviewSnapshot()`, `cameraState`, `trackedBarcodes`, `isMultiCodeFrozen`)
- View subclassing: `open class com.yzq.scanx.view.CaptureActivity` (set `android:theme="@style/ScanXTheme.Capture"` in manifest; override `onCreateScanConfig`, `onCreateCustomOverlay`, `onCreateBottomExtensionView`, `onBarcodeConfirmed`, `onGalleryMultiBarcodesDecoded`)
- Compose native: `com.yzq.scanx.compose.BarcodeScanner(onBarcodeDetected, modifier, state = rememberBarcodeScannerState(), config, decoder, onError, overlay = { DefaultScannerOverlay() })` where `ScannerOverlayScope` exposes `scannerState`, `cameraState`, `config`, `trackedBarcodes`, `frozenBarcodes`, `focusIndicator`, `onSelectBarcode`, `onRescan`, `onFramingRectChanged`
- Image decoding: `com.yzq.scanx.core.decoder.ImageBarcodeDecoder` (`decode` / `decodeAll(context, uri)`, `decodeBitmap` / `decodeBitmapAll(bitmap)`)
- Semantic parser: `com.yzq.scanx.core.decoder.BarcodeContentParser.parse(content)` -> `ParsedBarcodeContent` (`Url` / `Wifi` / `Email` / `Phone` / `Sms` / `Geo` / `Contact` / `PlainText`)
- Generation: `com.yzq.scanx.core.encode.QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))` / `generateBarcode(content, BarcodeOptions(...))` -> `Result<Bitmap>`

My requirement:
(Describe what you want here—e.g. add a scan button on Home that supports multi-barcode selection and gallery decoding, then parse URL / Wi-Fi payloads with BarcodeContentParser.)
```

## Features

- **Pluggable multi-engine decoding via SPI**: Ships with pure-Java ZXing in `scanx-core` (zero native `.so` overhead). Drop in `scanx-zxingcpp` (C++20 native, 16KB page-aligned) or `scanx-mlkit` (offline bundled, works without Google Play Services) and ScanX automatically selects the highest-priority engine—or register your own `BarcodeDecoder`.
- **Multi-barcode same-screen selection**: When multiple codes appear in a single frame, ScanX freezes the live preview and renders pulsing markers over each code so users tap the exact one they want (or tap to rescan). Single-image gallery multi-barcode decoding is supported too.
- **iOS-style live tracking & tap-to-confirm**: Smooth corner tracking brackets follow barcodes in real time with an optional floating action capsule. Keep default `AUTO_RETURN` for instant speed, or opt into `TAP_TO_CONFIRM` for immersive iOS Camera-like selection.
- **Auto-zoom for distant small barcodes**: Combines ML Kit 17.3 native zoom suggestions with a generic area-ratio zoom controller. Pinch-to-zoom and double-tap `1x / 2x` zoom immediately yield control back to the user so auto-zoom never fights manual gestures.
- **Continuous scanning with 4 deduplication strategies**: Pick `Cooldown` (per-content cooldown), `DistinctInSession` (inventory/check-in mode with one-call reset), `UntilDisappeared` (triggers once until code leaves the frame), or `None`.
- **1D barcode optimization**: Wide-frame preset (`2.2:1`), `HIGH_ACCURACY` (1080p) analysis resolution mode, 0°/90° orthogonal fallback for ZXing-Java, and 2-frame consistency confirmation by default to avoid partial 1D misreads.
- **Native View & Jetpack Compose APIs**: Drop-in `CaptureActivity` / `ScanBarcodeContract`, embeddable `BarcodeScannerView`, and native `BarcodeScanner` Composable built directly on `androidx.camera:camera-compose` (`CameraXViewfinder` + `MutableCoordinateTransformer`)—no `AndroidView` wrapper.
- **Minimal permission footprint & zero-dependency payload parser**: Library manifests declare only `CAMERA` (no storage, vibrate, or wake-lock permissions). Gallery scanning uses Android Photo Picker; `BarcodeContentParser` parses URL, Wi-Fi, Email, Phone, SMS, Geo, and vCard/MeCard out of the box.

## How It Works

```text
  Host App UI
  ├── Full-Screen: ScanBarcodeContract -> CaptureActivity (open class hooks)
  ├── View Embed:  BarcodeScannerView + ScannerOverlay (pluggable View overlay)
  ├── Compose:     BarcodeScanner + ScannerOverlayScope (CameraXViewfinder)
  └── Headless:    scanx-core directly (ImageBarcodeDecoder / QrCodeGenerator)
                                   │
                                   ▼
                        scanx-core Pipeline
      CameraSessionController · AutoZoomController · BarcodeFrameAnalyzer
        PreviewCoordinateMapper · ScanDeduplicator · BarcodeContentParser
                                   │
                        SPI: BarcodeDecoderRegistry
         ┌─────────────────────────┼─────────────────────────┐
         ▼                         ▼                         ▼
   scanx-zxingcpp             scanx-mlkit               scanx-core
  C++20 (prio 200)       Offline ML Kit (180)        ZXing-Java (100)
```

<a name="modules"></a>

## Modules & Engines

All artifacts publish to Maven Central under group `com.xeonyu` with root package `com.yzq.scanx`.

| Module | Maven Central Coordinate | Responsibility |
| :--- | :--- | :--- |
| `scanx-core` | `com.xeonyu:scanx-core:3.1.0` | CameraX pipeline, auto-zoom, deduplicator, SPI registry, pure-Java ZXing fallback, gallery decoding, semantic parser, QR/barcode generation |
| `scanx-view` | `com.xeonyu:scanx-view:3.1.0` | `open class CaptureActivity`, `ScanBarcodeContract`, `BarcodeScannerView`, `ScanOverlayView`, `ScannerOverlay` (transitively brings `scanx-core`) |
| `scanx-compose` | `com.xeonyu:scanx-compose:3.1.0` | Native Compose `BarcodeScanner`, `ScannerOverlayScope`, and composable overlay layers (transitively brings `scanx-core`) |
| `scanx-zxingcpp` | `com.xeonyu:scanx-zxingcpp:3.1.0` | Recommended C++20 native engine backed by `io.github.zxing-cpp:android` |
| `scanx-mlkit` | `com.xeonyu:scanx-mlkit:3.1.0` | Offline bundled Google ML Kit barcode engine |

### Choosing a Decoding Engine

| Engine | Module | SPI Priority | 16KB Page Aligned | Needs GMS | Multi-Code | Auto-Zoom Path | Best For |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- | :--- |
| **ZXing-C++** | `scanx-zxingcpp` | `200` | Yes | No | Yes | Area-ratio controller | **Default recommendation**: fast, broad format support, compact footprint |
| **ML Kit (Bundled)** | `scanx-mlkit` | `180` | Yes | No | Yes | **Native zoom suggestions** + fallback | Dim light, skewed/damaged QR codes, long-distance small codes |
| **ZXing-Java** | Built into `scanx-core` | `100` | Pure Java | No | Yes | Area-ratio controller | Strict APK size limits (zero `.so` binaries added) |

### Gradle Setup

`build.gradle.kts`:

```kotlin
dependencies {
    val scanxVersion = "3.1.0"

    // 1. UI layer (pick View, Compose, or both—includes scanx-core automatically)
    implementation("com.xeonyu:scanx-view:$scanxVersion")
    // implementation("com.xeonyu:scanx-compose:$scanxVersion")

    // 2. Decoding engine (optional—omit to use built-in pure-Java ZXing)
    implementation("com.xeonyu:scanx-zxingcpp:$scanxVersion")
    // implementation("com.xeonyu:scanx-mlkit:$scanxVersion")
}
```

Version Catalog (`gradle/libs.versions.toml`):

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

> Consumer R8/ProGuard rules are embedded inside each AAR. No manual keep rules are needed.

<a name="quick-start"></a>

## Quick Start

### 1. Full-Screen Scan in Two Lines (Activity / Fragment / Compose)

`CaptureActivity` handles camera permission requests, Settings redirect on denial, Photo Picker multi-barcode decoding, low-light torch prompt, multi-code freeze selection, and auto-zoom out of the box.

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

// Launch with defaults (auto-zoom, double-tap zoom, multi-code selection enabled)
scanLauncher.launch(ScanConfig())

// Or customize via Kotlin DSL
scanLauncher.launch(
    ScanConfig.create {
        formats(BarcodeFormat.ALL)
        fullScreenScan(true)
        autoZoomEnabled(true)
        multiCodeSelectionEnabled(true)
        interactionMode(ScanInteractionMode.AUTO_RETURN)
        overlayStyle(
            ScanOverlayStyle.Builder()
                .preset(ScanOverlayPreset.MODERN_BEAM)
                .cornerColor(0xFF10B981.toInt())
                .scanLineColor(0xFF10B981.toInt())
                .hintText("Align QR code or barcode")
                .build()
        )
    }
)
```

### 2. Ready-Made Presets: iOS Tracking & Wide-Frame 1D

```kotlin
// iOS Camera feel: no dim mask, live corner brackets, tap code or action capsule to confirm
val iosConfig = ScanConfig.create {
    interactionMode(ScanInteractionMode.TAP_TO_CONFIRM)
    overlayStyle(ScanOverlayStyle.iosTrackingPreset())
}

// 1D logistics / retail barcodes: 2.2:1 wide frame + 1080p analysis + 2-frame consistency
val oneDConfig = ScanConfig.create {
    formats(BarcodeFormat.ONE_D)
    fullScreenScan(false)
    resolutionMode(AnalysisResolutionMode.HIGH_ACCURACY)
    oneDStableFrameCount(2)
    overlayStyle(ScanOverlayStyle.oneDBarcodePreset())
}
```

### 3. Native Jetpack Compose Scanner

Ensure `Manifest.permission.CAMERA` is granted before composing `BarcodeScanner`.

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
                    Text(if (cameraState.isTorchEnabled) "Torch Off" else "Torch On")
                }
            }
        },
    )
}
```

### 4. Embedded View Continuous Scan & Deduplication

Ensure `Manifest.permission.CAMERA` is granted before calling `bindToLifecycle`.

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
    onResult = { data -> /* handle continuous detections */ },
)

// Clear session history when starting a new batch
binding.scannerView.resetDeduplication()
```

### 5. Permissionless Gallery Decoding, Semantic Parsing & Code Generation

```kotlin
// Gallery single-code or multi-code decoding via Photo Picker
val all: Result<BarcodeFrameResult> = ImageBarcodeDecoder.decodeAll(context, uri)

// Zero-dependency structured payload parsing
when (val parsed = BarcodeContentParser.parse(data.content)) {
    is ParsedBarcodeContent.Url -> openBrowser(parsed.url)
    is ParsedBarcodeContent.Wifi -> connectWifi(parsed.ssid, parsed.password, parsed.encryptionType)
    is ParsedBarcodeContent.Contact -> saveContact(parsed.name, parsed.phone, parsed.email)
    else -> copyText(data.content)
}

// Generate QR code with rounded logo or 1D barcode
val qr: Result<Bitmap> = QrCodeGenerator.generateQrCode(
    content = "https://github.com/yuzhiqiang1993/ScanX",
    options = QrCodeOptions(sizePx = 560, margin = 1, logo = logoBitmap, logoRatio = 0.22f),
)
val code128: Result<Bitmap> = QrCodeGenerator.generateBarcode(
    content = "SCANX-300",
    options = BarcodeOptions(format = BarcodeFormat.CODE_128),
)
```

<a name="ui-customization"></a>

## 4-Level UI Customization

| Level | View API | Compose API | Use Case |
| :--- | :--- | :--- | :--- |
| **L1 · Style & Presets** | `ScanOverlayPreset` + `ScanOverlayStyle.Builder` | Same | Brand colors, corner radius, modern beam / grid beam / classic / iOS / wide 1D presets |
| **L2 · Hooks & Slots** | Subclass `open class CaptureActivity` (`onCreateScanConfig`, `onCreateCustomOverlay`, `onCreateBottomExtensionView`, `onBarcodeConfirmed`, `onGalleryMultiBarcodesDecoded`) | `BarcodeScanner(overlay = { DefaultScannerOverlay(); ... })` | Keep built-in scan flow while adding custom bottom views, HUD, or intercepting results |
| **L3 · Replace Overlay** | Implement `ScannerOverlay` and call `scannerView.setCustomOverlay(view)` | Compose `overlay = { ... }` mixing built-in layers or drawing from scratch | Fully bespoke viewfinder, tracking animations, and multi-code picker |
| **L4 · Headless Core** | Depend on `scanx-core` only (`CameraSessionController` + `BarcodeFrameAnalyzer`) | Same | Bring your own camera UI while reusing decoding, coordinate mapping, auto-zoom & dedup |

```kotlin
// View L2/L3: swap out the entire overlay in 3 lines (register with @style/ScanXTheme.Capture)
class CustomCaptureActivity : CaptureActivity() {
    override fun onCreateCustomOverlay(): View = MyCustomOverlayView(this)
}
```

Explore runnable routes in the sample app: [MultiCodeScanActivity](app/src/main/java/com/yzq/scanx/sample/MultiCodeScanActivity.kt) · [CustomStyledCaptureActivity](app/src/main/java/com/yzq/scanx/sample/CustomStyledCaptureActivity.kt) · [ComposeScanActivity](app/src/main/java/com/yzq/scanx/sample/ComposeScanActivity.kt) · [EmbeddedViewScanActivity](app/src/main/java/com/yzq/scanx/sample/EmbeddedViewScanActivity.kt) · [GenerateCodeActivity](app/src/main/java/com/yzq/scanx/sample/GenerateCodeActivity.kt).

<details>
<summary><strong>Full ScanConfig Reference & Supported Formats (15)</strong></summary>

| Option | Default | Description |
| :--- | :--- | :--- |
| `formats` | `BarcodeFormat.ALL` | Target formats (`ALL`, `QR_ONLY`, `TWO_D`, `ONE_D`, or custom set) |
| `fullScreenScan` | `true` | `true` scans full frame; `false` crops to viewfinder ROI |
| `continuousScan` | `false` | Continuous stream mode (used by embedded View / Compose) |
| `deduplicationStrategy` | `Cooldown(1500L)` | `Cooldown` / `DistinctInSession` / `UntilDisappeared` / `None` |
| `interactionMode` | `AUTO_RETURN` | `AUTO_RETURN` (brief pulse then deliver) or `TAP_TO_CONFIRM` (iOS tap) |
| `singleCodeConfirmDelayMs` | `160L` | Confirmation pulse duration in ms (`0` returns immediately) |
| `multiCodeSelectionEnabled` | `true` | Freeze frame & draw clickable markers when >= 2 distinct codes appear |
| `maxBarcodesPerFrame` | `5` | Maximum barcodes decoded per frame (`1..10`) |
| `autoZoomEnabled` | `true` | Auto-zoom distant small codes (yields immediately on manual pinch/double-tap) |
| `maxAutoZoomRatio` | `4.0f` | Upper bound for automatic zoom ratio |
| `doubleTapZoomEnabled` | `true` | Toggle `1x / 2x` zoom on double-tap |
| `stableFrameCount` / `oneDStableFrameCount` | `1` / `2` | Consecutive identical frames required before confirming 2D / 1D codes |
| `resolutionMode` | `BALANCED` | `BALANCED` (720p) or `HIGH_ACCURACY` (1080p) |
| `lensFacing` | `BACK` | `CameraLensFacing.BACK` or `FRONT` (with automatic horizontal mirror alignment) |
| `showAlbum` / `showFlashlight` | `true` / `true` | Show gallery & torch controls in default `CaptureActivity` |
| `autoPromptFlashlightInLowLight` | `true` | Prompt torch button when frame average luma drops below `55` |
| `playBeep` / `vibrate` | `true` / `true` | Ringer-aware beep & permissionless haptic feedback |
| `tryInverted` | `true` | Decode light-on-dark inverted codes |
| `inactivityTimeoutMs` | `5 min` | Auto-close idle scan screen to save battery (`<= 0` disables) |

**Supported formats**: 2D (`QR_CODE`, `DATA_MATRIX`, `AZTEC`, `PDF_417`) · 1D (`EAN_13`, `EAN_8`, `UPC_A`, `UPC_E`, `CODE_128`, `CODE_39`, `CODE_93`, `ITF`, `CODABAR`, `RSS_14`, `RSS_EXPANDED`).

</details>

<a name="screenshots"></a>

## Screenshots

<table>
  <tr>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/home.png" alt="Home & Engine Switcher" width="92%"><br>
      <sub><b>Scenarios & Engine Switcher</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/multi-code.png" alt="Multi-Barcode Selection" width="92%"><br>
      <sub><b>Multi-Barcode Freeze Selection</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/ios-tracking.png" alt="iOS Live Tracking" width="92%"><br>
      <sub><b>iOS Live Tracking & Capsule</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/oned-barcode.png" alt="1D Wide Frame & Auto-Zoom" width="92%"><br>
      <sub><b>1D Wide Frame & Auto-Zoom</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/continuous-dedup.png" alt="Continuous Scan & Deduplication" width="92%"><br>
      <sub><b>Continuous Scan & 4 Dedup Modes</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/en/generate-logo.png" alt="QR with Logo & Verification" width="92%"><br>
      <sub><b>QR with Logo & Engine Verify</b></sub>
    </td>
  </tr>
</table>

<a name="faq"></a>

## FAQ

<details>
<summary>Why rename from zxing to ScanX in 3.0?</summary>

Version 3.0 dropped Camera1, legacy storage path lookups, and hard-coded ZXing coupling in favor of CameraX and pluggable engines (ZXing-C++, offline ML Kit, pure-Java ZXing). Keeping `zxing` led to awkward module names like `zxing-zxingcpp` and `zxing-mlkit`. All 2.x code and tags remain untouched on the [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) branch; see [MIGRATION.md](MIGRATION.md) for upgrading.

</details>

<details>
<summary>Does scanx-mlkit require Google Play Services (GMS)?</summary>

No. `scanx-mlkit` depends on Google's offline bundled artifact (`com.google.mlkit:barcode-scanning:17.3.0`), which runs completely offline on devices without GMS (verified on Huawei devices without Play Services).

</details>

<details>
<summary>How do I switch engines or plug in a custom decoder?</summary>

Call `BarcodeDecoderRegistry.setDefaultFactory(MlKitDecoderFactory())` globally, or pass `decoderFactoryClassName(...)` inside `ScanConfig` for a single session. To add a custom engine, implement `BarcodeDecoder` + `BarcodeDecoderFactory` and register its class name under `META-INF/services/com.yzq.scanx.core.decoder.BarcodeDecoderFactory`.

</details>

<details>
<summary>Local build & publishing commands</summary>

Requires JDK 17 or 21 and Android SDK 35:

```bash
./gradlew :scanx-core:testDebugUnitTest
./gradlew lintDebug
./gradlew :app:assembleRelease
./gradlew publishToMavenLocal
./gradlew publishAndReleaseToMavenCentral
```

</details>

## Support

If ScanX saves you integration time, a Star helps. Bug reports and PRs are welcome via [GitHub Issues](https://github.com/yuzhiqiang1993/ScanX/issues) (see [CONTRIBUTING.md](CONTRIBUTING.md) for branch & commit conventions).

<a href="https://star-history.com/#yuzhiqiang1993/ScanX&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=yuzhiqiang1993/ScanX&type=Date&theme=dark">
    <img alt="Star History" src="https://api.star-history.com/svg?repos=yuzhiqiang1993/ScanX&type=Date" width="600">
  </picture>
</a>

## License

[MIT License](LICENSE.txt).
