package com.example

import com.example.data.network.RealDelayTester
import com.example.data.network.XrayOutboundSanitizer
import com.example.data.parser.Base64Codec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealDelayResponseTest {

    @Test
    fun parsesSuccessfulBase64DelayResponse() {
        val raw = Base64Codec.encodeToString("""{"success":true,"data":312,"error":""}""")
        assertEquals(312, RealDelayTester.parseDelayResponse(raw))
    }

    @Test
    fun parsesPlainJsonDelayResponse() {
        assertEquals(85, RealDelayTester.parseDelayResponse("""{"success":true,"data":85}"""))
    }

    @Test
    fun returnsNegativeOneForErrorsAndTimeouts() {
        val err = Base64Codec.encodeToString("""{"success":false,"data":0,"error":"timeout"}""")
        val sentinelTimeout = Base64Codec.encodeToString("""{"success":true,"data":11000,"error":""}""")
        val sentinelError = Base64Codec.encodeToString("""{"success":true,"data":10000,"error":""}""")
        assertEquals(-1, RealDelayTester.parseDelayResponse(err))
        assertEquals(-1, RealDelayTester.parseDelayResponse(sentinelTimeout))
        assertEquals(-1, RealDelayTester.parseDelayResponse(sentinelError))
        assertEquals(-1, RealDelayTester.parseDelayResponse(""))
    }

    @Test
    fun sanitizeRemovesAllowInsecureRecursivelyEvenWhenFalse() {
        val outbound = JSONObject(
            """
            {
              "protocol": "vless",
              "streamSettings": {
                "network": "xhttp",
                "security": "tls",
                "tlsSettings": {
                  "serverName": "example.com",
                  "allowInsecure": false,
                  "alpn": []
                },
                "xhttpSettings": {
                  "extra": {
                    "downloadSettings": {
                      "tlsSettings": {
                        "allowInsecure": true
                      }
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )
        XrayOutboundSanitizer.sanitizeForXray26(outbound)
        assertEquals("proxy", outbound.getString("tag"))
        val tls = outbound.getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
        assertFalse(tls.has("alpn"))
        val nestedTls = outbound.getJSONObject("streamSettings")
            .getJSONObject("xhttpSettings")
            .getJSONObject("extra")
            .getJSONObject("downloadSettings")
            .getJSONObject("tlsSettings")
        assertFalse(nestedTls.has("allowInsecure"))
    }

    @Test
    fun sanitizeStripsStrayTlsSettingsForReality() {
        val outbound = JSONObject(
            """
            {
              "protocol": "trojan",
              "streamSettings": {
                "security": "reality",
                "tlsSettings": { "allowInsecure": false },
                "realitySettings": { "serverName": "www.microsoft.com", "publicKey": "abc", "fingerprint": "" }
              }
            }
            """.trimIndent()
        )
        XrayOutboundSanitizer.sanitizeForXray26(outbound)
        val stream = outbound.getJSONObject("streamSettings")
        assertFalse(stream.has("tlsSettings"))
        assertEquals("chrome", stream.getJSONObject("realitySettings").getString("fingerprint"))
    }

    @Test
    fun replaceServerAddressPreservesSniAndWsHost() {
        val outbound = JSONObject(
            """
            {
              "protocol": "vless",
              "settings": { "vnext": [{ "address": "cdn.example.com", "port": 443, "users": [] }] },
              "streamSettings": {
                "network": "ws",
                "security": "tls",
                "tlsSettings": {},
                "wsSettings": { "path": "/ws" }
              }
            }
            """.trimIndent()
        )
        assertFalse(XrayOutboundSanitizer.isIpLiteral("cdn.example.com"))
        assertTrue(XrayOutboundSanitizer.isIpLiteral("37.156.46.29"))
        assertTrue(XrayOutboundSanitizer.isIpLiteral("[2001:db8::1]"))

        XrayOutboundSanitizer.replaceServerAddressPreservingHeaders(
            outbound = outbound,
            originalHost = "cdn.example.com",
            resolvedIp = "1.2.3.4"
        )
        assertEquals("1.2.3.4", XrayOutboundSanitizer.extractServerAddress(outbound))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("cdn.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
        assertEquals("cdn.example.com", stream.getJSONObject("wsSettings").getJSONObject("headers").getString("Host"))
    }

    @Test
    fun fallbackBuilderParsesVlessRealityAndShadowsocks() {
        val vless = XrayOutboundSanitizer.buildFallbackOutbound(
            "vless://11111111-1111-1111-1111-111111111111@37.156.46.29:443?encryption=none&security=reality&sni=www.cloudflare.com&fp=chrome&pbk=pubKey123&sid=aa&type=tcp&flow=xtls-rprx-vision#Node"
        )
        assertNotNull(vless)
        assertEquals("vless", vless!!.getString("protocol"))
        assertEquals("37.156.46.29", XrayOutboundSanitizer.extractServerAddress(vless))
        val reality = vless.getJSONObject("streamSettings").getJSONObject("realitySettings")
        assertEquals("pubKey123", reality.getString("publicKey"))
        assertFalse(reality.has("allowInsecure"))

        val ssUser = Base64Codec.encodeToString("chacha20-ietf-poly1305:secretPass")
        val ss = XrayOutboundSanitizer.buildFallbackOutbound("ss://$ssUser@1.2.3.4:8388#SS")
        assertNotNull(ss)
        assertEquals("shadowsocks", ss!!.getString("protocol"))
        assertEquals("1.2.3.4", XrayOutboundSanitizer.extractServerAddress(ss))

        val trojan = XrayOutboundSanitizer.buildFallbackOutbound(
            "trojan://mypass@example.org:443?security=tls&allowInsecure=1&type=ws&path=%2Fray#T1"
        )
        assertNotNull(trojan)
        val trojanStream = trojan!!.getJSONObject("streamSettings")
        assertFalse(trojanStream.getJSONObject("tlsSettings").has("allowInsecure"))
        assertEquals("ws", trojanStream.getString("network"))
        assertTrue(trojanStream.has("wsSettings"))
    }

    @Test
    fun sanitizeRemovesNullsAndMismatchedTransports() {
        val outbound = JSONObject(
            """
            {
              "protocol": "trojan",
              "sendThrough": null,
              "streamSettings": {
                "network": "ws",
                "security": "tls",
                "tlsSettings": { "serverName": "example.com", "allowInsecure": false, "pinnedPeerCertSha256": null },
                "wsSettings": { "path": "/" },
                "rawSettings": { "header": { "type": "none" } },
                "grpcSettings": null
              }
            }
            """.trimIndent()
        )
        XrayOutboundSanitizer.sanitizeForXray26(outbound)
        assertFalse(outbound.has("sendThrough"))
        val stream = outbound.getJSONObject("streamSettings")
        assertFalse(stream.has("rawSettings"))
        assertFalse(stream.has("grpcSettings"))
        assertTrue(stream.has("wsSettings"))
        val tls = stream.getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
        assertFalse(tls.has("pinnedPeerCertSha256"))
    }

    @Test
    fun fallbackDropsVlessFlowOnWebSocketAndNormalizesVmessCipher() {
        val vlessWs = XrayOutboundSanitizer.buildFallbackOutbound(
            "vless://11111111-1111-1111-1111-111111111111@1.2.3.4:443?security=tls&type=ws&flow=xtls-rprx-vision#WS"
        )
        assertNotNull(vlessWs)
        val wsUser = vlessWs!!.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertFalse(wsUser.has("flow"))

        val vmessJson = Base64Codec.encodeToString(
            """{"v":"2","ps":"test","add":"1.2.3.4","port":"443","id":"11111111-1111-1111-1111-111111111111","aid":"0","scy":"invalid","net":"ws","tls":"tls","path":"/vm"}"""
        )
        val vmess = XrayOutboundSanitizer.buildFallbackOutbound("vmess://$vmessJson")
        assertNotNull(vmess)
        val vmUser = vmess!!.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals("auto", vmUser.getString("security"))
    }
}
