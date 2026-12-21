package com.pasarguard.vpn.vpn

import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.json.*

/** A single authenticated CONNECT-IP gateway, independent of the inner TLS server. */
internal object MasqueProfile {
    private fun decode(value: String) = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")

    fun outbound(link: String): JsonObject {
        require(link.length in 1..8192)
        val uri = URI(link.trim())
        require(uri.scheme.equals("masque", ignoreCase = true))
        val gateway = requireNotNull(uri.host).removeSurrounding("[", "]")
        val port = if (uri.port == -1) 443 else uri.port
        require(port in 1..65535)
        val parameters = mutableMapOf<String, String>()
        for (pair in uri.rawQuery.orEmpty().split('&').filter { it.isNotBlank() }) {
            val key = decode(pair.substringBefore('=')).lowercase()
            require(key in setOf("alpn", "publickey", "address", "dns", "path", "host", "sni", "security", "type"))
            require(parameters.put(key, decode(pair.substringAfter('=', ""))) == null)
        }
        require(parameters.getOrDefault("security", "tls") == "tls")
        require(parameters.getOrDefault("type", "masque") == "masque")
        val alpn = parameters["alpn"] ?: "h3"
        require(alpn == "h2" || alpn == "h3")
        val credentials = requireNotNull(uri.rawUserInfo)
        val warp = !parameters["publickey"].isNullOrBlank()
        val path = parameters["path"] ?: uri.rawPath.orEmpty()
        require(path.isEmpty() || path.startsWith('/'))
        val host = parameters["host"].orEmpty().ifBlank { gateway }
        val name = parameters["sni"].orEmpty().ifBlank { host }
        require(name.equals(host, true))
        if (!warp) require(host.equals(gateway, true))
        fun list(key: String) = parameters[key].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return buildJsonObject {
            put("tag", "masque-gateway")
            put("protocol", "masque")
            putJsonObject("settings") {
                put("address", gateway)
                put("port", port)
                putJsonArray("remoteDNS") { list("dns").forEach { add(it) } }
            }
            putJsonObject("streamSettings") {
                put("network", "masque")
                put("security", "tls")
                putJsonObject("tlsSettings") {
                    put("serverName", name)
                    putJsonArray("alpn") { add(alpn) }
                    put("allowInsecure", false)
                }
                putJsonObject("masqueSettings") {
                    if (path.isNotEmpty()) put("path", path)
                    if (warp) {
                        require(credentials.isNotBlank() && list("address").isNotEmpty())
                        if (!parameters["host"].isNullOrBlank()) put("host", host)
                        putJsonObject("warp") {
                            put("privateKey", decode(credentials))
                            put("publicKey", parameters.getValue("publickey"))
                            putJsonArray("address") { list("address").forEach { add(it) } }
                        }
                    } else {
                        val user = decode(credentials.substringBefore(':'))
                        val pass = decode(credentials.substringAfter(':', ""))
                        require(user.isNotBlank() && ':' !in user && pass.isNotEmpty())
                        put("user", user)
                        put("pass", pass)
                    }
                }
            }
        }
    }
}
