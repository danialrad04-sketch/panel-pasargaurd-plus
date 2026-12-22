package com.pasarguard.vpn.ui.screens.servers

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.automirrored.rounded.Send
import com.pasarguard.vpn.domain.model.CommunitySource
import com.pasarguard.vpn.ui.components.StatusDial
import kotlinx.coroutines.CancellationException

import com.pasarguard.vpn.ui.components.MotionCheck

import com.pasarguard.vpn.ui.components.PasarSheetHandle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Path
import com.pasarguard.vpn.ui.screens.diagnostics.NetworkHeader
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import com.pasarguard.vpn.ui.components.PasarDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppSettings
import com.pasarguard.vpn.domain.model.AutoSelectMode
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.domain.model.PingHistoryPoint
import com.pasarguard.vpn.domain.model.PingProgressState
import com.pasarguard.vpn.domain.model.PingScoring
import com.pasarguard.vpn.domain.model.PingTestMode
import com.pasarguard.vpn.domain.model.ProxyProtocol
import com.pasarguard.vpn.domain.model.ServerSortMode
import com.pasarguard.vpn.domain.model.StabilityTier
import com.pasarguard.vpn.domain.model.VpnServer
import com.pasarguard.vpn.domain.repository.ServerRepository
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.VpnController
import com.pasarguard.vpn.domain.usecase.SelectBestServerUseCase
import com.pasarguard.vpn.domain.usecase.SyncSubscriptionUseCase
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.LocalDockClearance
import com.pasarguard.vpn.ui.components.EmptyStateView
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.components.PingSparklineChart
import com.pasarguard.vpn.ui.components.ShimmerPlaceholder
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.Formatters
import com.pasarguard.vpn.util.QrCodeGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

enum class ServerFilter { ALL, FAVORITES, VLESS, VMESS, TROJAN, SHADOWSOCKS, HYSTERIA2, TUIC, WIREGUARD }

data class ServersUiState(
    val servers: List<VpnServer> = emptyList(),
    val selectedServerId: String? = null,
    val filter: ServerFilter = ServerFilter.ALL,
    val settings: AppSettings = AppSettings(),
    val pingProgress: PingProgressState = PingProgressState(),
    val isRefreshing: Boolean = false
)

data class CommunityImport(
    val loading: CommunitySource? = null,
    val result: Int? = null,
    val failed: Boolean = false
)

