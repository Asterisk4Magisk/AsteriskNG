// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server

import features.proxy.server.model.InsecureTlsException
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyUrlInsecureKeys
import features.proxy.server.model.getUrlOrNull
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.TlsCertificatePinResolver
import features.proxy.server.usecase.importProxyServersFromText
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import utils.encodeBase64

class PinnedTlsImportTest {
    private val pin = "ab".repeat(32)
    private val id = "00000000-0000-0000-0000-000000000000"
    private val hy2 = "hysteria2://password@example.com:443?sni=example.com&insecure=1"
    private val vless = "vless://$id@example.com:443?security=tls&allowInsecure=1&type=ws&path=/ws"

    @Test
    fun pinnedLinksKeepThePinInXrayAndOnReimport() {
        assertPinned("$hy2&pinSHA256=$pin#test", "pinSHA256")
        assertPinned("$vless&pcs=$pin#test", "pcs")
        assertPinned("trojan://password@example.com:443?skip-cert-verify=true&pcs=$pin", "pcs")
        assertPinned("vmess://$id@example.com:443?tls=1&allow_insecure=true&pcs=$pin", "pcs")
    }

    @Test
    fun aliasesAndMultiplePinsUseTheProtocolExportFormat() {
        val pins = pin + "," + List(32) { "CD" }.joinToString(":")
        assertPinned("$hy2&pcs=$pins", "pinSHA256", pins)
        assertPinned("$vless&pinSHA256=$pins", "pcs", pins)
    }

    @Test
    fun missingMalformedOrConflictingPinsAreRejected() {
        for (bad in listOf("", "x".repeat(64), pin.dropLast(1), "$pin,invalid", "$pin,")) {
            assertThrows(InsecureTlsException::class.java) { ProxyServer.parse("$hy2&pinSHA256=$bad") }
            assertThrows(InsecureTlsException::class.java) { ProxyServer.parse("$vless&pcs=$bad") }
        }
        assertThrows(InsecureTlsException::class.java) { ProxyServer.parse("$vless&pcs=$pin&pcs=bad") }
        assertThrows(InsecureTlsException::class.java) { ProxyServer.parse("$hy2&pinSHA256=$pin&pcs=bad") }
    }

    @Test
    fun onlyEnabledFlagsRequirePinsAndPinsNeverEnableTls() {
        for (key in ProxyUrlInsecureKeys) {
            val link = vless.replace("allowInsecure=1", "$key=0")
            ProxyServer.parse(link)
            assertThrows(InsecureTlsException::class.java) { ProxyServer.parse("$link&$key=true") }
        }
        for (mode in listOf("none", "reality")) {
            assertThrows(InsecureTlsException::class.java) {
                ProxyServer.parse(vless.replace("security=tls", "security=$mode") + "&pcs=$pin")
            }
        }
    }

    @Test
    fun legacyVmessRequiresTlsAndKeepsThePin() {
        val json = """{"add":"example.com","port":443,"id":"$id","tls":"tls","insecure":true,"pcs":"$pin"}"""
        assertPinned("vmess://${json.encodeBase64()}", "pcs")
        assertThrows(InsecureTlsException::class.java) {
            ProxyServer.parse("vmess://${json.replace(pin, "").encodeBase64()}")
        }
    }

    @Test
    fun legacyVmessAcceptsMatchingPinAliasesAndRejectsConflicts() {
        fun link(insecure: Boolean, alias: JsonElement, pcs: String? = null): String {
            val json = buildJsonObject {
                put("add", "example.com")
                put("port", 443)
                put("id", id)
                put("tls", "tls")
                if (insecure) put("allowInsecure", true)
                if (pcs != null) put("pcs", pcs)
                put("pinSHA256", alias)
            }
            return "vmess://${json.toString().encodeBase64()}"
        }
        for (insecure in listOf(false, true)) {
            assertPinned(link(insecure, JsonPrimitive(pin)), "pcs")
            assertPinned(link(insecure, JsonPrimitive(pin), pin), "pcs")
            for (other in listOf(JsonPrimitive("cd".repeat(32)), JsonPrimitive("bad"), JsonArray(emptyList()))) {
                assertThrows(InsecureTlsException::class.java) {
                    ProxyServer.parse(link(insecure, other, pin))
                }
            }
        }
        assertThrows(InsecureTlsException::class.java) {
            ProxyServer.parse(link(true, JsonNull))
        }
    }

    @Test
    fun clipboardDoesNotRetryMalformedPinListsAsEmbeddedUrls() = runBlocking {
        val link = "$hy2&pinSHA256=$pin,"
        val result = importProxyServersFromText("$link\n$link", ProxyServerImportSource.Clipboard)
        assertTrue(result.servers.isEmpty())
        assertEquals(1, result.skippedInsecureCount)
    }

