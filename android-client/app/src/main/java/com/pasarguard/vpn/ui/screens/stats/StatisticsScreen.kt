package com.pasarguard.vpn.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextDirection
import com.pasarguard.vpn.ui.components.PasarDialog
import com.pasarguard.vpn.ui.screens.diagnostics.NetworkHeader
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.SessionStatRecord
import com.pasarguard.vpn.domain.repository.ServerRepository
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.EmptyStateView
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val serverRepository: ServerRepository
) : ViewModel() {

    val sessions: StateFlow<List<SessionStatRecord>> = serverRepository.observeSessionStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun clearAll() {
        viewModelScope.launch { serverRepository.clearSessionStats() }
    }
}

@Composable
fun StatisticsScreen(
    onBack: () -> Unit,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val history by viewModel.sessions.collectAsStateWithLifecycle()
    var window by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(7) }
    val dates = usageDates(window)
    val sessions = remember(history, dates) {
        if (dates.isEmpty()) history else history.filter { it.dayKey in dates }
    }
    val colors = PasarGuardTheme.colors
    val persianDigits = LocalPersianDigits.current

    val totalDownload = sessions.sumOf { it.downloadBytes }
    val totalUpload = sessions.sumOf { it.uploadBytes }
    val totalDurationMs = sessions.sumOf { it.durationMs }

    val topServers = sessions
        .groupBy { it.serverName }
        .map { (name, list) -> name to list.sumOf { it.downloadBytes + it.uploadBytes } }
        .sortedByDescending { it.second }
        .take(5)
    val maxServerBytes = (topServers.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)

    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        PasarDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.stats_clear_history)) },
            text = { Text(stringResource(R.string.stats_clear_history_body)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; viewModel.clearAll() }) {
                    Text(stringResource(R.string.action_delete), color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    DeepSpaceBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.md),
            contentPadding = PaddingValues(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                NetworkHeader(stringResource(R.string.stats_title), onBack) {
                    if (history.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.stats_clear_history),
                                tint = colors.statusDanger)
                        }
                    }
                }
            }
            item(key = "usage-window") {
                UsageChart(window, dates, sessions, persianDigits) { window = it }
            }
            item {
                TrafficOverview(totalDownload, totalUpload, totalDurationMs, sessions.size, persianDigits)
                if (window == 30 && sessions.isNotEmpty()) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val fa = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
                    val summary = buildString {
                        appendLine(if (fa) "دونینو · ۳۰ روز من" else "Donino · My last 30 days")
                        appendLine("↓ " + Formatters.formatBytes(totalDownload, persianDigits) + "   ↑ " +
                            Formatters.formatBytes(totalUpload, persianDigits))
                        appendLine("◷ " + Formatters.formatDuration(totalDurationMs, persianDigits))
                        append(sessions.map { it.dayKey }.distinct().size)
                        append(if (fa) " روز فعال" else " active days")
                    }
                    TextButton(onClick = {
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, summary)
                        ctx.startActivity(android.content.Intent.createChooser(share, null))
                    }) { Text(if (fa) "اشتراک گزارش ۳۰ روزه بدون نام سرورها" else "Share 30-day report without server names") }
                }
            }

            if (sessions.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Rounded.BarChart,
                        title = stringResource(R.string.stats_empty_title),
                        description = stringResource(R.string.stats_empty_desc)
                    )
                }
            } else {
                // Most-used servers bar breakdown
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                        Text(
                            text = stringResource(R.string.stats_top_servers),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Spacer(Modifier.height(Spacing.md))
                        topServers.forEach { (name, bytes) ->
                            val frac = (bytes.toFloat() / maxServerBytes.toFloat()).coerceIn(0f, 1f)
                            Column(modifier = Modifier.padding(bottom = Spacing.sm)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = Formatters.formatBytes(bytes, persianDigits),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.heroEnd
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.textMuted.copy(alpha = 0.2f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
                                            )
                                    )
                                }
                            }
                        }
                    }
                }

                // Recent Sessions
                item {
                    Text(
                        text = stringResource(R.string.stats_recent_sessions),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                }

                items(items = sessions.take(30), key = { it.id }) { rec ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.serverName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${rec.dayKey} • ${rec.engineLabel} • ${
                                        Formatters.formatDuration(rec.durationMs, persianDigits)
                                    }",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                            Text(
                                text = Formatters.formatBytes(rec.downloadBytes + rec.uploadBytes, persianDigits),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.heroEnd
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrafficOverview(download: Long, upload: Long, duration: Long, count: Int, digits: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val total = download + upload
    val downTint = scheme.primary
    val upTint = if (scheme.secondary == downTint) colors.statusConnected else scheme.secondary
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 26.dp, contentPadding = PaddingValues(0.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(downTint.copy(.16f), upTint.copy(.025f))))
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(72.dp)) {
                        val stroke = Stroke(width = 10.dp.toPx())
                        drawCircle(colors.textMuted.copy(.14f), style = stroke)
                        if (total > 0) {
                            val sweep = 360f * download / total
                            drawArc(downTint, -90f, sweep, false, style = stroke)
                            drawArc(upTint, -90f + sweep, 360f - sweep, false, style = stroke)
                            repeat(24) { tick ->
                                drawArc(scheme.surface, tick * 15f, 1.8f, false, style = stroke)
                            }
                        }
                    }
                    Icon(Icons.Rounded.BarChart, null, Modifier.size(28.dp), tint = colors.textPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.net_traffic), style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary)
                    Text(
                        Formatters.formatBytes(total, digits), color = colors.textPrimary,
                        style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Ltr)
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Keep larger units and translated labels intact with accessibility fonts.
                val stack = maxWidth.value < 255 * androidx.compose.ui.platform.LocalDensity.current.fontScale
                if (stack) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrafficValue(Modifier.fillMaxWidth(), stringResource(R.string.home_download), Formatters.formatBytes(download, digits),
                            downTint, Icons.Rounded.ArrowDownward)
                        TrafficValue(Modifier.fillMaxWidth(), stringResource(R.string.home_upload), Formatters.formatBytes(upload, digits),
                            upTint, Icons.Rounded.ArrowUpward)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrafficValue(Modifier.weight(1f), stringResource(R.string.home_download),
                            Formatters.formatBytes(download, digits), downTint, Icons.Rounded.ArrowDownward)
                        TrafficValue(Modifier.weight(1f), stringResource(R.string.home_upload),
                            Formatters.formatBytes(upload, digits), upTint, Icons.Rounded.ArrowUpward)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.stats_total_time), style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary)
                    Text(Formatters.formatDuration(duration, digits), style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.stats_sessions_count), style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary)
                    Text(Formatters.formatNumber(count.toLong(), digits), style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun TrafficValue(modifier: Modifier, title: String, value: String, tint: Color, icon: ImageVector) {
    Column(
        modifier.background(tint.copy(.10f), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = tint)
            Text(title, style = MaterialTheme.typography.labelMedium, color = PasarGuardTheme.colors.textSecondary)
        }
        Text(value, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
            color = tint)
    }
}
