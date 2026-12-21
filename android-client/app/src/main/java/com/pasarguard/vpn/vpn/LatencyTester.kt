package com.pasarguard.vpn.vpn

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LatencyTester @Inject constructor() {

    /**
     * Measures TCP handshake RTT to [host]:[port].
     * Returns latency in milliseconds, or `-1` if unreachable/timed out.
     */
    suspend fun measureTcpPing(
        host: String,
        port: Int,
        timeoutMs: Int = 2_800,
        publicOnly: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        runCatching {
            val destination = if (publicOnly) {
                val address = InetAddress.getAllByName(host).firstOrNull(::isPublic) ?: return@withContext -1
                InetSocketAddress(address, port)
            } else InetSocketAddress(host, port)
            Socket().use { socket ->
                socket.connect(destination, timeoutMs)
                (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
            }
        }.getOrDefault(-1)
    }

    private fun isPublic(ip: InetAddress): Boolean {
        if (ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress ||
            ip.isSiteLocalAddress || ip.isMulticastAddress) return false
        val bytes = ip.address
        val first = bytes[0].toInt() and 255
        val second = bytes[1].toInt() and 255
        if (bytes.size == 16) return first in 0x20..0x3f
        return first in 1..223 && !(first == 100 && second in 64..127) && !(first == 198 && second in 18..19)
    }
}
