package com.yzq.zxing.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * 创建并记住与当前组合生命周期绑定的 [BarcodeScannerState]
 */
@Composable
fun rememberBarcodeScannerState(): BarcodeScannerState {
    val context = LocalContext.current
    val state = remember(context.applicationContext) {
        BarcodeScannerState(context.applicationContext)
    }
    DisposableEffect(state) {
        onDispose {
            state.release()
        }
    }
    return state
}
