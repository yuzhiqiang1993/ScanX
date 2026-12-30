# 从 ZXing 2.x 升级到 ScanX 3.0

3.0 是一次从底层重写的大版本，项目也正式改名为 **ScanX**（仓库 `yuzhiqiang1993/ScanX`）。老版本里那套 Camera1 封装、`MediaStore.DATA` 路径反查和 `startActivityForResult` 全部清掉，换成了 Kotlin + CameraX + 可插拔解码引擎 + Activity Result API。

还在维护 2.x 老项目的不用慌，历史代码和所有 Tag 都完整留在 [`2.x`](https://github.com/yuzhiqiang1993/ScanX/tree/2.x) 分支。

---

## 1. 坐标和基础门槛的变化

| 项 | 2.x (`zxing`) | 3.0 (`ScanX`) |
| :--- | :--- | :--- |
| 依赖坐标 | JitPack 单包 `com.github.yuzhiqiang1993:zxing:2.2.9` | Maven Central 分模块 `com.xeonyu:scanx-view:3.0.0`（按需叠加 `scanx-zxingcpp`、`scanx-mlkit`、`scanx-compose`） |
| 包名 | `com.yzq.zxinglibrary` | `com.yzq.scanx` |
| SDK 版本 | `minSdk 21` / `compileSdk 29` | `minSdk 24` / `compileSdk 35` |
| ZXing 核心依赖 | 内置打包 `core-3.4.1.jar`（容易跟宿主类冲突） | 标准 Maven 传递依赖 `com.google.zxing:core:3.5.4` |

---

## 2. 权限瘦身

2.x 会在库 Manifest 里往宿主合入 `CAMERA`、`FLASHLIGHT`、`VIBRATE`、`WAKE_LOCK`、`READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE` 一大串权限。

ScanX 3.0 只留了一个 `CAMERA` 权限：
- 相册识图改走系统 Photo Picker，不再要存储权限；
- 扫码震动改用 `HapticFeedbackConstants`，不再要 `VIBRATE` 权限；
- 全屏 `CaptureActivity` 内置了相机权限申请和拒绝跳转引导，调默认扫码页时不用自己再套一层权限申请库。

---

## 3. 常见写法对照

| 场景 | 2.x 老写法 | ScanX 3.0 写法 |
| :--- | :--- | :--- |
| 拉起全屏扫码 | `Intent(this, CaptureActivity::class.java)` + `startActivityForResult` | `registerForActivityResult(ScanBarcodeContract())` + `launcher.launch(ScanConfig())` |
| 配置对象 | `ZxingConfig`（`Serializable`） | `ScanConfig`（`Parcelable`，支持 `ScanConfig.create { ... }` 和 `Builder`） |
| 读取结果 | `data.getStringExtra(Constant.CODED_CONTENT)` | `when (result) { is ScanResult.Success -> result.data.content }`（同时带 `format`、`rawBytes`、`source`、`boundingBox`、`cornerPoints`） |
| Fragment 里扫码 | 宿主 Activity 重写 `onActivityResult` 手动转发 | Fragment 直接 `registerForActivityResult(ScanBarcodeContract())`，零转发 |
| 改扫描框 / 改 UI | `setReactColor(R.color.xxx)`，稍微大点的改动只能拷源码 | `ScanOverlayStyle` 预设配色 + 继承 `open class CaptureActivity` 钩子 + View `ScannerOverlay` / Compose `ScannerOverlayScope` |
| 页面内嵌扫码 | 必须拷源码改 `CaptureActivity` | XML 直接放 `com.yzq.scanx.view.BarcodeScannerView`，或者 Compose 直接用 `BarcodeScanner` |
| 相册识图 | `ImageUtil.getImageAbsolutePath` + `DecodeImgThread` | `ImageBarcodeDecoder.decode` / `decodeAll(context, uri)`（原生 `ContentResolver` + 协程 + 单图多码） |
| 生成二维码 | `CodeCreator.createQRCode(content, w, h, logo)` | `QrCodeGenerator.generateQrCode(content, QrCodeOptions(...))`（返回 `Result<Bitmap>`，默认保留静区，也支持 `generateBarcode`） |
