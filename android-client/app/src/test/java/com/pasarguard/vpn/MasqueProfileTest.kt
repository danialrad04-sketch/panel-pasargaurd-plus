package com.pasarguard.vpn

import com.pasarguard.vpn.data.parser.ProxyLinkParser
import com.pasarguard.vpn.vpn.XrayConfigBuilder
import com.pasarguard.vpn.vpn.core.VpnBuildOptions
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MasqueProfileTest {
    private val parser = ProxyLinkParser()
    private val builder = XrayConfigBuilder()
    private val source = requireNotNull(parser.parseSingleUri(
        "trojan://example@service.example:443?security=tls&type=ws&host=service.example&path=%2Ftest"
    ))

    @Test fun chainSurvivesStorageAndTunPreparation() {
        val json = builder.buildMasqueProfile(source, "masque://demo:p%40ss@gateway.example:443?alpn=h2")
        val restored = parser.parseXrayJsonSubscription(json).single()
        assertEquals(source.address, restored.address)
        assertFalse(restored.rawUri.contains("p@ss"))
        for (profile in listOf(builder.buildDelayTestConfigJson(restored), builder.buildConfigJson(restored, VpnBuildOptions()))) {
            val outputs = Json.parseToJsonElement(profile).jsonObject.getValue("outbounds").jsonArray
            val stream = outputs[0].jsonObject.getValue("streamSettings").jsonObject
            val gateway = outputs[1].jsonObject
            assertEquals(gateway["tag"], stream.getValue("sockopt").jsonObject["dialerProxy"])
            assertEquals(JsonPrimitive("tls"), stream["security"])
            assertEquals(JsonPrimitive("masque"), gateway["protocol"])
            val transport = gateway.getValue("streamSettings").jsonObject
            assertEquals(JsonPrimitive("p@ss"), transport.getValue("masqueSettings").jsonObject["pass"])
            assertEquals(JsonPrimitive("h2"), transport.getValue("tlsSettings").jsonObject.getValue("alpn").jsonArray.single())
        }
    }

    @Test fun rejectsInvalidProfiles() {
        for (link in listOf("https://gateway.example", "masque://gateway.example",
            "masque://a:b@gateway.example?alpn=h1", "masque://a:b@gateway.example?insecure=1")) {
            assertTrue(runCatching { builder.buildMasqueProfile(source, link) }.isFailure)
        }
    }
}
