package com.example

import com.example.data.model.ProxyProtocol
import com.example.data.parser.Base64Codec
import com.example.data.parser.ConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigParserTest {

    @Test
    fun parsesVlessRealityUri() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.net:443?security=reality&type=tcp&sni=www.google.com#%F0%9F%87%A9%F0%9F%87%AA%20Frankfurt"
        val parsed = ConfigParser.parseSingleUri(uri, sourceName = "TestFeed")
        assertNotNull(parsed)
        assertEquals(ProxyProtocol.VLESS, parsed!!.protocolEnum)
        assertEquals("de.example.net", parsed.host)
        assertEquals(443, parsed.port)
        assertEquals("REALITY", parsed.security)
        assertEquals("TCP", parsed.network)
        assertEquals("www.google.com", parsed.sni)
        assertEquals("🇩🇪", parsed.countryFlag)
        assertEquals("آلمان", parsed.countryLabel)
        assertEquals("TestFeed", parsed.sourceName)
    }

    @Test
    fun parsesVmessBase64Json() {
        val json = """{"v":"2","ps":"NL Amsterdam","add":"nl.example.org","port":"8443","id":"abcd-1234","net":"ws","tls":"tls","sni":"cdn.example.org"}"""
        val uri = "vmess://${Base64Codec.encodeToString(json)}"
        val parsed = ConfigParser.parseSingleUri(uri)
        assertNotNull(parsed)
        assertEquals(ProxyProtocol.VMESS, parsed!!.protocolEnum)
        assertEquals("nl.example.org", parsed.host)
        assertEquals(8443, parsed.port)
        assertEquals("TLS", parsed.security)
        assertEquals("WS", parsed.network)
        assertEquals("🇳🇱", parsed.countryFlag)
        assertEquals("هلند", parsed.countryLabel)
    }

    @Test
    fun parsesTrojanAndShadowsocks() {
        val trojan = "trojan://secretpass@tr.example.com:443?sni=sni.tr.com&type=grpc#TurkeyNode"
        val tParsed = ConfigParser.parseSingleUri(trojan)
        assertNotNull(tParsed)
        assertEquals(ProxyProtocol.TROJAN, tParsed!!.protocolEnum)
        assertEquals("GRPC", tParsed.network)
        assertEquals("TLS", tParsed.security)
        assertEquals("🇹🇷", tParsed.countryFlag)

        val userInfo = Base64Codec.encodeToString("aes-256-gcm:password123")
        val ss = "ss://$userInfo@198.51.100.5:8388#US-Fast"
        val sParsed = ConfigParser.parseSingleUri(ss)
        assertNotNull(sParsed)
        assertEquals(ProxyProtocol.SS, sParsed!!.protocolEnum)
        assertEquals("198.51.100.5", sParsed.host)
        assertEquals(8388, sParsed.port)
        assertEquals("AES-256-GCM", sParsed.security)
    }

    @Test
    fun parsesBase64SubscriptionAndDeduplicates() {
        val rawList = listOf(
            "vless://a@node1.example.com:443?security=tls&type=ws#One",
            "vless://a@node1.example.com:443?security=tls&type=ws#OneDuplicate",
            "hy2://pass@node2.example.com:443?sni=node2.example.com#Finland"
        ).joinToString("\n")
        val encoded = Base64Codec.encodeToString(rawList)
        val parsed = ConfigParser.parseSubscriptionContent(encoded)
        assertEquals(2, parsed.size)
        assertEquals(ProxyProtocol.HY2, parsed[1].protocolEnum)
        assertEquals("🇫🇮", parsed[1].countryFlag)
    }

    @Test
    fun parsesSubscriptionUserInfoHeader() {
        val header = "upload=1073741824; download=2147483648; total=10737418240; expire=1900000000"
        val info = ConfigParser.parseUserInfoHeader(header)
        assertNotNull(info)
        assertTrue(info!!.hasQuota)
        assertEquals(3L * 1024L * 1024L * 1024L, info.usedBytes)
        assertEquals(0.3f, info.usageFraction, 0.01f)
    }
}
