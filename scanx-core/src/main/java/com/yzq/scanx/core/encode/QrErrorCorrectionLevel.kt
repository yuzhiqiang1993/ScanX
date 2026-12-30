package com.yzq.scanx.core.encode

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * 二维码纠错等级
 */
enum class QrErrorCorrectionLevel(
    internal val zxingLevel: ErrorCorrectionLevel,
) {
    /** 约 7% 纠错能力 */
    L(ErrorCorrectionLevel.L),

    /** 约 15% 纠错能力 */
    M(ErrorCorrectionLevel.M),

    /** 约 25% 纠错能力 */
    Q(ErrorCorrectionLevel.Q),

    /** 约 30% 纠错能力，叠加中心 Logo 时推荐使用 */
    H(ErrorCorrectionLevel.H),
}
