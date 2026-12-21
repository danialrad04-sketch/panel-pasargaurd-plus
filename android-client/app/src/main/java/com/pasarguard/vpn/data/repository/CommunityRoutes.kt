package com.pasarguard.vpn.data.repository

import com.pasarguard.vpn.BuildConfig
import android.text.Html
import android.text.style.URLSpan
import com.pasarguard.vpn.data.parser.ProxyLinkParser
import com.pasarguard.vpn.domain.model.CommunitySource
import com.pasarguard.vpn.domain.model.VpnServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommunityRoutes @Inject constructor(private val parser: ProxyLinkParser) {
    // Separate client. A public source must never receive subscription headers or account tokens.
    private val http = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun fetch(source: CommunitySource): List<VpnServer> = withContext(Dispatchers.IO) {
        val relay = BuildConfig.BILLING_BASE_URL.toHttpUrlOrNull()?.takeIf { it.isHttps }
            ?.newBuilder()?.addPathSegments("v1/service/community")
            ?.addPathSegment(source.name.lowercase(java.util.Locale.ROOT))?.build()
        if (relay != null) {
            val mirrored = try {
                parse(source, read(relay.toString()), allowExternalFeed = false)
            } catch (_: IOException) {
                emptyList()
            }
            if (mirrored.isNotEmpty()) return@withContext mirrored
        }
        val direct = try {
            parse(source, read(source.url), allowExternalFeed = true)
        } catch (error: IOException) {
            if (source != CommunitySource.GITHUB) throw error
            emptyList()
        }
        if (direct.isNotEmpty() || source != CommunitySource.GITHUB) direct
        else parse(source, read(GITHUB_CDN), allowExternalFeed = false)
    }

    private fun parse(source: CommunitySource, payload: String, allowExternalFeed: Boolean): List<VpnServer> {
        val candidates = when (source) {
            CommunitySource.GITHUB -> parseShareLinks(payload)
            CommunitySource.TELEGRAM -> {
                val content = Html.fromHtml(payload, Html.FROM_HTML_MODE_COMPACT)
                val links = content.getSpans(0, content.length, URLSpan::class.java).map { it.url }
                // Follow only known public GitHub subscription feeds. Telegram message links stay untrusted.
                val feed = links.firstOrNull { allowExternalFeed && it in trustedFeeds }
                val fromFeed = if (feed == null) emptyList() else try {
                    parseShareLinks(read(feed))
                } catch (_: IOException) {
                    emptyList()
                }
                (fromFeed + parser.parseLinks(shareLink.findAll(content)
                    .take(MAX_CANDIDATES).map { it.value }.toList())).distinctBy { it.id }
            }
        }
        return candidates.filter { it.rawXrayConfigJson.isNullOrBlank() }.take(MAX_ROUTES)
    }

    private fun parseShareLinks(payload: String): List<VpnServer> {
        val trimmed = payload.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return emptyList()
        return parser.parseSubscriptionPayload(trimmed)
    }

    private fun read(url: String): String {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Community source unavailable")
            val body = response.body ?: throw IOException("Empty community source")
            val data = body.source()
            if (data.request(MAX_BYTES + 1)) throw IOException("Community source too large")
            return data.readUtf8()
        }
    }

    private companion object {
        const val GITHUB_CDN = "https://cdn.jsdelivr.net/gh/peasoft/NoMoreWalls@master/list.txt"
        const val MAX_BYTES = 512_000L
        const val MAX_CANDIDATES = 160
        const val MAX_ROUTES = 70
        val trustedFeeds = setOf(CommunitySource.GITHUB.url)
        val shareLink = Regex("""(?:vless|vmess|trojan|ss)://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    }
}
