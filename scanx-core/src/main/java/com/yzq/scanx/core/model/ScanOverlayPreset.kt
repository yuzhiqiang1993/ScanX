package com.yzq.scanx.core.model

/**
 * 内置扫描取景覆盖层视觉预设风格
 */
enum class ScanOverlayPreset {
    /** 现代渐变扫描光束 + 柔和暗罩 + 呼吸四角（默认） */
    MODERN_BEAM,

    /** 网格渐变扫光波（类支付宝风格）+ 柔和暗罩 + 呼吸四角 */
    GRID_BEAM,

    /** 经典四角 + 细取景边框 + 激光扫线 */
    CLASSIC_FRAME,

    /** iOS 相机风格：无固定取景框，全屏沉浸预览 + 实时动态贴附四角框 */
    IOS_TRACKING,

    /** 极简轻提示：无扫线与遮罩，仅保留动态贴附与标点交互 */
    MINIMAL,
}
