package com.yzq.zxing.view

import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanInteractionMode
import com.yzq.zxing.core.model.ScanOverlayStyle
import com.yzq.zxing.core.model.TrackedBarcode

/**
 * 可插拔扫码覆盖层协议，任何自定义 View 实现该接口后即可通过
 * [BarcodeScannerView.setCustomOverlay] 完整接管取景框、贴附追踪、多码标点与对焦动效渲染。
 */
interface ScannerOverlay {

    /** 应用视觉样式配置 */
    fun setOverlayStyle(style: ScanOverlayStyle)

    /** 返回非全屏扫码模式下的归一化取景裁剪框 `[0f, 1f]` */
    fun getFramingRectNormalized(): NormalizedRect

    /** 实时推送已映射到视图坐标系的条码追踪结果（空列表表示当前无目标） */
    fun onTrackedBarcodesUpdated(
        barcodes: List<TrackedBarcode>,
        interactionMode: ScanInteractionMode,
    )

    /** 单码即将确认回调前触发落点脉冲提示 */
    fun onSingleCodeConfirmed(barcode: TrackedBarcode)

    /** 同帧检测到多个条码并冻结预览时调用，由覆盖层绘制可点击标点并回调选择或重扫 */
    fun onMultiBarcodesFrozen(
        barcodes: List<TrackedBarcode>,
        onSelect: (BarcodeData) -> Unit,
        onRescan: () -> Unit,
    )

    /** 退出多码冻结状态，清除标点恢复扫描视图 */
    fun onClearFrozenSelection()

    /** 用户轻触预览触发对焦时展示指示动效 */
    fun onFocusIndicatorTriggered(x: Float, y: Float)

    /** 监听 iOS 贴附点击确认模式下用户的点击选中行为 */
    fun setOnBarcodeTapListener(listener: ((BarcodeData) -> Unit)?)

    /** 暂停覆盖层动画 */
    fun pauseAnimation()

    /** 恢复覆盖层动画 */
    fun resumeAnimation()
}
