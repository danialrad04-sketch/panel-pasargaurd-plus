package com.pasarguard.vpn.ui.screens.servers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.VpnServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Offline, equirectangular dots and label positions from Natural Earth 1:110m countries.
private data class Atlas(val dots: List<Offset>, val positions: Map<String, Offset>)

/**
 * Server map / route atlas retinted to Donino night + cobalt/orange. Pins glow orange for the
 * selected country, cobalt otherwise.
 */
@Composable
internal fun RouteAtlas(servers: List<VpnServer>, country: String, onCountry: (String) -> Unit,
                        onInspect: (String) -> Unit) {
    val context = LocalContext.current
    val atlas by produceState<Atlas?>(null) {
        value = withContext(Dispatchers.IO) {
            val dots = mutableListOf<Offset>()
            val positions = mutableMapOf<String, Offset>()
            context.assets.open("atlas.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val (code, lon, lat) = line.split(' ')
                    val point = Offset((lon.toFloat() + 180) / 360, (85 - lat.toFloat()) / 145)
                    if (code == ".") dots.add(point) else positions[code] = point
                }
            }
            Atlas(dots, positions)
        }
    }
    val groups = servers.groupBy { it.countryCode }
    val pins = groups.keys.mapNotNull { code -> atlas?.positions?.get(code)?.let { code to it } }
    var compare by remember { mutableStateOf(false) }
    val leaders = remember(servers, country) {
        servers.filter { (it.pingMs ?: 0) > 0 && (country.isEmpty() || it.countryCode == country) }
            .sortedWith(compareByDescending<VpnServer> { it.stabilityScore }.thenBy { it.pingMs })
            .take(3)
    }
    val best = leaders.firstOrNull()
    val mint = BrandConfig.cobalt
    val countryAccent = BrandConfig.orange
    Column(Modifier.fillMaxWidth().background(
        Brush.linearGradient(listOf(Color(0xFF0B1533), Color(0xFF17224A))), RoundedCornerShape(24.dp)
    ).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.atlas_heading, servers.size), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().aspectRatio(2.4f).pointerInput(pins, country) {
            detectTapGestures { tap ->
                fun distance(point: Offset) = (Offset(point.x * size.width, point.y * size.height) - tap).getDistance()
                val hit = pins.minByOrNull { distance(it.second) }
                if (hit != null && distance(hit.second) < 22.dp.toPx()) onCountry(if (country == hit.first) "" else hit.first)
            }
        }) {
            fun project(p: Offset) = Offset(p.x * size.width, p.y * size.height)
            atlas?.dots?.forEach { drawCircle(Color(0xFF2B46FF).copy(.20f), size.width / 365, project(it)) }
            pins.forEach { (code, point) ->
                val color = if (code == country) countryAccent else mint
                drawCircle(color.copy(.20f), 10.dp.toPx(), project(point))
                drawCircle(color, 4.dp.toPx(), project(point))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.forEach { (code, rows) ->
                val active = code == country
                Surface(onClick = { onCountry(if (active) "" else code) }, shape = RoundedCornerShape(12.dp),
                    color = if (active) countryAccent.copy(.15f) else Color.White.copy(.08f)) {
                    Text("${rows.first().flagEmoji}  $code · ${rows.size}", Modifier.padding(10.dp),
                        color = if (active) Color.Black else Color.White.copy(.85f))
                }
            }
        }
        if (best != null) {
            TextButton(onClick = { onInspect(best.id) }) {
                Text(stringResource(R.string.atlas_best, best.name, best.pingMs ?: 0), color = mint)
            }
            if (leaders.size > 1) {
                TextButton(onClick = { compare = !compare }) {
                    Text(stringResource(if (compare) R.string.four_hide else R.string.four_compare), color = Color.White)
                }
                androidx.compose.animation.AnimatedVisibility(visible = compare) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.four_metrics), color = BrandConfig.cobalt.copy(.85f),
                            style = MaterialTheme.typography.bodySmall)
                        val slowest = leaders.maxOf { it.pingMs ?: 1 }
                        leaders.forEach { server ->
                            Surface(onClick = { onInspect(server.id) }, color = Color.White.copy(.08f),
                                shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(server.flagEmoji + "  " + server.name, color = Color.White)
                                    Text("\u2066${server.pingMs} ms   ·   ${server.jitterMs} ms   ·   ${server.packetLossPct}%\u2069",
                                        color = mint, style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { (server.pingMs ?: 0).toFloat() / slowest },
                                        modifier = Modifier.fillMaxWidth(), color = mint, trackColor = Color.White.copy(.10f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
