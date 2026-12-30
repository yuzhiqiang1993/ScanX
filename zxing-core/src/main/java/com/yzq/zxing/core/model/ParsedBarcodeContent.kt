package com.yzq.zxing.core.model

/**
 * 常见条码/二维码结构化语义解析结果（零外部依赖）
 */
sealed interface ParsedBarcodeContent {

    /** 用于 UI 胶囊或预览卡片展示的一行简洁摘要 */
    val displayLabel: String

    /** 网页或应用深链 URL */
    data class Url(val url: String) : ParsedBarcodeContent {
        override val displayLabel: String = url
    }

    /** Wi-Fi 连接配置 (`WIFI:T:WPA;S:MyNet;P:123456;H:false;;`) */
    data class Wifi(
        val ssid: String,
        val password: String?,
        val encryptionType: String?,
        val hidden: Boolean,
    ) : ParsedBarcodeContent {
        override val displayLabel: String = "Wi-Fi: $ssid"
    }

    /** 电子邮件 (`mailto:` / `MATMSG:`) */
    data class Email(
        val address: String,
        val subject: String?,
        val body: String?,
    ) : ParsedBarcodeContent {
        override val displayLabel: String = address
    }

    /** 电话号码 (`tel:`) */
    data class Phone(val number: String) : ParsedBarcodeContent {
        override val displayLabel: String = number
    }

    /** 短信 (`smsto:` / `sms:`) */
    data class Sms(
        val number: String,
        val message: String?,
    ) : ParsedBarcodeContent {
        override val displayLabel: String = number
    }

    /** 地理坐标 (`geo:lat,lng`) */
    data class Geo(
        val latitude: Double,
        val longitude: Double,
        val query: String?,
    ) : ParsedBarcodeContent {
        override val displayLabel: String = query?.takeIf { text -> text.isNotBlank() }
            ?: "$latitude, $longitude"
    }

    /** 联系人名片 (`BEGIN:VCARD` / `MECARD:`) */
    data class Contact(
        val name: String?,
        val phone: String?,
        val email: String?,
        val organization: String?,
    ) : ParsedBarcodeContent {
        override val displayLabel: String = name?.takeIf { text -> text.isNotBlank() }
            ?: phone
            ?: email
            ?: "Contact"
    }

    /** 普通文本 */
    data class PlainText(val text: String) : ParsedBarcodeContent {
        override val displayLabel: String = text
    }
}