@HiltViewModel
class ServersViewModel @Inject constructor(
    val endpointTester: EndpointTester,
    private val serverRepository: ServerRepository,
    private val settingsRepository: SettingsRepository,
    private val vpnController: VpnController,
    private val selectBestServer: SelectBestServerUseCase,
    private val syncSubscription: SyncSubscriptionUseCase
) : ViewModel() {

    private val filter = MutableStateFlow(ServerFilter.ALL)
    private val isRefreshing = MutableStateFlow(false)

    private val _selectedDetailHistory = MutableStateFlow<List<PingHistoryPoint>>(emptyList())
    val selectedDetailHistory: StateFlow<List<PingHistoryPoint>> = _selectedDetailHistory.asStateFlow()

    val uiState: StateFlow<ServersUiState> = combine(
        serverRepository.observeServers(),
        settingsRepository.settings,
        filter,
        serverRepository.pingProgress,
        isRefreshing
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val servers = values[0] as List<VpnServer>
        val settings = values[1] as AppSettings
        val f = values[2] as ServerFilter
        val progress = values[3] as PingProgressState
        val refreshing = values[4] as Boolean

        val filtered = servers.filter { srv ->
            val matchesFilter = when (f) {
                ServerFilter.ALL -> true
                ServerFilter.FAVORITES -> srv.isFavorite
                ServerFilter.VLESS -> srv.protocol == ProxyProtocol.VLESS
                ServerFilter.VMESS -> srv.protocol == ProxyProtocol.VMESS
                ServerFilter.TROJAN -> srv.protocol == ProxyProtocol.TROJAN
                ServerFilter.SHADOWSOCKS -> srv.protocol == ProxyProtocol.SHADOWSOCKS
                ServerFilter.HYSTERIA2 -> srv.protocol == ProxyProtocol.HYSTERIA2
                ServerFilter.TUIC -> srv.protocol == ProxyProtocol.TUIC
                ServerFilter.WIREGUARD -> srv.protocol == ProxyProtocol.WIREGUARD
            }
            val matchesDead = !settings.hideDeadServers || srv.pingMs == null || srv.pingMs > 0
            matchesFilter && matchesDead
        }

        val sorted = when (settings.serverSortMode) {
            ServerSortMode.PING -> filtered.sortedWith(
                compareBy<VpnServer> {
                    when {
                        it.pingMs == null -> 2
                        it.pingMs <= 0 -> 3
                        else -> 1
                    }
                }.thenBy { it.pingMs ?: Int.MAX_VALUE }
            )

            ServerSortMode.STABILITY -> filtered.sortedWith(
                compareByDescending<VpnServer> { it.stabilityScore }
                    .thenBy { if ((it.pingMs ?: -1) > 0) it.pingMs else Int.MAX_VALUE }
            )

            ServerSortMode.NAME -> filtered.sortedBy { it.name.lowercase() }
            ServerSortMode.COUNTRY -> filtered.sortedWith(
                compareBy<VpnServer> { it.countryCode }.thenBy { it.name.lowercase() }
            )
            ServerSortMode.FAVORITES -> filtered.sortedWith(
                compareByDescending<VpnServer> { it.isFavorite }
                    .thenBy { if ((it.pingMs ?: -1) > 0) it.pingMs else Int.MAX_VALUE }
            )
        }

        ServersUiState(
            servers = sorted,
            selectedServerId = settings.selectedServerId,
            filter = f,
            settings = settings,
            pingProgress = progress,
            isRefreshing = refreshing
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServersUiState())

    private val _communityImport = MutableStateFlow(CommunityImport())
    val communityImport = _communityImport.asStateFlow()

    fun importCommunity(source: CommunitySource) {
        if (_communityImport.value.loading != null) return
        _communityImport.value = CommunityImport(loading = source)
        viewModelScope.launch {
            try {
                _communityImport.value = CommunityImport(result = serverRepository.importCommunityRoutes(source))
            } catch (cancelled: CancellationException) {
                _communityImport.value = CommunityImport()
                throw cancelled
            } catch (_: Exception) {
                _communityImport.value = CommunityImport(failed = true)
            }
        }
    }
    fun onFilterChange(newFilter: ServerFilter) { filter.value = newFilter }

    fun setSortMode(mode: ServerSortMode) {
        viewModelScope.launch { settingsRepository.setServerSortMode(mode) }
    }

    fun toggleHideDead(hide: Boolean) {
        viewModelScope.launch { settingsRepository.setHideDeadServers(hide) }
    }

    fun setPingTestMode(mode: PingTestMode) {
        viewModelScope.launch { settingsRepository.setPingTestMode(mode) }
    }

    fun setPingTestUrl(url: String) {
        viewModelScope.launch { settingsRepository.setPingTestUrl(url) }
    }

    fun addCustomPingUrl(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return
        viewModelScope.launch {
            val current = settingsRepository.getSnapshot().customPingUrls
            if (clean !in current) {
                settingsRepository.setCustomPingUrls(current + clean)
            }
            settingsRepository.setPingTestUrl(clean)
        }
    }

    fun removeCustomPingUrl(url: String) {
        viewModelScope.launch {
            val current = settingsRepository.getSnapshot().customPingUrls
            settingsRepository.setCustomPingUrls(current.filterNot { it == url })
        }
    }

    fun setPingSamples(samples: Int) {
        viewModelScope.launch { settingsRepository.setPingSamplesPerServer(samples) }
    }

    fun setPingTimeout(sec: Int) {
        viewModelScope.launch { settingsRepository.setPingTimeoutSec(sec) }
    }

    fun setPingConcurrency(concurrency: Int) {
        viewModelScope.launch { settingsRepository.setPingMaxConcurrency(concurrency) }
    }

    fun setAutoSelectMode(mode: AutoSelectMode) {
        viewModelScope.launch { settingsRepository.setAutoSelectMode(mode) }
    }

    fun setAutoTestBeforeAutoSelect(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoTestBeforeAutoSelect(enabled) }
    }

    fun toggleFavorite(serverId: String) {
        viewModelScope.launch { serverRepository.toggleFavorite(serverId) }
    }

    fun testAllPings() {
        if (uiState.value.pingProgress.isRunning) return
        viewModelScope.launch { serverRepository.pingAllServers() }
    }

    fun cancelPingTest() {
        serverRepository.cancelBatchPing()
    }

    fun testSingleServer(server: VpnServer) {
        viewModelScope.launch {
            serverRepository.pingServer(server)
            loadHistory(server.id)
        }
    }

    fun loadHistory(serverId: String) {
        viewModelScope.launch {
            _selectedDetailHistory.value = serverRepository.observePingHistory(serverId).first()
        }
    }

    fun importManualLinks(raw: String, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val count = serverRepository.importManualLinks(raw)
            onResult(count)
        }
    }

    fun deleteManualServer(serverId: String) {
        viewModelScope.launch { serverRepository.deleteServer(serverId) }
    }

    fun refreshFromPanel() {
        viewModelScope.launch {
            if (isRefreshing.value) return@launch
            isRefreshing.value = true
            try {
                syncSubscription()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep cached routes usable if a settings or storage read fails.
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun selectAutoBest(onDone: () -> Unit) {
        viewModelScope.launch {
            settingsRepository.setSelectedServerId(null)
            if (vpnController.sessionState.value.status == ConnectionStatus.CONNECTED) {
                val (best, _) = selectBestServer(null)
                if (best != null) vpnController.connect(best, true)
            }
            onDone()
        }
    }

    fun selectServer(server: VpnServer, onDone: () -> Unit) {
        viewModelScope.launch {
            settingsRepository.setSelectedServerId(server.id)
            if (vpnController.sessionState.value.status == ConnectionStatus.CONNECTED) {
                vpnController.connect(server, false)
            }
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServersScreen(
    onServerChosen: () -> Unit,
    viewModel: ServersViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = rememberReduceMotion()
    val detailHistory by viewModel.selectedDetailHistory.collectAsStateWithLifecycle()
    val communityImport by viewModel.communityImport.collectAsStateWithLifecycle()
    var community by rememberSaveable { mutableStateOf(false) }
    val newServers = com.pasarguard.vpn.ui.screens.support.LocalNewServers.current
    var onlyNew by rememberSaveable { mutableStateOf(false) }
    val newCount = state.servers.count { it.id in newServers }
    var query by rememberSaveable(community) { mutableStateOf("") }
    var country by rememberSaveable(community) { mutableStateOf("") }
    val candidates = remember(state.servers, community, newServers, onlyNew) {
        val matching = state.servers.filter { it.isCommunityRoute == community }
        if (onlyNew && !community && newCount > 0) matching.filter { it.id in newServers } else matching
    }
    val region = country.takeIf { code -> candidates.any { it.countryCode == code } }.orEmpty()
    val routes = remember(candidates, query, region) {
        val term = query.trim()
        candidates.filter { server ->
            (region.isEmpty() || server.countryCode == region) &&
                listOf(server.name, server.countryCode, server.protocol.label, server.transportLabel, server.address)
                    .any { it.contains(term, ignoreCase = true) }
        }
    }
    var confirmCommunity by remember { mutableStateOf<VpnServer?>(null) }
    val colors = PasarGuardTheme.colors
    val persianDigits = LocalPersianDigits.current
    val context = LocalContext.current

    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPingSettingsSheet by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var inspectedServerId by remember { mutableStateOf<String?>(null) }
    var qrServer by remember { mutableStateOf<VpnServer?>(null) }

    var testing by remember { mutableStateOf<VpnServer?>(null) }
    testing?.let { server ->
        EndpointScreen(server, viewModel.endpointTester, onRestore = { restored ->
            testing = null
            viewModel.selectServer(restored, onServerChosen)
        }) { testing = null }
        return
    }

    val inspectedServer = state.servers.firstOrNull { it.id == inspectedServerId }

    LaunchedEffect(inspectedServerId) {
        inspectedServerId?.let { viewModel.loadHistory(it) }
    }

    DeepSpaceBackground {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { if (!community) viewModel.refreshFromPanel() },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            val scheme = MaterialTheme.colorScheme
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding()
                    .padding(bottom = LocalDockClearance.current).padding(horizontal = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                item(key = "network_header") {
                    NetworkHeader(stringResource(R.string.servers_title)) {
                        IconButton(
                            onClick = { showPingSettingsSheet = true },
                            modifier = Modifier.background(colors.glassSurface, CircleShape)
                        ) {
                            Icon(Icons.Rounded.Tune, stringResource(R.string.ping_settings_title),
                                tint = colors.textPrimary)
                        }
                        IconButton(
                            onClick = { showImportSheet = true },
                            modifier = Modifier.background(scheme.primary, CircleShape)
                        ) {
                            Icon(Icons.Rounded.Add, stringResource(R.string.servers_import_title),
                                tint = scheme.onPrimary)
                        }
                    }
                }
                item(key = "route_source") {
                    RouteSourcePicker(community) { showCommunity ->
                        community = showCommunity
                        viewModel.onFilterChange(ServerFilter.ALL)
                    }
                }
                if (community) {
                    item(key = "community_sources") {
                        CommunitySources(communityImport, viewModel::importCommunity)
                    }
                } else {
                    item(key = "auto_best") {
                        RouteDeckHero(
                            active = state.selectedServerId == null,
                            mode = state.settings.autoSelectMode,
                            onAuto = { viewModel.selectAutoBest(onServerChosen) }
                        )
                    }
                }
                if (candidates.isNotEmpty()) item(key = "atlas") {
                    RouteAtlas(candidates, region, { country = it }, { inspectedServerId = it })
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = query, onValueChange = { query = it.take(100) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp),
                        label = { Text(stringResource(R.string.atlas_search)) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.action_close))
                            }
                        })
                }
                item(key = "route_filters") {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!community && newCount > 0) FilterChip(
                            selected = onlyNew,
                            onClick = { onlyNew = !onlyNew },
                            label = { Text(stringResource(R.string.notice_filter, newCount)) }
                        )
                        FilterChip(
                            selected = state.filter == ServerFilter.FAVORITES,
                            onClick = {
                                viewModel.onFilterChange(
                                    if (state.filter == ServerFilter.FAVORITES) ServerFilter.ALL else ServerFilter.FAVORITES
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(14.dp),
                            label = { Text(stringResource(R.string.servers_filter_favorites)) }
                        )
                        FilterChip(
                            selected = state.filter !in setOf(ServerFilter.ALL, ServerFilter.FAVORITES) ||
                                state.settings.hideDeadServers || state.settings.serverSortMode != ServerSortMode.PING,
                            onClick = { showFilters = true },
                            leadingIcon = { Icon(Icons.Rounded.FilterList, null, Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(14.dp),
                            label = { Text(stringResource(R.string.servers_filters_sheet)) }
                        )
                    }
                }
                // Live Batch Ping Progress Bar ("12/40 tested")
                if (!community && state.pingProgress.isRunning && state.pingProgress.total > 0) {
                    item(key = "batch_progress") {
                        val done = state.pingProgress.completed
                        val total = state.pingProgress.total
                        val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val progress = animateFloatAsState(
                            fraction, tween(if (reducedMotion) 0 else 160), label = "batch ping"
                        )
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = Formatters.toPersianDigitsIfNeeded(
                                        stringResource(R.string.servers_ping_progress, done, total),
                                        persianDigits
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = state.settings.pingTestMode.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.heroEnd
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress.value },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.heroEnd
                            )
                        }
                    }
                }

                item(key = "server_count") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Text(
                            stringResource(R.string.net_results) + " · " +
                                Formatters.formatNumber(routes.size.toLong(), persianDigits),
                            Modifier.weight(1f), color = colors.textSecondary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (!community) TextButton(
                            onClick = {
                                if (state.pingProgress.isRunning) viewModel.cancelPingTest()
                                else viewModel.testAllPings()
                            },
                            modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
                        ) {
                            if (state.pingProgress.isRunning) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(if (state.pingProgress.isRunning) R.string.action_cancel
                                else R.string.servers_test_all))
                        }
                    }
                }
                if (!community && state.isRefreshing && routes.isEmpty()) {
                    items(4) { ShimmerPlaceholder(height = 76.dp) }
                } else if (routes.isEmpty() && candidates.isNotEmpty()) {
                    item { TextButton(onClick = { query = ""; country = "" }) { Text(stringResource(R.string.atlas_reset)) } }
                } else if (routes.isEmpty()) {
                    item(key = "empty") {
                        EmptyStateView(
                            title = stringResource(if (community) R.string.route_free_empty else R.string.servers_empty_title),
                            description = stringResource(if (community) R.string.route_free_empty_hint else R.string.servers_empty_desc),
                            actionLabel = if (community) null else stringResource(R.string.servers_refresh),
                            onAction = if (community) null else viewModel::refreshFromPanel
                        )
                    }
                } else {
                    items(items = routes, key = { it.id }) { server ->
                        ServerListCard(
                            modifier = if (reducedMotion) Modifier else Modifier.animateItem(),
                            server = server,
                            isSelected = state.selectedServerId == server.id,
                            persianDigits = persianDigits,
                            onSelect = { if (server.isCommunityRoute) confirmCommunity = server else viewModel.selectServer(server, onServerChosen) },
                            onInspect = { inspectedServerId = server.id },
                            onToggleFavorite = { viewModel.toggleFavorite(server.id) }
                        )
                    }
                }
            }
        }
    }

    confirmCommunity?.let { server ->
        PasarDialog(
            onDismissRequest = { confirmCommunity = null },
            title = { Text(stringResource(R.string.route_free_title)) },
            text = { Text(stringResource(R.string.route_free_confirm, server.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCommunity = null
                    viewModel.selectServer(server, onServerChosen)
                }) { Text(stringResource(R.string.route_use)) }
            },
            dismissButton = { TextButton(onClick = { confirmCommunity = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    // Quick Ping Settings Bottom Sheet
    if (showPingSettingsSheet) {
        PingSettingsBottomSheet(
            settings = state.settings,
            onDismiss = { showPingSettingsSheet = false },
            onSelectMode = viewModel::setPingTestMode,
            onSelectUrl = viewModel::setPingTestUrl,
            onAddCustomUrl = viewModel::addCustomPingUrl,
            onRemoveCustomUrl = viewModel::removeCustomPingUrl,
            onSamplesChange = viewModel::setPingSamples,
            onTimeoutChange = viewModel::setPingTimeout,
            onConcurrencyChange = viewModel::setPingConcurrency,
            onAutoSelectModeChange = viewModel::setAutoSelectMode,
            onAutoTestBeforeSelectChange = viewModel::setAutoTestBeforeAutoSelect
        )
    }

    // Manual Import Bottom Sheet
    if (showImportSheet) {
        ManualImportBottomSheet(
            onDismiss = { showImportSheet = false },
            onImportText = { raw ->
                viewModel.importManualLinks(raw) { imported ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.servers_import_result, imported),
                        Toast.LENGTH_SHORT
                    ).show()
                    if (imported > 0) showImportSheet = false
                }
            }
        )
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }, dragHandle = { PasarSheetHandle() }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Text(stringResource(R.string.servers_filters_sheet), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Spacing.md))
                Text(stringResource(R.string.net_protocol), color = colors.textSecondary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    val chips = listOf(
                        ServerFilter.ALL to stringResource(R.string.servers_filter_all),
                        ServerFilter.FAVORITES to stringResource(R.string.servers_filter_favorites),
                        ServerFilter.VLESS to "VLESS",
                        ServerFilter.VMESS to "VMess",
                        ServerFilter.TROJAN to "Trojan",
                        ServerFilter.SHADOWSOCKS to "Shadowsocks",
                        ServerFilter.HYSTERIA2 to "Hysteria2",
                        ServerFilter.TUIC to "TUIC",
                        ServerFilter.WIREGUARD to "WireGuard"
                    )
                    chips.forEach { (f, label) ->
                        FilterChip(
                            selected = state.filter == f,
                            onClick = { viewModel.onFilterChange(f) },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.sm))
                Text(stringResource(R.string.net_order), color = colors.textSecondary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    listOf(
                        ServerSortMode.PING to R.string.servers_sort_ping,
                        ServerSortMode.STABILITY to R.string.servers_sort_stability,
                        ServerSortMode.FAVORITES to R.string.servers_filter_favorites,
                        ServerSortMode.COUNTRY to R.string.servers_sort_country,
                        ServerSortMode.NAME to R.string.servers_sort_name
                    ).forEach { (mode, resId) ->
                        FilterChip(
                            selected = state.settings.serverSortMode == mode,
                            onClick = { viewModel.setSortMode(mode) },
                            label = { Text(stringResource(resId)) }
                        )
                    }
                    FilterChip(
                        selected = state.settings.hideDeadServers,
                        onClick = { viewModel.toggleHideDead(!state.settings.hideDeadServers) },
                        label = { Text(stringResource(R.string.servers_hide_dead)) }
                    )
                }

                Spacer(Modifier.height(Spacing.xs))

                TextButton(onClick = { showFilters = false }) { Text(stringResource(R.string.action_close)) }
                Spacer(Modifier.height(Spacing.md))
            }
        }
    }

    // Server Detail Bottom Sheet (Sparkline + Quality Metrics + Actions)
    if (inspectedServer != null) {
        ServerDetailBottomSheet(
            server = inspectedServer,
            history = detailHistory,
            persianDigits = persianDigits,
            onDismiss = { inspectedServerId = null },
            onConnect = {
                inspectedServerId = null
                if (inspectedServer.isCommunityRoute) confirmCommunity = inspectedServer
                else viewModel.selectServer(inspectedServer, onServerChosen)
            },
            onTestAgain = { viewModel.testSingleServer(inspectedServer) },
            onToggleFavorite = { viewModel.toggleFavorite(inspectedServer.id) },
            onCopyLink = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("server", inspectedServer.rawUri))
                Toast.makeText(context, R.string.action_copied, Toast.LENGTH_SHORT).show()
            },
            onShowQr = { qrServer = inspectedServer },
            onEndpoints = {
                inspectedServerId = null
                testing = inspectedServer
            },
            onDelete = if (inspectedServer.groupName == "Manual" || inspectedServer.isCommunityRoute) {
                {
                    viewModel.deleteManualServer(inspectedServer.id)
                    inspectedServerId = null
                }
            } else null
        )
    }

    // Offline QR Code Dialog
    if (qrServer != null) {
        val qrBitmap = remember(qrServer?.rawUri) {
            QrCodeGenerator.generateBitmap(qrServer?.rawUri.orEmpty(), 600)
        }
        PasarDialog(
            onDismissRequest = { qrServer = null },
            title = { Text(qrServer?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .size(240.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    } else {
                        Text(stringResource(R.string.servers_qr_unavailable))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { qrServer = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun RouteSourcePicker(community: Boolean, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().background(scheme.surfaceVariant.copy(alpha = .58f), shape)
            .padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (free in listOf(false, true)) {
            val current = free == community
            val ink by animateColorAsState(
                if (current) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                tween(if (rememberReduceMotion()) 0 else 200), label = "Route tab text"
            )
            val tabColor by animateColorAsState(
                if (current) scheme.secondaryContainer else Color.Transparent,
                tween(if (rememberReduceMotion()) 0 else 200), label = "Route tab"
            )
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(tabColor)
                    .selectable(current, role = Role.Tab, onClick = { onChange(free) })
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (free) Icons.Rounded.Public else Icons.Rounded.Router, null,
                    Modifier.size(19.dp), tint = ink)
                Text(stringResource(if (free) R.string.route_free_title else R.string.route_personal),
                    style = MaterialTheme.typography.labelLarge, color = ink)
            }
        }
    }
}

@Composable
private fun RouteDeckHero(active: Boolean, mode: AutoSelectMode, onAuto: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    GlassCard(Modifier.fillMaxWidth().semantics { selected = active }, contentPadding = PaddingValues(0.dp),
        onClick = onAuto) {
        Row(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(
                scheme.primary.copy(alpha = .14f), scheme.secondary.copy(alpha = .055f)
            ))).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RouteArtwork(scheme.primary, scheme.tertiary, active, Modifier.size(79.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.net_auto), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                Text(stringResource(when (mode) {
                    AutoSelectMode.SMART -> R.string.auto_mode_smart
                    AutoSelectMode.LOWEST_PING -> R.string.auto_mode_lowest_ping
                    AutoSelectMode.MOST_STABLE -> R.string.auto_mode_most_stable
                    AutoSelectMode.ROUND_ROBIN_TOP_N -> R.string.auto_mode_round_robin
                }), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (active) Text(stringResource(R.string.net_selected), style = MaterialTheme.typography.labelLarge,
                    color = colors.statusConnected)
            }
            MotionCheck(active, colors.statusConnected, Modifier.size(25.dp))
        }
    }
}

@Composable
private fun RouteArtwork(tint: Color, accent: Color, active: Boolean, modifier: Modifier) {
    val reduced = rememberReduceMotion()
    val reveal = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f, tween(460))
    }
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val base = listOf(Offset(.12f, .65f), Offset(.32f, .65f), Offset(.55f, .40f), Offset(.86f, .40f))
        val centerLine = base.map { Offset(it.x * width, it.y * height) }
        drawRoundRect(tint.copy(alpha = .09f), cornerRadius = CornerRadius(14.dp.toPx()))
        for (offsetY in listOf(-.24f, 0f, .24f)) {
            val points = centerLine.map { it + Offset(0f, offsetY * height) }
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            val primary = offsetY == 0f
            val tone = if (primary && active) accent else tint
            drawPath(path, tone.copy(alpha = if (primary) .78f else .27f),
                style = Stroke(if (primary) 2.6.dp.toPx() else 1.4.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(tone.copy(alpha = .6f), 2.dp.toPx(), points.first())
            drawCircle(tone.copy(alpha = .6f), 2.dp.toPx(), points.last())
            if (primary) {
                val point = points[1] + (points[2] - points[1]) * reveal.value
                drawCircle(tone.copy(alpha = .18f), 7.dp.toPx(), point)
                drawCircle(tone, 3.5.dp.toPx(), point)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommunitySources(state: CommunityImport, onImport: (CommunitySource) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RouteArtwork(scheme.tertiary, scheme.primary, true, Modifier.size(62.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.route_free_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.route_free_summary), color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (source in CommunitySource.entries) {
                OutlinedButton(onClick = { onImport(source) }, enabled = state.loading == null) {
                    Icon(if (source == CommunitySource.GITHUB) Icons.Rounded.CloudDownload else Icons.AutoMirrored.Rounded.Send,
                        null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (source == CommunitySource.GITHUB) R.string.route_github else R.string.route_telegram))
                }
            }
        }
        val colors = PasarGuardTheme.colors
        val count = state.result
        when {
            state.loading != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDial(scheme.tertiary, Modifier.size(35.dp))
                Text(stringResource(R.string.route_loading), color = scheme.onSurfaceVariant)
            }
            state.failed || count == 0 -> Text(
                stringResource(if (state.failed) R.string.route_fetch_error else R.string.route_no_configs),
                color = scheme.error, style = MaterialTheme.typography.bodySmall)
            count != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                MotionCheck(true, colors.statusConnected, Modifier.size(24.dp), showOutline = false)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.route_imported,
                    Formatters.formatNumber(count.toLong(), LocalPersianDigits.current)), color = colors.statusConnected)
            }
            else -> Unit
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerListCard(
    modifier: Modifier,
    server: VpnServer,
    isSelected: Boolean,
    persianDigits: Boolean,
    onSelect: () -> Unit,
    onInspect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val timing = if (rememberReduceMotion()) 0 else 270
    val targetColor = when (server.stabilityTier) {
        StabilityTier.EXCELLENT -> colors.statusConnected
        StabilityTier.GOOD -> colors.heroEnd
        StabilityTier.POOR -> colors.statusWarning
        StabilityTier.DEAD -> colors.statusDanger
        StabilityTier.UNTESTED -> colors.textMuted
    }

    val scheme = MaterialTheme.colorScheme
    val level = when (server.stabilityTier) {
        StabilityTier.EXCELLENT -> 4
        StabilityTier.GOOD -> 3
        StabilityTier.POOR -> 1
        StabilityTier.DEAD, StabilityTier.UNTESTED -> 0
    }
    val tierColor by animateColorAsState(targetColor, tween(timing), label = "ping tier")
    val signal = animateFloatAsState(level.toFloat(), tween(timing), label = "signal")
    val stability = animateFloatAsState(
        server.stabilityScore.coerceIn(0, 100) / 100f, tween(timing), label = "stability"
    )
    val selection = animateFloatAsState(if (isSelected) 1f else 0f, tween(timing), label = "route focus")
    val favorite = animateFloatAsState(if (server.isFavorite) 1f else 0f, tween(timing), label = "star")
    val shape = RoundedCornerShape(23.dp)
    val outline by animateColorAsState(
        if (isSelected) scheme.primary else scheme.primary.copy(0f), tween(timing), label = "selected edge"
    )
    GlassCard(
        modifier = modifier.fillMaxWidth().semantics { selected = isSelected }
            .border(1.dp, Brush.linearGradient(listOf(outline, outline.copy(alpha = outline.alpha * .25f), outline)), shape),
        cornerRadius = 23.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onSelect
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).graphicsLayer {
                    scaleX = 1f + .06f * selection.value
                    scaleY = scaleX
                }.background(Brush.radialGradient(listOf(scheme.secondary.copy(.17f), tierColor.copy(.04f))), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.matchParentSize().padding(1.dp)) {
                    drawCircle(tierColor.copy(.18f), style = Stroke(1.5.dp.toPx()))
                    if (stability.value > 0f) {
                        drawArc(
                            Brush.sweepGradient(listOf(tierColor, tierColor.copy(.55f), tierColor)),
                            -90f, 360f * stability.value, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                if (server.countryCode == "GL" || server.flagEmoji.isBlank()) {
                    Icon(Icons.Rounded.Public, null, tint = tierColor, modifier = Modifier.size(22.dp))
                } else {
                    Text(server.flagEmoji, style = MaterialTheme.typography.titleLarge)
                }
                MotionCheck(isSelected, scheme.primary, Modifier.align(Alignment.BottomEnd).size(19.dp)
                    .then(if (isSelected) Modifier.background(scheme.surface, CircleShape) else Modifier),
                    showOutline = false, description = if (isSelected) stringResource(R.string.net_selected) else null)
            }
            Column(Modifier.weight(1f)) {
                if (server.id in com.pasarguard.vpn.ui.screens.support.LocalNewServers.current) {
                    Text(stringResource(R.string.notice_new), color = colors.statusConnected,
                        style = MaterialTheme.typography.labelMedium)
                }
                Text(server.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${server.protocol.label}  ·  ${server.transportLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 9.dp), color = colors.glassBorderTop.copy(alpha = .55f))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(21.dp, 13.dp)) {
                        val step = size.width / 4
                        repeat(4) { i ->
                            val h = (i + 1) * size.height / 4
                            drawRoundRect(
                                tierColor.copy(alpha = .22f + .78f * (signal.value - i).coerceIn(0f, 1f)),
                                topLeft = Offset(step * i, size.height - h), size = Size(step * .68f, h),
                                cornerRadius = CornerRadius(step * .25f)
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            server.pingMs == null -> stringResource(R.string.server_latency_unknown)
                            server.pingMs <= 0 -> stringResource(R.string.servers_ping_timeout)
                            else -> Formatters.toPersianDigitsIfNeeded(
                                stringResource(R.string.servers_ping_ms, server.pingMs), persianDigits)
                        },
                        style = MaterialTheme.typography.labelLarge, color = tierColor
                    )
                }
                val meta = if (server.isCommunityRoute) {
                    stringResource(if (server.groupName == CommunitySource.TELEGRAM.name) R.string.route_telegram else R.string.route_github)
                } else if (server.stabilityScore > 0) {
                    stringResource(R.string.ping_metric_stability) + " " +
                        Formatters.toPersianDigitsIfNeeded("${server.stabilityScore}%", persianDigits)
                } else null
                if (meta != null) Text(meta, style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.semantics { selected = server.isFavorite }) {
                Icon(
                    if (server.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    stringResource(R.string.servers_filter_favorites),
                    tint = if (server.isFavorite) colors.statusWarning else colors.textMuted,
                    modifier = Modifier.graphicsLayer {
                        val pulse = 4f * favorite.value * (1f - favorite.value)
                        scaleX = 1f + .23f * pulse
                        scaleY = scaleX
                        rotationZ = 16f * pulse
                    }
                )
            }
            IconButton(onClick = onInspect) {
                Icon(Icons.Rounded.Info, stringResource(R.string.server_detail_title), tint = colors.textSecondary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ServerDetailBottomSheet(
    server: VpnServer,
    history: List<PingHistoryPoint>,
    persianDigits: Boolean,
    onDismiss: () -> Unit,
    onConnect: () -> Unit,
    onTestAgain: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEndpoints: () -> Unit,
    onCopyLink: () -> Unit,
    onShowQr: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val colors = PasarGuardTheme.colors
    ModalBottomSheet(dragHandle = { PasarSheetHandle() },
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundCanvas,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(Modifier.size(46.dp).background(colors.heroEnd.copy(alpha = .12f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (server.countryCode == "GL" || server.flagEmoji.isBlank()) {
                            Icon(Icons.Rounded.Public, null, tint = colors.heroEnd, modifier = Modifier.size(23.dp))
                        } else {
                            Text(server.flagEmoji, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    Column {
                        Text(
                            text = server.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${server.protocol.label} • ${server.transportLabel} • ${server.securityLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.heroEnd
                        )
                    }
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (server.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = null,
                        tint = if (server.isFavorite) colors.statusWarning else colors.textMuted
                    )
                }
            }

            // Metrics Grid: Avg, Min/Max, Jitter, Loss, Stability
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DetailMetric(
                        label = stringResource(R.string.ping_metric_avg),
                        value = server.pingMs?.takeIf { it > 0 }?.let {
                            Formatters.toPersianDigitsIfNeeded("$it ms", persianDigits)
                        } ?: "—"
                    )
                    DetailMetric(
                        label = stringResource(R.string.ping_metric_jitter),
                        value = Formatters.toPersianDigitsIfNeeded("${server.jitterMs} ms", persianDigits)
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                Row(Modifier.fillMaxWidth()) {
                    DetailMetric(
                        label = stringResource(R.string.ping_metric_loss),
                        value = Formatters.toPersianDigitsIfNeeded("${server.packetLossPct}%", persianDigits)
                    )
                    DetailMetric(
                        label = stringResource(R.string.ping_metric_stability),
                        value = Formatters.toPersianDigitsIfNeeded("${server.stabilityScore}%", persianDigits)
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                HorizontalDivider(color = colors.glassBorderTop)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = "${server.address}:${server.port}  •  ${server.groupName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }

            // 10-Point Latency Sparkline
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Text(
                    text = stringResource(R.string.server_detail_history),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                PingSparklineChart(
                    history = history,
                    emptyText = stringResource(R.string.server_detail_no_history)
                )
            }

            // Action Buttons
            GradientButton(
                text = stringResource(R.string.action_connect),
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                if (server.supportsMasque()) {
                    OutlinedButton(onClick = onEndpoints) {
                        Icon(Icons.Rounded.Router, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.endpoint_title))
                    }
                }
                OutlinedButton(onClick = onTestAgain, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.server_detail_test_again))
                }
                OutlinedButton(onClick = onCopyLink, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_copy))
                }
                OutlinedButton(onClick = onShowQr, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("QR")
                }
                if (onDelete != null) {
                    OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(14.dp)) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = colors.statusDanger,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_delete), color = colors.statusDanger)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DetailMetric(label: String, value: String) {
    val colors = PasarGuardTheme.colors
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PingSettingsBottomSheet(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSelectMode: (PingTestMode) -> Unit,
    onSelectUrl: (String) -> Unit,
    onAddCustomUrl: (String) -> Unit,
    onRemoveCustomUrl: (String) -> Unit,
    onSamplesChange: (Int) -> Unit,
    onTimeoutChange: (Int) -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onAutoSelectModeChange: (AutoSelectMode) -> Unit,
    onAutoTestBeforeSelectChange: (Boolean) -> Unit
) {
    val colors = PasarGuardTheme.colors
    val persianDigits = LocalPersianDigits.current
    var customUrlInput by remember { mutableStateOf("") }

    ModalBottomSheet(dragHandle = { PasarSheetHandle() },
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundCanvas,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                text = stringResource(R.string.ping_settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )

            // Test Mode
            Text(stringResource(R.string.ping_mode_label), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(
                    PingTestMode.THROUGH_CORE to R.string.ping_mode_core,
                    PingTestMode.TCP to R.string.ping_mode_tcp,
                    PingTestMode.MULTI_URL to R.string.ping_mode_multi
                ).forEach { (mode, resId) ->
                    FilterChip(
                        selected = settings.pingTestMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(stringResource(resId)) }
                    )
                }
            }

            // Built-in + Custom Test URLs
            Text(stringResource(R.string.ping_url_label), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            val allUrls = PingScoring.DEFAULT_TEST_URLS + settings.customPingUrls
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                allUrls.forEach { url ->
                    val shortLabel = url.removePrefix("https://").removePrefix("http://").substringBefore("/")
                    val isCustom = url in settings.customPingUrls
                    FilterChip(
                        selected = settings.pingTestUrl == url,
                        onClick = { onSelectUrl(url) },
                        label = { Text(shortLabel, maxLines = 1) },
                        trailingIcon = if (isCustom) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onRemoveCustomUrl(url) }
                                )
                            }
                        } else null
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                OutlinedTextField(
                    value = customUrlInput,
                    onValueChange = { customUrlInput = it },
                    placeholder = { Text("https://example.com/generate_204") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        onAddCustomUrl(customUrlInput)
                        customUrlInput = ""
                    },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.action_add))
                }
            }

            // Sliders: Samples, Timeout, Concurrency
            Text(
                text = Formatters.toPersianDigitsIfNeeded(
                    stringResource(R.string.ping_samples_label, settings.pingSamplesPerServer),
                    persianDigits
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
            )
            Slider(
                value = settings.pingSamplesPerServer.toFloat(),
                onValueChange = { onSamplesChange(it.roundToInt()) },
                valueRange = 1f..5f,
                steps = 3
            )

            Text(
                text = Formatters.toPersianDigitsIfNeeded(
                    stringResource(R.string.ping_timeout_label, settings.pingTimeoutSec),
                    persianDigits
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
            )
            Slider(
                value = settings.pingTimeoutSec.toFloat(),
                onValueChange = { onTimeoutChange(it.roundToInt()) },
                valueRange = 2f..10f,
                steps = 7
            )

            Text(
                text = Formatters.toPersianDigitsIfNeeded(
                    stringResource(R.string.ping_concurrency_label, settings.pingMaxConcurrency),
                    persianDigits
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
            )
            Slider(
                value = settings.pingMaxConcurrency.toFloat(),
                onValueChange = { onConcurrencyChange(it.roundToInt()) },
                valueRange = 1f..10f,
                steps = 8
            )

            // Auto-Select Mode
            Text(stringResource(R.string.auto_select_mode_label), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(
                    AutoSelectMode.SMART to R.string.auto_mode_smart,
                    AutoSelectMode.LOWEST_PING to R.string.auto_mode_lowest_ping,
                    AutoSelectMode.MOST_STABLE to R.string.auto_mode_most_stable,
                    AutoSelectMode.ROUND_ROBIN_TOP_N to R.string.auto_mode_round_robin
                ).forEach { (mode, resId) ->
                    FilterChip(
                        selected = settings.autoSelectMode == mode,
                        onClick = { onAutoSelectModeChange(mode) },
                        label = { Text(stringResource(resId)) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.ping_auto_test_before_select),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = settings.autoTestBeforeAutoSelect,
                    onCheckedChange = onAutoTestBeforeSelectChange
                )
            }
            Spacer(Modifier.height(Spacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualImportBottomSheet(
    onDismiss: () -> Unit,
    onImportText: (String) -> Unit
) {
    val colors = PasarGuardTheme.colors
    val context = LocalContext.current
    var rawText by remember { mutableStateOf("") }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                if (content.isNotBlank()) onImportText(content)
            }
        }
    }

    ModalBottomSheet(dragHandle = { PasarSheetHandle() },
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundCanvas,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                text = stringResource(R.string.servers_import_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                placeholder = { Text("vless://... / vmess://... / trojan://... / ss://...") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) rawText = clip
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_paste))
                }
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.servers_import_file))
                }
            }
            GradientButton(
                text = stringResource(R.string.servers_import_action),
                enabled = rawText.isNotBlank(),
                onClick = { onImportText(rawText) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
