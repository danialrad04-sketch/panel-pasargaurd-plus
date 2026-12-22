package com.pasarguard.vpn.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.data.api.Studio
import com.pasarguard.vpn.ui.screens.billing.PlanLandscape

@Composable
internal fun StudioStrip(feed: Studio, fa: Boolean, servers: () -> Unit, store: () -> Unit,
                         stats: () -> Unit, diagnostics: () -> Unit) {
    if (feed.minimum > BuildConfig.VERSION_CODE) {
        Text(if (fa) "برای استفاده از امکانات جدید، برنامه را از تنظیمات به‌روز کنید." else
            "Update from Settings for the latest features.", color = MaterialTheme.colorScheme.primary)
    }
    if (feed.maintenance.isNotBlank()) Text(feed.maintenance, color = MaterialTheme.colorScheme.error)
    if (feed.stories.isEmpty()) return
    var closed by rememberSaveable(feed.revision) { mutableStateOf(false) }
    if (closed) return
    val now by produceState(System.currentTimeMillis(), feed.revision) {
        while (feed.stories.any { it.until > value }) {
            kotlinx.coroutines.delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val live = feed.stories.filter { it.until == 0L || it.until > now }
    if (live.isEmpty()) return
    var position by rememberSaveable(feed.revision) { mutableStateOf(0) }
    val index = position.coerceIn(live.indices)
    val story = live[index]
    val hue = when (story.art) {
        "violet" -> Color(0xFF403063)
        "sunset" -> Color(0xFF592D39)
        else -> Color(0xFF104B50)
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)
        .background(Brush.linearGradient(listOf(hue, Color(0xFF0B1527))), RoundedCornerShape(24.dp))
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            live.indices.forEach {
                Box(Modifier.weight(1f).height(3.dp).background(Color.White.copy(if (it == index) .95f else .24f)))
            }
        }
        PlanLandscape(story.title, when (story.art) { "violet" -> 120; "sunset" -> 60; else -> 10 })
        Text(story.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text(story.body, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE0EAF5))
        if (story.until > now) {
            val minutes = (story.until - now + 59999) / 60000
            Text(if (fa) "تا پایان نمایش · ${minutes/60} ساعت و ${minutes%60} دقیقه"
                else "${minutes/60}h ${minutes%60}m left", color = Color(0xFFFFDB93))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val go = when (story.action) {
                "store" -> store
                "servers" -> servers
                "stats" -> stats
                else -> diagnostics
            }
            Button(onClick = go, modifier = Modifier.weight(1f)) { Text(story.label) }
            if (live.size > 1) TextButton(onClick = { position = (index + 1) % live.size }) {
                Text(if (fa) "بعدی" else "Next", color = Color.White)
            }
            TextButton(onClick = { closed = true }) { Text(if (fa) "بستن" else "Close", color = Color.White) }
        }
    }
}

@Composable
internal fun RouteRadar(routes: List<com.pasarguard.vpn.domain.model.VpnServer>, fa: Boolean, open: () -> Unit) {
    val result = remember(routes) {
        routes.count { (it.pingMs ?: 0) > 0 } to routes.count { it.pingMs != null }
    }
    if (result.second == 0) return
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (fa) "رادار · پاسخ ${result.first} از ${result.second} مسیر در آخرین تست"
                else "Radar · ${result.first} of ${result.second} responded in last tests",
                style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(progress = { result.first.toFloat() / result.second }, modifier = Modifier.fillMaxWidth())
        }
    }
}
