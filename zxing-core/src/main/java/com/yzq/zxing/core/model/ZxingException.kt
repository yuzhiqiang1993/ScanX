package com.yzq.zxing.core.model

/**
 * zxing 3.0 语义化异常体系
 */
sealed class ZxingException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** 调用参数非法 */
    class InvalidArgument(message: String) : ZxingException(message)

    /** 图像加载或解析失败 */
    class ImageReadFailed(message: String, cause: Throwable? = null) : ZxingException(message, cause)

    /** 未检测到任何条码 */
    class NotFound(message: String = "未检测到条码") : ZxingException(message)

    /** 生成二维码或条码失败 */
    class EncodeFailed(message: String, cause: Throwable? = null) : ZxingException(message, cause)

    /** 相机初始化或绑定失败 */
    class CameraBindFailed(message: String, cause: Throwable? = null) : ZxingException(message, cause)
}
