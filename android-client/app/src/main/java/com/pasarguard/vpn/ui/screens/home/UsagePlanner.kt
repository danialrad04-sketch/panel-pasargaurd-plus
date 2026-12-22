package com.pasarguard.vpn.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.SubscriptionInfo
import com.pasarguard.vpn.domain.model.SubscriptionStatus
import com.pasarguard.vpn.util.Formatters

@Composable
internal fun UsagePlanner(sub: SubscriptionInfo, digits: Boolean, statistics: () -> Unit) {
    val bytes = sub.remainingTrafficBytes ?: return
    val seconds = sub.remainingSeconds() ?: return
    if (sub.status != SubscriptionStatus.ACTIVE || seconds <= 0 || bytes <= 0) return
    val days = (seconds - 1) / 86400 + 1
    var reserve by rememberSaveable { mutableStateOf(10f) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val buffer = (bytes / 100) * reserve.toLong()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.four_budget), style = MaterialTheme.typography.labelMedium)
                Text(Formatters.formatBytes((bytes - buffer) / days, digits),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.four_hide else R.string.four_adjust))
            }
        }
        AnimatedVisibility(expanded) {
            Column {
                Text(stringResource(R.string.four_reserve, Formatters.formatNumber(reserve.toLong(), digits),
                    Formatters.formatBytes(buffer, digits)))
                Slider(value = reserve, onValueChange = { reserve = it.toInt().toFloat() },
                    valueRange = 0f..30f, steps = 5)
                Text(stringResource(R.string.four_basis, Formatters.formatNumber(days, digits),
                    Formatters.formatRelativeSync(sub.lastSyncedEpochMs, digits)),
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = statistics) { Text(stringResource(R.string.four_usage)) }
            }
        }
    }
}
