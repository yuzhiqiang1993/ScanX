package com.yzq.scanx.core.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import com.yzq.scanx.core.BuildConfig
import com.yzq.scanx.core.R
import java.io.Closeable

/**
 * 扫码成功音频与触觉反馈管理器
 *
 * - 使用 [SoundPool] 异步预加载提示音，避免主线程卡顿，且在播放前检查系统响铃模式；
 * - 使用 [View.performHapticFeedback] 触发零权限触觉震动，无需向宿主 Manifest 注入 VIBRATE 权限。
 */
class ScanFeedbackManager(
    context: Context,
) : Closeable {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var soundPool: SoundPool? = null
    private var beepSoundId: Int = UNLOADED_SOUND_ID
    @Volatile
    private var isSoundLoaded: Boolean = false

    init {
        initSoundPool()
    }

    /**
     * 按配置播放提示音与触觉反馈
     *
     * @param playBeep 是否允许播放提示音
     * @param vibrate 是否允许触觉反馈
     * @param hapticHost 用于触发零权限触觉反馈的宿主 View，可为 null
     */
    fun notifySuccess(
        playBeep: Boolean,
        vibrate: Boolean,
        hapticHost: View? = null,
    ) {
        if (playBeep && shouldPlaySound()) {
            val pool = soundPool
            if (pool != null && isSoundLoaded && beepSoundId != UNLOADED_SOUND_ID) {
                pool.play(beepSoundId, BEEP_VOLUME, BEEP_VOLUME, SOUND_PRIORITY, NO_LOOP, NORMAL_RATE)
            }
        }
        if (vibrate && hapticHost != null) {
            val feedbackConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
            hapticHost.performHapticFeedback(feedbackConstant)
        }
    }

    override fun close() {
        val pool = soundPool
        soundPool = null
        isSoundLoaded = false
        beepSoundId = UNLOADED_SOUND_ID
        if (pool != null) {
            runCatching { pool.release() }
                .onFailure { error ->
                    Log.e(TAG, "释放 SoundPool 资源失败", error)
                }
        }
    }

    private fun initSoundPool() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pool = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(attributes)
            .build()
        pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
            if (loadedPool === soundPool && sampleId == beepSoundId && status == 0) {
                isSoundLoaded = true
            }
        }
        val soundId = runCatching {
            pool.load(appContext, R.raw.scanx_beep, SOUND_PRIORITY)
        }.onFailure { error ->
            Log.e(TAG, "加载扫码提示音资源失败", error)
        }.getOrDefault(UNLOADED_SOUND_ID)

        if (soundId != UNLOADED_SOUND_ID) {
            soundPool = pool
            beepSoundId = soundId
        } else {
            pool.release()
        }
    }

    private fun shouldPlaySound(): Boolean {
        val manager = audioManager ?: return true
        val normalMode = manager.ringerMode == AudioManager.RINGER_MODE_NORMAL
        if (!normalMode && LOG_ENABLE) {
            Log.d(TAG, "系统处于静音或震动模式，跳过扫码提示音")
        }
        return normalMode
    }

    companion object {
        private const val TAG = "ScanFeedbackManager"
        private val LOG_ENABLE = BuildConfig.DEBUG

        private const val UNLOADED_SOUND_ID = 0
        private const val BEEP_VOLUME = 0.6f
        private const val SOUND_PRIORITY = 1
        private const val NO_LOOP = 0
        private const val NORMAL_RATE = 1.0f
    }
}
