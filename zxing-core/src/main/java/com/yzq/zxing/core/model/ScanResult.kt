package com.yzq.zxing.core.model

/**
 * 扫码交互顶层结果
 */
sealed interface ScanResult {

    /** 扫码成功 */
    data class Success(val data: BarcodeData) : ScanResult

    /** 用户主动取消 */
    data object Cancelled : ScanResult

    /** 扫码过程出错 */
    data class Error(val error: ScanError) : ScanResult
}
