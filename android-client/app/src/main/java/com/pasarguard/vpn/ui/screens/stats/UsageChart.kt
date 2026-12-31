package com.pasarguard.vpn.ui.screens.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.SessionStatRecord
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import com.pasarguard.vpn.util.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
internal fun usageDates(window: Int): List<String> {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    return remember(window, now) {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DATE, 1 - window)
        }
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        List(window) {
            format.format(calendar.time).also { calendar.add(Calendar.DATE, 1) }
        }
    }
}

private data class Interval(val name: String, val down: Long, val up: Long) {
    val total get() = down + up
}

@Composable
internal fun UsageChart(window: Int, dates: List<String>, sessions: List<SessionStatRecord>,
                        digits: Boolean, change: (Int) -> Unit) {
    val groups = remember(dates, sessions) {
        val days = sessions.groupBy { it.dayKey }
        dates.chunked(if (window == 30) 5 else 1).map { range ->
            val rows = range.flatMap { days[it].orEmpty() }
            val label = range.first().takeLast(5) +
                if (range.size > 1) " – " + range.last().takeLast(5) else ""
            Interval(label, rows.sumOf { it.downloadBytes }, rows.sumOf { it.uploadBytes })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7 to R.string.four_week, 30 to R.string.four_month, 0 to R.string.four_all).forEach { (days, title) ->
                FilterChip(selected = window == days, onClick = { change(days) }, label = { Text(stringResource(title)) })
            }
        }
        if (groups.isEmpty() || sessions.isEmpty()) return@Column
        val peak = groups.maxOf { it.total }.coerceAtLeast(1)
        var picked by remember(dates) { mutableStateOf(groups.indexOfLast { it.total > 0 }.coerceAtLeast(0)) }
        val focus = groups[picked]
        val quiet = rememberReduceMotion()
        val mint = BrandConfig.cobalt
        val iris = BrandConfig.orange
        fun label(item: Interval) = "\u2066" + Formatters.toPersianDigitsIfNeeded(item.name, digits) + "\u2069"
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF0B1533), Color(0xFF17224A))))
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.four_usage) + "   " + label(focus), color = Color.White)
            Text(Formatters.formatBytes(focus.total, digits), color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                groups.forEachIndexed { index, group ->
                    val target = group.total.toFloat() / peak
                    val height = if (quiet) target else animateFloatAsState(target, label = "traffic").value
                    val desc = label(group) + "  " + Formatters.formatBytes(group.total, digits)
                    val active = picked == index
                    Column(Modifier.weight(1f).height(118.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(if (active) .17f else .045f))
                        .semantics { contentDescription = desc; selected = active }
                        .clickable { picked = index }.padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        val bar = Modifier.fillMaxWidth(.56f).clip(RoundedCornerShape(6.dp))
                        val split = group.up.toFloat() / group.total.coerceAtLeast(1)
                        Column(bar.height((height.coerceIn(0f,1f) * 78f + 2f).dp)
                            .background(if (group.total > 0) mint else Color.White.copy(.25f))) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight(split).background(iris))
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(Formatters.toPersianDigitsIfNeeded(group.name.takeLast(2), digits),
                            style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
            Text("↓  " + Formatters.formatBytes(focus.down, digits), color = mint)
            Text("↑  " + Formatters.formatBytes(focus.up, digits), color = iris)
            Text(stringResource(if (window == 30) R.string.four_five else R.string.four_day),
                color = Color(0xFFCED8EB), style = MaterialTheme.typography.bodySmall)
        }
    }
}
