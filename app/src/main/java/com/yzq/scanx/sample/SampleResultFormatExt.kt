package com.yzq.scanx.sample

import com.yzq.scanx.core.decoder.BarcodeContentParser
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ParsedBarcodeContent

/**
 * 将结构化条码语义类型转为紧凑徽章标签
 */
internal fun ParsedBarcodeContent.toBadgeLabel(): String {
    return when (this) {
        is ParsedBarcodeContent.Url -> "URL"
        is ParsedBarcodeContent.Wifi -> "WI-FI"
        is ParsedBarcodeContent.Email -> "EMAIL"
        is ParsedBarcodeContent.Phone -> "PHONE"
        is ParsedBarcodeContent.Sms -> "SMS"
        is ParsedBarcodeContent.Geo -> "GEO"
        is ParsedBarcodeContent.Contact -> "CONTACT"
        is ParsedBarcodeContent.PlainText -> "TEXT"
    }
}

/**
 * 将单条条码转为示例通用结果展示模型
 */
internal fun BarcodeData.toSampleResultDisplay(engineTag: String): MainUiState.ResultDisplay {
    val semantic = BarcodeContentParser.parse(content).toBadgeLabel()
    return MainUiState.ResultDisplay(
        formatLabel = format.name,
        semanticLabel = semantic,
        sourceLabel = source.name,
        engineTag = engineTag,
        content = content,
    )
}

/**
 * 将单帧多码结果汇总为示例展示模型
 */
internal fun List<BarcodeData>.toBatchSampleResultDisplay(engineTag: String): MainUiState.ResultDisplay {
    if (size == 1) {
        return first().toSampleResultDisplay(engineTag)
    }
    val lines = mapIndexed { index, item ->
        val semantic = BarcodeContentParser.parse(item.content).toBadgeLabel()
        "${index + 1}. [${item.format.name}/$semantic] ${item.content}"
    }.joinToString(separator = "\n")
    return MainUiState.ResultDisplay(
        formatLabel = "MULTI($size)",
        semanticLabel = "BATCH",
        sourceLabel = first().source.name,
        engineTag = engineTag,
        content = lines,
    )
}
