package com.yzq.scanx.sample

import androidx.annotation.StringRes

/**
 * 示例首页单次副作用事件，避免 Toast 等瞬时动作污染持久 [MainUiState]
 */
sealed interface MainEffect {

    /** 通过字符串资源弹出短提示 */
    data class ShowToastRes(@param:StringRes val messageResId: Int) : MainEffect

    /** 通过动态文本弹出短提示 */
    data class ShowToastText(val message: String) : MainEffect
}
