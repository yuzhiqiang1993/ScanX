package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 扫码流程可预期的错误状态
 */
sealed class ScanError : Parcelable {

    /** 用户拒绝相机权限 */
    @Parcelize
    data object PermissionDenied : ScanError()

    /** 相机初始化或绑定失败 */
    @Parcelize
    data class CameraUnavailable(val detail: String) : ScanError()

    /** 解码失败（如相册选图无法读取或未包含条码） */
    @Parcelize
    data class DecodeFailed(val detail: String) : ScanError()
}