    @Test
    fun subscriptionsCountRejectedLinksOnceAndKeepUsableServers() = runBlocking {
        val source = ProxyServerImportSource.SubscriptionUrl
        val mixed = importProxyServersFromText(
            "$hy2&pinSHA256=$pin#ok\n$vless\n$vless".encodeBase64(), source, tlsCertificatePinResolver = null
        )
        assertEquals(2, mixed.urlCount)
        assertEquals(1, mixed.servers.size)
        assertEquals(1, mixed.skippedInsecureCount)

        val rejected = importProxyServersFromText(
            "$hy2\n$vless&pcs=invalid".encodeBase64(), source, tlsCertificatePinResolver = null
        )
        assertTrue(rejected.servers.isEmpty())
        assertEquals(2, rejected.skippedInsecureCount)
    }

    @Test
    fun insecureLinksWithoutPinResolveAndPinTheServerCertificate() = runBlocking {
        val calls = mutableListOf<Triple<String, Int, String?>>()
        val resolver = TlsCertificatePinResolver { host, port, sni ->
            calls += Triple(host, port, sni)
            pin
        }
        val vmessJson = """{"add":"edge.example.com","port":8443,"id":"$id","tls":"tls","sni":"sni.example.com",
            "net":"ws","path":"/ws","insecure":true}""".trimIndent().replace("\n", "").encodeBase64()
        val text = listOf(
            "$vless&insecure=1#vless-auto",
            "$hy2#hy2-auto",
            "vmess://$vmessJson#vmess-auto",
        ).joinToString("\n")
        val result = importProxyServersFromText(text, ProxyServerImportSource.Clipboard, tlsCertificatePinResolver = resolver)
        assertEquals(3, result.servers.size)
        assertEquals(0, result.skippedInsecureCount)
        assertEquals(3, calls.size)
        assertTrue(Triple("example.com", 443, "example.com") in calls)
        assertTrue(Triple("edge.example.com", 8443, "sni.example.com") in calls)
        for (server in result.servers) {
            val exported = Url(requireNotNull(server.getUrlOrNull()))
            assertTrue(ProxyUrlInsecureKeys.none { exported.parameters[it] != null })
            val pinValue = exported.parameters["pcs"] ?: exported.parameters["pinSHA256"]
            assertEquals(pin, pinValue)
            val stream = requireNotNull(server.toXrayOutbound("t").streamSettings)
            val tls = stream.getValue("tlsSettings").jsonObject
            assertEquals(pin, tls.getValue("pinnedPeerCertSha256").jsonPrimitive.content)
            assertFalse("allowInsecure" in tls)
        }
    }

    @Test
    fun pinRecoveryKeepsRejectingExplicitBadPinsAndNonTlsLinks() = runBlocking {
        var calls = 0
        val resolver = TlsCertificatePinResolver { _, _, _ -> calls++; pin }
        val noTls = "vless://$id@example.com:443?security=none&insecure=1"
        val explicitBadPin = "$vless&pcs=bad"
        val noAnswer = "trojan://password@example.com:443?security=tls&allowInsecure=1"
        val result = importProxyServersFromText(
            listOf(noTls, explicitBadPin).joinToString("\n"),
            ProxyServerImportSource.Clipboard,
            tlsCertificatePinResolver = resolver,
        )
        assertTrue(result.servers.isEmpty())
        assertEquals(2, result.skippedInsecureCount)
        assertEquals(0, calls)

        val timeoutResolver = TlsCertificatePinResolver { _, _, _ -> null }
        val timedOut = importProxyServersFromText(
            noAnswer, ProxyServerImportSource.Clipboard, tlsCertificatePinResolver = timeoutResolver
        )
        assertTrue(timedOut.servers.isEmpty())
        assertEquals(1, timedOut.skippedInsecureCount)
    }

    private fun assertPinned(link: String, key: String, expected: String = pin) {
        val server = ProxyServer.parse(link)
        val exported = requireNotNull(server.getUrlOrNull())
        val parameters = Url(exported).parameters
        assertEquals(expected, parameters[key])
        assertTrue(ProxyUrlInsecureKeys.none { parameters[it] != null })
        for (node in listOf(server, ProxyServer.parse(exported))) {
            val stream = requireNotNull(node.toXrayOutbound("test").streamSettings)
            assertEquals("tls", stream.getValue("security").jsonPrimitive.content)
            val tls = stream.getValue("tlsSettings").jsonObject
            assertEquals(expected, tls.getValue("pinnedPeerCertSha256").jsonPrimitive.content)
            assertFalse("allowInsecure" in tls)
        }
    }
}
