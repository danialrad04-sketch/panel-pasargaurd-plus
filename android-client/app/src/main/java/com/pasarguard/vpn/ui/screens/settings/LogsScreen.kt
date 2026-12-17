package com.pasarguard.vpn.ui.screens.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.saveable.rememberSaveable
import com.pasarguard.vpn.ui.components.PasarDialog
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.EmptyStateView
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.SanitizedLogBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogsScreen(onBack: () -> Unit) {
    val logs by SanitizedLogBuffer.logs.collectAsStateWithLifecycle()
    val colors = PasarGuardTheme.colors
    val context = LocalContext.current
    var levelFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(logs, levelFilter, query) {
        val term = query.trim()
        logs.asReversed().filter {
            (levelFilter == null || it.level == levelFilter) &&
                (term.isEmpty() || it.tag.contains(term, ignoreCase = true) || it.message.contains(term, ignoreCase = true))
        }
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    DeepSpaceBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding().imePadding()
                .padding(horizontal = Spacing.md)
        ) {
            ToolHeading(stringResource(R.string.logs_title), onBack) {
                Row {
                    IconButton(onClick = {
                        val report = SanitizedLogBuffer.exportReport(
                            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            coreVersion = "Xray-core + sing-box"
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Donino Vpn Sanitized Diagnostics")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, null))
                    }) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share), tint = colors.heroEnd)
                    }
                    IconButton(enabled = logs.isNotEmpty(), onClick = { confirmClear = true }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.action_delete),
                            tint = if (logs.isEmpty()) colors.textMuted else colors.statusDanger)
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(100) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.glass_clear_search))
                    }
                },
                singleLine = true,
                label = { Text(stringResource(R.string.glass_logs_query)) },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                FilterChip(
                    selected = levelFilter == null,
                    onClick = { levelFilter = null },
                    label = { Text(stringResource(R.string.servers_filter_all)) }
                )
                FilterChip(
                    selected = levelFilter == "WARN",
                    onClick = { levelFilter = "WARN" },
                    label = { Text("WARN") }
                )
                FilterChip(
                    selected = levelFilter == "ERROR",
                    onClick = { levelFilter = "ERROR" },
                    label = { Text("ERROR") }
                )
            }

            Spacer(Modifier.height(Spacing.sm))

            if (filtered.isEmpty()) {
                EmptyStateView(
                    title = stringResource(R.string.logs_empty_title),
                    description = stringResource(if (logs.isEmpty()) R.string.logs_empty_desc else R.string.glass_no_logs)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered) { entry ->
                        val badgeColor = when (entry.level) {
                            "ERROR" -> colors.statusDanger
                            "WARN" -> colors.statusWarning
                            else -> colors.heroEnd
                        }
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ToolBadge(entry.level, badgeColor)
                                Text(entry.tag, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                                Text(timeFmt.format(Date(entry.timestampMs)), color = colors.textSecondary,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        PasarDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.glass_logs_clear)) },
            text = { Text(stringResource(R.string.logs_subtitle)) },
            confirmButton = {
                TextButton(onClick = { SanitizedLogBuffer.clear(); confirmClear = false }) {
                    Text(stringResource(R.string.action_delete), color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
