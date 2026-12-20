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
    servers: ServerRepository
) : ViewModel() {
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
    CompositionLocalProvider(
        LocalServiceStatus provides visible, LocalOpenStatus provides onOpenStatus,
        LocalRead provides read, LocalReload provides { ServiceMessaging.refresh.value++ },
        LocalMark provides { list ->
            read = (read + list.map { it.key }).intersect(visible.items.map { it.key }.toSet())
            prefs.edit().putStringSet("seen", read).apply()
        }, content = content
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
                        val action = when (item.action) {
                            "support" -> R.string.support_center
                            "update" -> R.string.settings_check_updates
                            "servers" -> R.string.nav_servers
                            "renew" -> R.string.renew_title
                            else -> null
                        }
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
