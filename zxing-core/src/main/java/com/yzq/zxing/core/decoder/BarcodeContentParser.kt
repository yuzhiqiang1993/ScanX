package com.yzq.zxing.core.decoder

import com.yzq.zxing.core.model.ParsedBarcodeContent

/**
 * 常见二维码/条码语义内容解析器（纯 Kotlin、零第三方依赖）
 *
 * 将原始扫码字符串识别为类型化 [ParsedBarcodeContent]，便于宿主直接驱动跳转、连 Wi-Fi、
 * 拨号或渲染类似 iOS 相机的智能操作胶囊。
 */
object BarcodeContentParser {

    /**
     * 解析扫码文本内容为结构化语义模型
     */
    @JvmStatic
    fun parse(rawContent: String): ParsedBarcodeContent {
        val text = rawContent.trim()
        if (text.isEmpty()) {
            return ParsedBarcodeContent.PlainText("")
        }
        val lower = text.lowercase()

        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return ParsedBarcodeContent.Url(text)
        }
        if (lower.startsWith("wifi:")) {
            return parseWifi(text)
        }
        if (lower.startsWith("mailto:")) {
            return parseMailto(text)
        }
        if (lower.startsWith("matmsg:")) {
            return parseMatmsg(text)
        }
        if (lower.startsWith("tel:")) {
            return ParsedBarcodeContent.Phone(text.substring(4).trim())
        }
        if (lower.startsWith("smsto:") || lower.startsWith("sms:")) {
            return parseSms(text)
        }
        if (lower.startsWith("geo:")) {
            return parseGeo(text)
        }
        if (lower.startsWith("begin:vcard")) {
            return parseVCard(text)
        }
        if (lower.startsWith("mecard:")) {
            return parseMeCard(text)
        }
        return ParsedBarcodeContent.PlainText(text)
    }

    private fun parseWifi(text: String): ParsedBarcodeContent {
        val body = text.substring(5)
        val fields = parseKeyValueSegments(body)
        val ssid = fields["S"].orEmpty()
        if (ssid.isEmpty()) {
            return ParsedBarcodeContent.PlainText(text)
        }
        val hidden = fields["H"]?.equals("true", ignoreCase = true) == true
        return ParsedBarcodeContent.Wifi(
            ssid = ssid,
            password = fields["P"]?.takeIf { value -> value.isNotEmpty() },
            encryptionType = fields["T"]?.takeIf { value -> value.isNotEmpty() },
            hidden = hidden,
        )
    }

    private fun parseMailto(text: String): ParsedBarcodeContent {
        val rest = text.substring(7)
        val queryStart = rest.indexOf('?')
        val address = if (queryStart >= 0) {
            rest.substring(0, queryStart).trim()
        } else {
            rest.trim()
        }
        if (address.isEmpty()) {
            return ParsedBarcodeContent.PlainText(text)
        }
        var subject: String? = null
        var body: String? = null
        if (queryStart >= 0 && queryStart + 1 < rest.length) {
            val params = rest.substring(queryStart + 1).split('&')
            for (param in params) {
                val eq = param.indexOf('=')
                if (eq <= 0) {
                    continue
                }
                val key = param.substring(0, eq).lowercase()
                val value = param.substring(eq + 1)
                if (key == "subject") {
                    subject = value
                } else if (key == "body") {
                    body = value
                }
            }
        }
        return ParsedBarcodeContent.Email(address = address, subject = subject, body = body)
    }

    private fun parseMatmsg(text: String): ParsedBarcodeContent {
        val fields = parseKeyValueSegments(text.substring(7))
        val to = fields["TO"].orEmpty()
        if (to.isEmpty()) {
            return ParsedBarcodeContent.PlainText(text)
        }
        return ParsedBarcodeContent.Email(
            address = to,
            subject = fields["SUB"],
            body = fields["BODY"],
        )
    }

    private fun parseSms(text: String): ParsedBarcodeContent {
        val prefixLen = if (text.lowercase().startsWith("smsto:")) {
            6
        } else {
            4
        }
        val body = text.substring(prefixLen)
        val colonIndex = body.indexOf(':')
        val number = if (colonIndex >= 0) {
            body.substring(0, colonIndex).trim()
        } else {
            body.trim()
        }
        val message = if (colonIndex >= 0 && colonIndex + 1 < body.length) {
            body.substring(colonIndex + 1)
        } else {
            null
        }
        if (number.isEmpty()) {
            return ParsedBarcodeContent.PlainText(text)
        }
        return ParsedBarcodeContent.Sms(number = number, message = message)
    }

    private fun parseGeo(text: String): ParsedBarcodeContent {
        val rest = text.substring(4)
        val queryIndex = rest.indexOf('?')
        val coordsPart = if (queryIndex >= 0) {
            rest.substring(0, queryIndex)
        } else {
            rest
        }
        val queryPart = if (queryIndex >= 0 && queryIndex + 1 < rest.length) {
            rest.substring(queryIndex + 1)
        } else {
            null
        }
        val parts = coordsPart.split(',')
        if (parts.size < 2) {
            return ParsedBarcodeContent.PlainText(text)
        }
        val lat = parts[0].trim().toDoubleOrNull()
        val lng = parts[1].trim().toDoubleOrNull()
        if (lat == null || lng == null) {
            return ParsedBarcodeContent.PlainText(text)
        }
        return ParsedBarcodeContent.Geo(latitude = lat, longitude = lng, query = queryPart)
    }

    private fun parseVCard(text: String): ParsedBarcodeContent {
        var name: String? = null
        var phone: String? = null
        var email: String? = null
        var org: String? = null
        val lines = text.split('\n', '\r')
        for (rawLine in lines) {
            val line = rawLine.trim()
            val colon = line.indexOf(':')
            if (colon <= 0) {
                continue
            }
            val key = line.substring(0, colon).uppercase()
            val value = line.substring(colon + 1).trim()
            if (value.isEmpty()) {
                continue
            }
            when {
                key == "FN" || key.startsWith("FN;") -> name = value
                name == null && (key == "N" || key.startsWith("N;")) -> name = value.replace(';', ' ').trim()
                phone == null && (key == "TEL" || key.startsWith("TEL;")) -> phone = value
                email == null && (key == "EMAIL" || key.startsWith("EMAIL;")) -> email = value
                org == null && (key == "ORG" || key.startsWith("ORG;")) -> org = value
            }
        }
        return ParsedBarcodeContent.Contact(name = name, phone = phone, email = email, organization = org)
    }

    private fun parseMeCard(text: String): ParsedBarcodeContent {
        val fields = parseKeyValueSegments(text.substring(7))
        return ParsedBarcodeContent.Contact(
            name = fields["N"],
            phone = fields["TEL"],
            email = fields["EMAIL"],
            organization = fields["ORG"],
        )
    }

    private fun parseKeyValueSegments(body: String): Map<String, String> {
        val result = HashMap<String, String>()
        val current = StringBuilder()
        var escaped = false
        val segments = ArrayList<String>()

        for (ch in body) {
            if (escaped) {
                current.append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == ';') {
                if (current.isNotEmpty()) {
                    segments.add(current.toString())
                    current.clear()
                }
            } else {
                current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            segments.add(current.toString())
        }

        for (segment in segments) {
            val colon = segment.indexOf(':')
            if (colon > 0) {
                val key = segment.substring(0, colon).uppercase()
                val value = segment.substring(colon + 1)
                result[key] = value
            }
        }
        return result
    }
}
