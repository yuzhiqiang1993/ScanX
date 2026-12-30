# 从 ZXing 2.x 迁移到 ScanX 3.0 指南

3.0 是一次面向现代 Android 的彻底重构，同时项目正式更名为 **ScanX**（仓库 `yuzhiqiang1993/ScanX`）：放弃了十年前的 Camera1 封装、旧版 `MediaStore.DATA` 路径反查和 `startActivityForResult`，全面切换至 **Kotlin + CameraX + 可插拔解码引擎 + Activity Result API**。

2.x 历史代码与全部 Tag 均完整保留在 `2.x` 分支。

---

## 1. 依赖与坐标变化

| 2.x (`zxing`) | 3.0 (`ScanX`) |
| :--- | :--- |
| JitPack 单包 `com.github.yuzhiqiang1993:zxing:2.2.9` | Maven Central 模块化发布：`com.xeonyu:scanx-view:3.0.0`（可选叠加 `scanx-zxingcpp`、`scanx-mlkit`、`scanx-compose`） |
| 根包名 `com.yzq.zxinglibrary` | 根包名 `com.yzq.scanx` |
| `minSdk 21` / `compileSdk 29` | `minSdk 24` / `compileSdk 35` |
| 内置打包 `core-3.4.1.jar`（易引发宿主类冲突） | 标准 Maven 传递依赖 `com.google.zxing:core:3.5.4` |

---

## 2. 权限变化

2.x 会在库 Manifest 中自动向宿主合入 `CAMERA`、`FLASHLIGHT`、`VIBRATE`、`WAKE_LOCK`、`READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE`。

ScanX 3.0 库 Manifest **仅保留 `CAMERA`**，相册识图改用 Android 官方 Photo Picker（无需存储权限），触觉反馈改用 `HapticFeedbackConstants`（无需 `VIBRATE` 权限），同时 `CaptureActivity` 内置了相机权限申请流程，宿主不再需要提前引入第三方权限库。

---

## 3. 核心 API 对照表

| 场景 | 2.x 写法 | ScanX 3.0 写法 |
| :--- | :--- | :--- |
| 拉起扫码 | `Intent(this, CaptureActivity::class.java)` + `startActivityForResult` | `registerForActivityResult(ScanBarcodeContract())` + `launcher.launch(ScanConfig())` |
| 配置对象 | `ZxingConfig`（`Serializable`） | `ScanConfig`（`Parcelable`，支持 `ScanConfig.create { ... }` DSL 与 `ScanConfig.Builder`） |
| 结果获取 | `data.getStringExtra(Constant.CODED_CONTENT)` | `when (result) { is ScanResult.Success -> result.data.content }`（同时提供 `format`、`rawBytes`、`source`、`cornerPoints`、`boundingBox`） |
| Fragment 扫码 | 需要宿主 Activity 重写 `onActivityResult` 手动转发 | Fragment 内直接 `registerForActivityResult(ScanBarcodeContract())`，零转发 |
| 样式与 UI 定制 | `config.setReactColor(R.color.xxx)`（仅支持 ColorRes），改 UI 只能拷源码 | `ScanOverlayStyle`（4 套预设/圆角/一维码宽框/iOS 贴附）+ 继承 `open class CaptureActivity` 钩子 + View `ScannerOverlay` / Compose `ScannerOverlayScope` |
| 内嵌扫码 | 必须拷贝源码改 `CaptureActivity` | 直接在 XML 放 `com.yzq.scanx.view.BarcodeScannerView` 或在 Compose 放 `BarcodeScanner`（均支持连续扫码去重与实时贴附追踪） |
| 相册识图 | `ImageUtil.getImageAbsolutePath` + `DecodeImgThread` | `ImageBarcodeDecoder.decode` / `decodeAll(context, uri)`（原生 `ContentResolver` + 协程异步 + 单图多码） |
| 生成二维码 | `CodeCreator.createQRCode(content, w, h, logo)` | `QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))`（返回 `Result<Bitmap>`，默认保留安全静区，支持 `generateBarcode`） |
