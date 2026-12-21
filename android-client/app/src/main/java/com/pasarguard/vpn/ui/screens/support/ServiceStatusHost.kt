package com.pasarguard.vpn.ui.screens.support

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import com.pasarguard.vpn.data.repository.ServiceIncident
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pasarguard.vpn.data.repository.NewServerAlerts
import com.pasarguard.vpn.ui.components.PasarDialog
import com.pasarguard.vpn.ui.updates.LocalCheckForUpdates
import com.pasarguard.vpn.ui.updates.LocalUpdateVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pasarguard.vpn.R
import com.pasarguard.vpn.data.repository.ServiceStatus
import com.pasarguard.vpn.data.repository.SupportRepository
import com.pasarguard.vpn.domain.repository.VpnController
import com.pasarguard.vpn.domain.repository.ServerRepository
import com.pasarguard.vpn.domain.model.VpnServer
import java.security.MessageDigest
import java.util.Locale
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.worker.ServiceMessaging
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

@HiltViewModel
class ServiceStatusViewModel @Inject constructor(
    val repository: SupportRepository,
    controller: VpnController,
    settings: com.pasarguard.vpn.domain.repository.SettingsRepository,
    val alerts: NewServerAlerts,
    servers: ServerRepository
) : ViewModel() {
    val added = combine(alerts.pending, servers.observeServers()) { ids, available ->
        available.filter { it.id in ids }
    }.distinctUntilChanged()

    private val preferredEndpoint = combine(
        settings.settings.map { it.selectedServerId }.distinctUntilChanged(),
        servers.observeServers()
    ) { id, available -> available.firstOrNull { it.id == id }?.incidentKey() }.distinctUntilChanged()
    val registration = combine(
        controller.sessionState.map { it.activeServer }.distinctUntilChanged().map { it?.incidentKey() },
        preferredEndpoint,
        repository.accountChanges
    ) { activeServer, selectedServer, accountVersion ->
        (activeServer ?: selectedServer) to accountVersion
    }.distinctUntilChanged()
}

private val LocalServiceStatus = staticCompositionLocalOf { ServiceStatus() }
private val LocalOpenStatus = staticCompositionLocalOf<() -> Unit> { {} }
private val LocalRead = compositionLocalOf { emptySet<String>() }
private val LocalMark = staticCompositionLocalOf<(List<ServiceIncident>) -> Unit> { {} }
private val LocalReload = staticCompositionLocalOf<() -> Unit> { {} }
private val ServiceIncident.key get() = "$id:$revision"

@Composable
fun ServiceStatusHost(
    onOpenStatus: () -> Unit,
    showNotices: Boolean,
    onAction: (String) -> Unit,
    viewModel: ServiceStatusViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val repository = viewModel.repository
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("inbox", 0) }
    var read by remember { mutableStateOf(prefs.getStringSet("seen", null).orEmpty().toSet()) }
    var status by remember { mutableStateOf(ServiceStatus()) }
    var endpoint by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, repository) {
        if (!repository.configured) return@LaunchedEffect
        status = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repository.cachedStatus() }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                ServiceMessaging.refresh.collectLatest {
                    while (true) {
                        status = repository.status()
                        now = System.currentTimeMillis()
                        delay(60_000)
                    }
                }
            }
            launch {
                viewModel.registration.collect { (server, _) ->
                    endpoint = server
                    ServiceMessaging.refreshRegistration(context, server)
                }
            }
        }
    }
    val visible = remember(status, endpoint, now) {
        status.copy(items = status.items.filter {
            (it.server_ids.isEmpty() || endpoint?.let(it.server_ids::contains) == true) &&
                it.start_ms <= now && (it.end_ms == 0L || now < it.end_ms)
        }.distinctBy { it.id })
    }
    fun mark(list: List<ServiceIncident>) {
        val activeKeys = status.items.mapTo(hashSetOf()) { it.key }
        read = (read + list.map { it.key }).intersect(activeKeys)
        prefs.edit().putStringSet("seen", read).apply()
    }
    val additions by viewModel.added.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by viewModel.alerts.recent.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalServiceStatus provides visible, LocalOpenStatus provides onOpenStatus,
        LocalRead provides read, LocalReload provides { ServiceMessaging.refresh.value++ },
        LocalMark provides ::mark, LocalNewServers provides recent, content = content
    )
    val pending = visible.items.filter { !visible.stale && it.status == "investigating" && it.key !in read }
    if (showNotices && !LocalUpdateVisible.current && (pending.isNotEmpty() || additions.isNotEmpty())) {
        LaunchNotices(pending, additions, onAction = onAction, onRead = ::mark,
            onAcknowledgeServers = { viewModel.alerts.dismiss(additions.mapTo(hashSetOf()) { it.id }) })
    }
}

