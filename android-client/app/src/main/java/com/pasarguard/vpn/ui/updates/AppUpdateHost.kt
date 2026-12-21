package com.pasarguard.vpn.ui.updates

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.data.diagnostics.UPDATE_BYTES
import com.pasarguard.vpn.data.diagnostics.UPDATE_ERROR
import com.pasarguard.vpn.data.diagnostics.UPDATE_TAG
import com.pasarguard.vpn.data.diagnostics.UPDATE_TOTAL
import com.pasarguard.vpn.data.diagnostics.UpdateChecker
import com.pasarguard.vpn.domain.model.AppUpdateInfo
import com.pasarguard.vpn.ui.components.PasarDialog
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalUpdateVisible = androidx.compose.runtime.compositionLocalOf { false }
val LocalCheckForUpdates = staticCompositionLocalOf<(() -> Unit)?> { null }

data class AutoDownloadSetting(val enabled: Boolean, val onChange: (Boolean) -> Unit)
val LocalAutoDownloadSetting = staticCompositionLocalOf<AutoDownloadSetting?> { null }

@Composable
fun AppUpdateHost(checker: UpdateChecker, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val downloadState = remember(checker) { checker.downloadState }
    val observedWork by downloadState.collectAsStateWithLifecycle(initialValue = null)
    var showDialog by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var dismissedDuringCheck by remember { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf(checker.savedUpdate()) }
    var message by remember { mutableStateOf<Int?>(null) }
    var autoDownload by remember { mutableStateOf(checker.autoDownloadEnabled()) }

    val work = observedWork?.takeIf { UPDATE_TAG + update?.sha256 in it.tags }
    val downloading = requesting || work?.state?.isFinished == false
    val received = work?.progress?.getLong(UPDATE_BYTES, 0) ?: 0
    val total = work?.progress?.getLong(UPDATE_TOTAL, -1)?.takeIf { it > 0 } ?: update?.sizeBytes ?: -1
    val ready = update?.let(checker::hasDownloaded) == true && !downloading
    LaunchedEffect(work?.id, work?.state) {
        if (work != null) requesting = false
        if (work?.state == WorkInfo.State.SUCCEEDED && update?.let(checker::hasDownloaded) == true &&
            update?.let(checker::canPrompt) == true) {
            message = null
            showDialog = true
        }
    }

    fun begin(info: AppUpdateInfo) {
        requesting = true
        message = null
        try {
            checker.enqueue(info)
        } catch (_: Exception) {
            requesting = false
            message = R.string.update_download_failed
        }
    }

    fun check(manual: Boolean) {
        if (manual) {
            dismissedDuringCheck = false
            showDialog = true
        }
        if (checking || downloading || installing) {
            return
        }
        if (!manual && !checker.shouldCheckAutomatically()) {
            if (update?.let(checker::canPrompt) == true) showDialog = true
            return
        }
        dismissedDuringCheck = false
        checking = true
        message = null
        scope.launch {
            try {
                val available = checker.checkForUpdate()
                if (available == null) {
                    update = null
                    checker.clearSavedUpdate()
                    if (showDialog) message = R.string.settings_update_latest
                    return@launch
                }
                update = available
                if (!dismissedDuringCheck && (manual || checker.canPrompt(available))) {
                    showDialog = true
                    if (!manual && autoDownload && !checker.hasDownloaded(available)) begin(available)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (showDialog) message = R.string.update_check_failed
            } finally {
                checking = false
            }
        }
    }

    fun close() {
        // UpdateChecker persists a 24-hour snooze for this build only.
        if (checking) dismissedDuringCheck = true
        if (!downloading) update?.let(checker::dismiss)
        showDialog = false
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(1500)
            if (checker.isConfigured) check(manual = false)
        }
    }

    CompositionLocalProvider(
        LocalUpdateVisible provides showDialog,
        LocalCheckForUpdates provides if (checker.isConfigured) ({ check(manual = true) }) else null,
        LocalAutoDownloadSetting provides if (checker.isConfigured) AutoDownloadSetting(autoDownload) {
            autoDownload = it
            checker.setAutoDownload(it)
        } else null
    ) {
        content()
    }

    if (showDialog) {
        val backgroundMessage = when (work?.state) {
            WorkInfo.State.FAILED -> if (work?.outputData?.getString(UPDATE_ERROR) == "invalid")
                R.string.update_invalid_apk else R.string.update_download_failed
            WorkInfo.State.CANCELLED -> R.string.update_download_paused
            else -> null
        }
        PasarDialog(
            onDismissRequest = ::close,
            title = {
                val title = when {
                    update == null -> R.string.settings_check_updates
                    ready && !checking && message == null -> R.string.update_atlas_ready
                    else -> R.string.update_card_title
                }
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    update?.let { ReleaseSummary(it, total, ready) }
                    if (checking || downloading || installing) {
                        val fraction = if (total > 0L) (received.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
                        if (downloading && fraction != null)
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        val label = when {
                            checking -> stringResource(R.string.update_checking)
                            installing || (fraction == 1f && downloading) -> stringResource(R.string.update_verifying)
                            work?.state == WorkInfo.State.ENQUEUED -> stringResource(R.string.update_download_queued)
                            fraction != null -> stringResource(R.string.update_download_progress, (100 * fraction).toInt())
                            else -> stringResource(R.string.update_downloading)
                        }
                        if (downloading && received in 1L until total && !checking) {
                            val context = LocalContext.current
                            val bytes = Formatter.formatShortFileSize(context, received)
                            val size = Formatter.formatShortFileSize(context, total)
                            Text("$label  ·  ⁦$bytes / $size⁩", style = MaterialTheme.typography.bodySmall)
                        } else Text(label, style = MaterialTheme.typography.bodySmall)
                    } else if (ready && message == null) {
                        Text(stringResource(R.string.update_verified), style = MaterialTheme.typography.bodyMedium)
                    }
                    (message ?: backgroundMessage?.takeUnless { checking || downloading || installing })?.let {
                        val error = it == R.string.update_invalid_apk || it == R.string.update_download_failed ||
                            it == R.string.update_check_failed
                        Text(
                            stringResource(it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    val context = LocalContext.current
                    val changes = update?.changelog?.trim() ?: remember {
                        runCatching {
                            context.assets.open("releases/${BuildConfig.VERSION_NAME}.txt")
                                .bufferedReader().use { it.readText().trim() }
                        }.getOrDefault("")
                    }
                    if (changes.isNotBlank() && (!checking || update != null)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(R.string.update_atlas_changes) + "  ·  " +
                                    (update?.latestVersion ?: BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            changes.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                                Text(
                                    line,
                                    modifier = Modifier.fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = .06f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val info = update
                if (!checking && message == R.string.update_check_failed && !ready) {
                    Button(onClick = { check(manual = true) }) { Text(stringResource(R.string.action_retry)) }
                } else if (info != null) {
                    if (downloading) {
                        TextButton(onClick = checker::cancelDownload) {
                            Text(stringResource(R.string.update_pause_download))
                        }
                    } else {
                        Button(enabled = !checking && !installing, onClick = {
                            if (!ready) {
                                begin(info)
                            } else {
                                installing = true
                                message = null
                                scope.launch {
                                    try {
                                        if (checker.install(info)) close()
                                        else message = R.string.update_allow_install
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        message = R.string.update_invalid_apk
                                    } finally {
                                        installing = false
                                    }
                                }
                            }
                        }) {
                            val label = when {
                                ready -> R.string.update_install
                                work?.state == WorkInfo.State.CANCELLED -> R.string.update_resume_download
                                work?.state == WorkInfo.State.FAILED -> R.string.update_retry_download
                                else -> R.string.settings_update_download
                            }
                            Text(stringResource(label))
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = ::close) {
                    val label = when {
                        downloading -> R.string.update_continue_background
                        update != null && !checking && !installing -> R.string.update_atlas_remind
                        else -> R.string.action_close
                    }
                    Text(stringResource(label))
                }
            }
        )
    }
}

@Composable
private fun ReleaseSummary(info: AppUpdateInfo, total: Long, ready: Boolean) {
    val colors = PasarGuardTheme.colors
    val accent = if (ready) colors.statusConnected else MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(accent.copy(alpha = .14f), colors.heroEnd.copy(alpha = .04f))), shape)
            .border(1.dp, accent.copy(alpha = .20f), shape)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(44.dp).background(accent.copy(alpha = .14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (ready) Icons.Rounded.Verified else Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = accent
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.update_atlas_version, info.latestVersion),
                color = colors.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (total > 0) {
                Text(
                    Formatter.formatShortFileSize(LocalContext.current, total),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
