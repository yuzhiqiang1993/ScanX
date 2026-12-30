package com.yzq.scanx.view

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.IntentCompat
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanError
import com.yzq.scanx.core.model.ScanResult

/**
 * 现代两行代码接入全屏扫码的 [ActivityResultContract]
 *
 * Activity、Fragment 以及 Jetpack Compose（通过 `rememberLauncherForActivityResult`）均可直接复用。
 */
class ScanBarcodeContract : ActivityResultContract<ScanConfig, ScanResult>() {

    override fun createIntent(context: Context, input: ScanConfig): Intent {
        return Intent(context, CaptureActivity::class.java).apply {
            putExtra(CaptureActivity.EXTRA_SCAN_CONFIG, input)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): ScanResult {
        if (resultCode == Activity.RESULT_OK && intent != null) {
            val data = IntentCompat.getParcelableExtra(
                intent,
                CaptureActivity.EXTRA_BARCODE_DATA,
                BarcodeData::class.java,
            )
            if (data != null) {
                return ScanResult.Success(data)
            }
        }
        if (resultCode == CaptureActivity.RESULT_SCAN_ERROR && intent != null) {
            val error = IntentCompat.getParcelableExtra(
                intent,
                CaptureActivity.EXTRA_SCAN_ERROR,
                ScanError::class.java,
            )
            if (error != null) {
                return ScanResult.Error(error)
            }
        }
        return ScanResult.Cancelled
    }
}
