package com.yzq.scanx.core.model

/**
 * 单码识别命中后的交互确认方式
 */
enum class ScanInteractionMode {
    /** 识别到单码后展示短暂落点动效并自动回调结果（默认） */
    AUTO_RETURN,

    /** iOS 相机风格：实时贴附码位并弹出悬浮内容胶囊，由用户点击确认后才返回结果 */
    TAP_TO_CONFIRM,
}
