package com.pasarguard.vpn.ui.screens.servers

import android.net.Uri
import android.util.Patterns
import com.pasarguard.vpn.data.db.ServerDao
import com.pasarguard.vpn.data.db.ServerEntity
import com.pasarguard.vpn.data.parser.ProxyLinkParser
import com.pasarguard.vpn.domain.model.ProtocolConfig
import com.pasarguard.vpn.domain.model.VpnServer
import com.pasarguard.vpn.vpn.core.XrayCore
import java.net.Inet6Address
import java.net.InetAddress
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull

internal fun VpnServer.supportsEndpointTest(): Boolean {
    if (isCommunityRoute || rawXrayConfigJson != null || securityLabel != "TLS") return false
    return when (val c = config) {
        is ProtocolConfig.Vless -> !c.allowInsecure && c.host.isNotBlank()
        is ProtocolConfig.Trojan -> !c.allowInsecure && c.host.isNotBlank()
        else -> false
    }
}

internal fun validEndpoint(value: String): Boolean {
    if (value.length !in 1..253) return false
    if (':' in value) return value.matches(Regex("[a-fA-F0-9:.]+")) &&
        runCatching { InetAddress.getByName(value) is Inet6Address }.getOrDefault(false)
    return if (value.all { it.isDigit() || it == '.' }) Patterns.IP_ADDRESS.matcher(value).matches()
    else Patterns.DOMAIN_NAME.matcher(value).matches()
}

data class EndpointResult(val server: VpnServer, val delay: Int)

class EndpointTester @Inject constructor(
    private val parser: ProxyLinkParser,
    private val core: XrayCore,
    private val dao: ServerDao
) {
    suspend fun test(source: VpnServer, host: String): EndpointResult? {
        require(source.supportsEndpointTest() && validEndpoint(host))
        val uri = Uri.parse(source.rawUri)
        val credentials = uri.encodedAuthority?.substringBeforeLast('@', "") ?: return null
        if (credentials.isEmpty()) return null
        val address = if (':' in host) "[$host]" else host
        val link = uri.buildUpon()
            .encodedAuthority("$credentials@$address:${source.port}")
            .fragment("${source.name} · $host").build().toString()
        val candidate = parser.parseSingleUri(link) ?: return null
        if (candidate.config != source.config || candidate.port != source.port ||
            candidate.address.removeSurrounding("[", "]") != host) return null
        val delay = withTimeoutOrNull(12000) {
            core.strictUrlTest(candidate, "https://www.gstatic.com/generate_204")
        } ?: return null
        return if (delay > 0) EndpointResult(candidate, delay) else null
    }

    suspend fun save(result: EndpointResult): Boolean {
        val s = result.server
        return dao.insertVariant(ServerEntity(
            id = s.id, name = s.name, protocol = s.protocol.name, address = s.address,
            port = s.port, countryCode = s.countryCode, flagEmoji = s.flagEmoji,
            rawUri = s.rawUri, pingMs = result.delay, isFavorite = false,
            groupName = "Manual", sortOrder = Int.MAX_VALUE
        )) != -1L
    }
}
