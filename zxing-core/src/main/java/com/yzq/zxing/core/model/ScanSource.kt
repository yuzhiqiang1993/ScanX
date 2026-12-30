package com.yzq.zxing.core.model

/**
 * 扫码结果来源
 */
enum class ScanSource {
    /** 实时相机流识别 */
    CAMERA,

    /** 本地相册或图片文件识别 */
    GALLERY,
}
