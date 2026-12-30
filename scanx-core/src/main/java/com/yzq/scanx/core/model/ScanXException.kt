package com.yzq.scanx.core.model

/**
 * ScanX 3.0 语义化异常体系
 */
sealed class ScanXException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** 调用参数非法 */
    class InvalidArgument(message: String) : ScanXException(message)

    /** 图像加载或解析失败 */
    class ImageReadFailed(message: String, cause: Throwable? = null) : ScanXException(message, cause)

    /** 未检测到任何条码 */
    class NotFound(message: String = "未检测到条码") : ScanXException(message)

    /** 生成二维码或条码失败 */
    class EncodeFailed(message: String, cause: Throwable? = null) : ScanXException(message, cause)

    /** 相机初始化或绑定失败 */
    class CameraBindFailed(message: String, cause: Throwable? = null) : ScanXException(message, cause)
}
