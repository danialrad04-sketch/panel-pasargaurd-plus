package com.pasarguard.vpn.ui.screens.servers

import java.net.InetAddress

// Offline classification of literal addresses only. Source https://api.cloudflare.com/client/v4/ips
internal object CloudflareNetwork {
    private val prefixes = listOf(
        "173.245.48.0/20",
        "103.21.244.0/22",
        "103.22.200.0/22",
        "103.31.4.0/22",
        "141.101.64.0/18",
        "108.162.192.0/18",
        "190.93.240.0/20",
        "188.114.96.0/20",
        "197.234.240.0/22",
        "198.41.128.0/17",
        "162.158.0.0/15",
        "104.16.0.0/13",
        "104.24.0.0/14",
        "172.64.0.0/13",
        "131.0.72.0/22",
        "2400:cb00::/32",
        "2606:4700::/32",
        "2803:f800::/32",
        "2405:b500::/32",
        "2405:8100::/32",
        "2a06:98c0::/29",
        "2c0f:f248::/32",
    ).map { cidr ->
        InetAddress.getByName(cidr.substringBefore('/')).address to cidr.substringAfter('/').toInt()
    }

    fun contains(host: String): Boolean {
        val literal = host.removeSurrounding("[", "]")
        if (':' !in literal && !literal.matches(Regex("""[0-9]+(\.[0-9]+){3}"""))) return false
        if (!literal.matches(Regex("[a-fA-F0-9:.]+"))) return false
        val bytes = runCatching { InetAddress.getByName(literal).address }.getOrNull() ?: return false
        return prefixes.any { (network, bits) ->
            network.size == bytes.size && (0 until bits).all { bit ->
                val difference = network[bit / 8].toInt() xor bytes[bit / 8].toInt()
                difference and (128 shr (bit % 8)) == 0
            }
        }
    }
}
