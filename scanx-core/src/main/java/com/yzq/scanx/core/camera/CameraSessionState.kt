package com.yzq.scanx.core.camera

/**
 * 相机运行状态不可变快照，同时服务于 View 订阅与 Jetpack Compose 响应式界面
 *
 * @property isCameraReady 相机预览是否已绑定就绪
 * @property hasFlashUnit 当前镜头是否具备闪光灯硬件
 * @property isTorchEnabled 当前手电筒是否处于开启状态
 * @property isLowLight 当前画面是否处于暗光环境
 * @property zoomRatio 当前变焦倍率
 * @property minZoomRatio 设备支持的最小变焦倍率
 * @property maxZoomRatio 设备支持的最大变焦倍率
 * @property activeEngineName 当前生效的解码引擎名称
 */
data class CameraSessionState(
    val isCameraReady: Boolean = false,
    val hasFlashUnit: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val isLowLight: Boolean = false,
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val activeEngineName: String = "",
)
