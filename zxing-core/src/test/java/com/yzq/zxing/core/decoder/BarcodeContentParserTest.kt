package com.yzq.zxing.core.decoder

import com.yzq.zxing.core.model.ParsedBarcodeContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeContentParserTest {

    @Test
    fun `parses url wifi phone email sms geo and vcard payloads accurately`() {
        val url = BarcodeContentParser.parse("https://github.com/yuzhiqiang1993/zxing")
        assertTrue(url is ParsedBarcodeContent.Url)
        assertEquals("https://github.com/yuzhiqiang1993/zxing", (url as ParsedBarcodeContent.Url).url)

        val wifi = BarcodeContentParser.parse("WIFI:T:WPA;S:Studio\\;5G;P:pass1234;H:true;;")
        assertTrue(wifi is ParsedBarcodeContent.Wifi)
        val wifiData = wifi as ParsedBarcodeContent.Wifi
        assertEquals("Studio;5G", wifiData.ssid)
        assertEquals("pass1234", wifiData.password)
        assertEquals("WPA", wifiData.encryptionType)
        assertTrue(wifiData.hidden)

        val mail = BarcodeContentParser.parse("mailto:dev@example.com?subject=Hello&body=World")
        assertTrue(mail is ParsedBarcodeContent.Email)
        assertEquals("dev@example.com", (mail as ParsedBarcodeContent.Email).address)
        assertEquals("Hello", mail.subject)

        val phone = BarcodeContentParser.parse("tel:+8613800138000")
        assertEquals("+8613800138000", (phone as ParsedBarcodeContent.Phone).number)

        val sms = BarcodeContentParser.parse("SMSTO:10086:CXLL")
        assertEquals("10086", (sms as ParsedBarcodeContent.Sms).number)
        assertEquals("CXLL", sms.message)

        val geo = BarcodeContentParser.parse("geo:31.2304,121.4737?q=Shanghai")
        assertEquals(31.2304, (geo as ParsedBarcodeContent.Geo).latitude, 0.0001)
        assertEquals(121.4737, geo.longitude, 0.0001)

        val vcard = BarcodeContentParser.parse(
            "BEGIN:VCARD\nVERSION:3.0\nFN:Yu Zhiqiang\nTEL:13800138000\nORG:OpenSource\nEND:VCARD"
        )
        val contact = vcard as ParsedBarcodeContent.Contact
        assertEquals("Yu Zhiqiang", contact.name)
        assertEquals("13800138000", contact.phone)
        assertEquals("OpenSource", contact.organization)

        val plain = BarcodeContentParser.parse("6901234567890")
        assertEquals("6901234567890", (plain as ParsedBarcodeContent.PlainText).text)
    }
}