internal val LocalNewServers = compositionLocalOf { emptySet<String>() }

private fun ServiceIncident.actionLabel() = when (action) {
    "support" -> R.string.support_center
    "update" -> R.string.settings_check_updates
    "servers" -> R.string.nav_servers
    "renew" -> R.string.renew_title
    else -> null
}

@Composable
private fun LaunchNotices(
    messages: List<ServiceIncident>,
    additions: List<VpnServer>,
    onAction: (String) -> Unit,
    onRead: (List<ServiceIncident>) -> Unit,
    onAcknowledgeServers: () -> Unit
) {
    val update = LocalCheckForUpdates.current
    val first = messages.firstOrNull()
    val count = messages.size + if (additions.isEmpty()) 0 else 1
    val action = first?.action ?: "servers"
    val label = if (first == null) R.string.notice_show_servers else first.actionLabel()
    fun acknowledge() {
        if (first == null) onAcknowledgeServers() else onRead(listOf(first))
    }
    PasarDialog(
        onDismissRequest = ::acknowledge,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Notifications, null, tint = first?.tint() ?: MaterialTheme.colorScheme.primary)
                Text(first?.title ?: stringResource(R.string.notice_servers, additions.size),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (first != null) {
                    val priority = when (first.priority) {
                        "urgent" -> R.string.inbox_urgent
                        "important" -> R.string.inbox_important
                        else -> R.string.inbox_news
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(containerColor = first.tint().copy(alpha = .14f), contentColor = first.tint()) {
                            Text(stringResource(priority), Modifier.padding(4.dp))
                        }
                        val time = maxOf(first.updated, first.start_ms)
                        if (time > 0) Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(time)), style = MaterialTheme.typography.labelMedium)
                    }
                    Text(first.body, style = MaterialTheme.typography.bodyLarge)
                    if (first.guidance.isNotBlank()) Surface(color = first.tint().copy(alpha = .08f),
                        shape = RoundedCornerShape(16.dp)) {
                        Text(first.guidance, Modifier.fillMaxWidth().padding(14.dp))
                    }
                } else {
                    Text(stringResource(R.string.notice_server_hint))
                    additions.forEach { server ->
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary.copy(.09f)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(server.flagEmoji)
                                Text(server.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text(server.protocol.label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (label != null && (action != "update" || update != null)) Button(onClick = {
                acknowledge()
                if (action == "update") update?.invoke() else onAction(action)
            }) { Text(stringResource(label)) }
        },
        dismissButton = {
            TextButton(onClick = ::acknowledge) {
                Text(if (count > 1) stringResource(R.string.notice_next, count - 1) else stringResource(R.string.notice_seen))
            }
        }
    )
}

@Composable
fun InboxBell() {
    val seen = LocalRead.current
    val count = LocalServiceStatus.current.items.count { it.key !in seen }
    val reduceMotion = rememberReduceMotion()
    IconButton(onClick = LocalOpenStatus.current) {
        BadgedBox(badge = {
            if (count > 0) Badge {
                if (reduceMotion) Text(count.toString())
                else AnimatedContent(count, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                    label = "Unread count") { unread -> Text(unread.toString()) }
            }
        }) {
            Icon(Icons.Rounded.Notifications, stringResource(R.string.inbox_title))
        }
    }
}

@Composable
private fun ServiceIncident.tint() = when {
    status == "resolved" -> com.pasarguard.vpn.ui.theme.PasarGuardTheme.colors.statusConnected
    priority == "urgent" -> MaterialTheme.colorScheme.error
    priority == "important" -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.primary
}

@Composable
fun ServiceIncidentBanner(scope: String, server: VpnServer? = null) {
    val status = LocalServiceStatus.current
    val seen = LocalRead.current
    val incident = status.items.firstOrNull {
        it.status == "investigating" && (it.scope == scope ||
            (scope == "connection" && it.scope == "news" && it.key !in seen))
    } ?: return
    val tint = incident.tint()
    Surface(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(18.dp),
        color = tint.copy(.11f), onClick = LocalOpenStatus.current) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Notifications, null, tint = tint)
            Column(Modifier.weight(1f)) {
                Text(incident.title, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(incident.guidance.ifBlank { incident.body }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (status.stale) Text(statusAge(status), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun ServiceStatusScreen(onBack: () -> Unit, onAction: (String) -> Unit = {}) {
    val status = LocalServiceStatus.current
    val read = LocalRead.current
    val mark = LocalMark.current
    val update = com.pasarguard.vpn.ui.updates.LocalCheckForUpdates.current
    val reload = LocalReload.current
    val unread = status.items.filter { it.key !in read }
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val messages = if (onlyUnread) status.items.filter { it.key !in read || it.key == opened } else status.items
    LaunchedEffect(Unit) { reload() }
    DeepSpaceBackground {
        LazyColumn(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) }
                    Text(stringResource(R.string.inbox_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = reload) { Icon(Icons.Rounded.Refresh, stringResource(R.string.servers_refresh)) }
                }
                if (status.checkedAt > 0L || status.stale) Text(statusAge(status),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    FilterChip(selected = onlyUnread, onClick = { opened = null; onlyUnread = !onlyUnread },
                        label = { Text(stringResource(R.string.inbox_unread, unread.size)) })
                    TextButton(onClick = { mark(unread); onlyUnread = false }, enabled = unread.isNotEmpty()) {
                        Text(stringResource(R.string.inbox_mark))
                    }
                }
            }
            if (messages.isEmpty() && status.checkedAt > 0) item {
                Text(stringResource(R.string.inbox_empty), Modifier.padding(vertical = 24.dp))
            }
            items(messages, key = { it.key }) { item ->
                val expanded = opened == item.key
                val tint = item.tint()
                GlassCard(Modifier.fillMaxWidth().animateContentSize(), onClick = {
                    opened = if (expanded) null else item.key
                    if (!expanded) mark(listOf(item))
                }) {
                    val label = when {
                        item.status == "resolved" -> R.string.support_resolved
                        item.priority == "urgent" -> R.string.inbox_urgent
                        item.priority == "important" -> R.string.inbox_important
                        item.scope == "payment" -> R.string.support_payment
                        item.scope == "update" -> R.string.settings_check_updates
                        item.scope == "news" -> R.string.inbox_news
                        else -> R.string.support_network
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.key !in read) Badge(containerColor = tint)
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = tint)
                        if (item.updated > 0) Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(item.updated)), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(item.title, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                    Text(item.body, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    if (expanded) {
                        if (item.guidance.isNotBlank()) Text(item.guidance, Modifier.padding(top = 12.dp), color = tint)
                        val action = item.actionLabel()
                        if (action != null && item.status != "resolved") Button(
                            modifier = Modifier.padding(top = 12.dp),
                            enabled = item.action != "update" || update != null,
                            onClick = { if (item.action == "update") update?.invoke() else onAction(item.action) }
                        ) { Text(stringResource(action)) }
                    }
                    Text(stringResource(if (expanded) R.string.inbox_less else R.string.inbox_open),
                        Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge, color = tint)
                }
            }
            item {
                OutlinedButton(onClick = { onAction("support") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.support_center))
                }
            }
        }
    }
}

@Composable
private fun statusAge(status: ServiceStatus): String {
    if (status.checkedAt == 0L) return stringResource(R.string.service_unavailable)
    return stringResource(R.string.service_last_check, DateFormat.getDateTimeInstance().format(Date(status.checkedAt)))
}


private fun VpnServer.incidentKey(): String {
    val host = address.trim().trim('[', ']').trimEnd('.').lowercase(Locale.ROOT)
    val endpoint = "$host:$port"
    return MessageDigest.getInstance("SHA-256").digest(endpoint.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
}
