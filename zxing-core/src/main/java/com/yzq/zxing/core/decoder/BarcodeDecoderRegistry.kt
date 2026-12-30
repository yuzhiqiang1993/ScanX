package com.yzq.zxing.core.decoder

import android.util.Log
import com.yzq.zxing.core.BuildConfig
import java.util.ServiceLoader

/**
 * 解码引擎注册中心，支持 SPI 自动发现与运行时显式覆盖
 */
object BarcodeDecoderRegistry {

    private const val TAG = "BarcodeDecoderRegistry"
    private val LOG_ENABLE = BuildConfig.DEBUG

    private var customDefaultFactory: BarcodeDecoderFactory? = null

    /**
     * 获取当前已接入且可用的全部解码器工厂，按优先级降序排列
     */
    @Synchronized
    fun availableFactories(): List<BarcodeDecoderFactory> {
        val discovered = LinkedHashMap<String, BarcodeDecoderFactory>()
        val loader = ServiceLoader.load(
            BarcodeDecoderFactory::class.java,
            BarcodeDecoderFactory::class.java.classLoader,
        )
        val iterator = loader.iterator()
        while (iterator.hasNext()) {
            val factory = runCatching { iterator.next() }
                .onFailure { error ->
                    Log.e(TAG, "加载解码器 SPI 工厂失败", error)
                }
                .getOrNull()
            if (factory != null) {
                discovered[factory.id] = factory
            }
        }
        val fallback = ZxingJavaDecoderFactory()
        if (!discovered.containsKey(fallback.id)) {
            discovered[fallback.id] = fallback
        }
        return discovered.values.sortedByDescending { item -> item.priority }
    }

    /**
     * 全局指定默认解码器工厂，传入 null 恢复按优先级自动发现
     */
    @Synchronized
    fun setDefaultFactory(factory: BarcodeDecoderFactory?) {
        customDefaultFactory = factory
        if (LOG_ENABLE) {
            Log.i(TAG, "已更新默认解码器工厂: ${factory?.id ?: "auto"}")
        }
    }

    /**
     * 创建当前默认解码器实例
     */
    @Synchronized
    fun createDefault(): BarcodeDecoder {
        val configured = customDefaultFactory
        if (configured != null) {
            return configured.create()
        }
        val topFactory = availableFactories().firstOrNull() ?: ZxingJavaDecoderFactory()
        if (LOG_ENABLE) {
            Log.i(TAG, "按优先级选择解码器引擎: ${topFactory.id}")
        }
        return topFactory.create()
    }

    /**
     * 按工厂类全限定名创建解码器，加载失败时自动回退到默认引擎
     */
    @Synchronized
    fun createByClassName(factoryClassName: String?): BarcodeDecoder {
        if (factoryClassName.isNullOrBlank()) {
            return createDefault()
        }
        val matched = availableFactories().firstOrNull { factory ->
            factory.javaClass.name == factoryClassName || factory.id == factoryClassName
        }
        if (matched != null) {
            return matched.create()
        }
        val dynamicFactory = runCatching {
            val clazz = Class.forName(factoryClassName)
            clazz.getDeclaredConstructor().newInstance() as? BarcodeDecoderFactory
        }.onFailure { error ->
            Log.e(TAG, "反射实例化解码器工厂失败: $factoryClassName", error)
        }.getOrNull()

        return if (dynamicFactory != null) {
            dynamicFactory.create()
        } else {
            createDefault()
        }
    }
}
