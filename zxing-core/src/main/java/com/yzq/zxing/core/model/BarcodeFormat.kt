package com.yzq.zxing.core.model

/**
 * 统一条码/二维码码制枚举，屏蔽不同底层解码引擎的格式差异
 */
enum class BarcodeFormat {
    QR_CODE,
    DATA_MATRIX,
    AZTEC,
    PDF_417,
    EAN_13,
    EAN_8,
    UPC_A,
    UPC_E,
    CODE_128,
    CODE_39,
    CODE_93,
    ITF,
    CODABAR,
    RSS_14,
    RSS_EXPANDED,
    UNKNOWN;

    companion object {
        /** 仅二维码 */
        @JvmField
        val QR_ONLY: Set<BarcodeFormat> = setOf(QR_CODE)

        /** 常用二维条码 */
        @JvmField
        val TWO_D: Set<BarcodeFormat> = setOf(
            QR_CODE,
            DATA_MATRIX,
            AZTEC,
            PDF_417,
        )

        /** 常用一维商品及工业条码 */
        @JvmField
        val ONE_D: Set<BarcodeFormat> = setOf(
            EAN_13,
            EAN_8,
            UPC_A,
            UPC_E,
            CODE_128,
            CODE_39,
            CODE_93,
            ITF,
            CODABAR,
            RSS_14,
            RSS_EXPANDED,
        )

        /** 全部支持的码制 */
        @JvmField
        val ALL: Set<BarcodeFormat> = TWO_D + ONE_D
    }
}
