package com.yzq.zxing.sample

import android.view.View
import com.yzq.zxing.view.CaptureActivity

/**
 * 示例：继承 `open class CaptureActivity`，仅重写一行钩子即可将默认取景框替换为业务完全自定义的覆盖层
 */
class CustomStyledCaptureActivity : CaptureActivity() {

    override fun onCreateCustomOverlay(): View {
        return MinimalCrosshairOverlayView(this)
    }
}
