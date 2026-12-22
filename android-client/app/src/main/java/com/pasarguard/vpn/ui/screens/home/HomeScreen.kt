package com.pasarguard.vpn.ui.screens.home

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.AppSettings
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.domain.model.SubscriptionInfo
import com.pasarguard.vpn.domain.model.SubscriptionStatus
import com.pasarguard.vpn.domain.model.VpnServer
import com.pasarguard.vpn.domain.model.VpnSessionState
import com.pasarguard.vpn.domain.repository.ServerRepository
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.domain.repository.VpnController
import com.pasarguard.vpn.domain.usecase.SelectBestServerUseCase
import com.pasarguard.vpn.domain.usecase.SyncSubscriptionUseCase
import com.pasarguard.vpn.ui.components.CoachTipBanner
import com.pasarguard.vpn.ui.components.ConnectionDial
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.components.LocalDockClearance
import com.pasarguard.vpn.ui.screens.support.ServiceIncidentBanner
import com.pasarguard.vpn.ui.theme.LocalCalendarSystem
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val subscription: SubscriptionInfo? = null,
    val servers: List<VpnServer> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val session: VpnSessionState = VpnSessionState(),
    val isRefreshing: Boolean = false,
    val snackbarError: String? = null,
    val choosingServer: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val studioApi: com.pasarguard.vpn.data.api.CustomerApi,
    subscriptionRepository: SubscriptionRepository,
    private val serverRepository: ServerRepository,
    private val settingsRepository: SettingsRepository,
    private val vpnController: VpnController,
    private val selectBestServer: SelectBestServerUseCase,
    private val syncSubscription: SyncSubscriptionUseCase
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private var connectionJob: Job? = null
    private val choosingServer = MutableStateFlow(false)
    private val transientError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        subscriptionRepository.observeSubscription(),
        serverRepository.observeServers(),
        settingsRepository.settings,
        vpnController.sessionState,
        isRefreshing,
        transientError,
        choosingServer
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        HomeUiState(
            subscription = values[0] as SubscriptionInfo?,
            servers = values[1] as List<VpnServer>,
            settings = values[2] as AppSettings,
            session = values[3] as VpnSessionState,
            isRefreshing = values[4] as Boolean,
            snackbarError = values[5] as String?,
            choosingServer = values[6] as Boolean
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    init {
        viewModelScope.launch {
            kotlinx.coroutines.delay(1200)
            refreshSubscription()
            val settings = settingsRepository.getSnapshot()
            if (settings.autoTestOnAppOpen) serverRepository.pingAllServers()
        }
        viewModelScope.launch {
            val settings = settingsRepository.getSnapshot()
            if (settings.autoConnect &&
                vpnController.hasVpnPermission() &&
                vpnController.sessionState.value.status == ConnectionStatus.DISCONNECTED
            ) {
                connectNow()
            }
        }
    }

    fun dismissAnnouncement(announceText: String) {
        viewModelScope.launch {
            settingsRepository.setDismissedAnnouncementHash(announceText.hashCode().toString())
        }
    }

    fun dismissCoachTip() {
        viewModelScope.launch {
            settingsRepository.setCoachTipsDismissed(true)
        }
    }

    private var lastRefresh = android.os.SystemClock.elapsedRealtime()

    private val remote = MutableStateFlow(com.pasarguard.vpn.data.api.Studio())
    val studio: StateFlow<com.pasarguard.vpn.data.api.Studio> = remote
    private var nextStudio = 0L

    fun refreshOnReturn() {
        val elapsed = android.os.SystemClock.elapsedRealtime()
        if (elapsed >= nextStudio) {
            nextStudio = elapsed + 60_000
            viewModelScope.launch {
                try {
                    remote.value = studioApi.studio()
                    settingsRepository.suggestPalette(remote.value.palette)
                }
                catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { /* Connectivity and local controls remain available offline. */ }
            }
        }
        if (android.os.SystemClock.elapsedRealtime() - lastRefresh >= 60_000L) refreshSubscription()
    }

    fun refreshSubscription() {
        viewModelScope.launch {
            if (isRefreshing.value) return@launch
            lastRefresh = android.os.SystemClock.elapsedRealtime()
            isRefreshing.value = true
            try {
                transientError.value = if (syncSubscription().isSuccess) null else "SYNC_FAILED"
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                transientError.value = "SYNC_FAILED"
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun toggleConnection() {
        if (connectionJob?.isActive == true) {
            connectionJob?.cancel()
            return
        }
        when (vpnController.sessionState.value.status) {
            ConnectionStatus.CONNECTED, ConnectionStatus.CONNECTING -> viewModelScope.launch { vpnController.disconnect() }
            ConnectionStatus.DISCONNECTING -> Unit
            else -> connectNow()
        }
    }

    fun connectNow() {
        if (connectionJob?.isActive == true) return
        choosingServer.value = true
        connectionJob = viewModelScope.launch {
            try {
                transientError.value = null
                val preferredId = settingsRepository.getSnapshot().selectedServerId
                var (server, isAuto) = selectBestServer(preferredId)
                if (server == null) {
                    syncSubscription()
                    val retry = selectBestServer(preferredId)
                    server = retry.first
                    isAuto = retry.second
                }
                if (server == null) transientError.value = "NO_SERVERS"
                else vpnController.connect(server, isAuto)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                transientError.value = "NO_SERVERS"
            } finally {
                choosingServer.value = false
            }
        }
    }
}

@Composable
fun HomeScreen(
    onOpenServers: () -> Unit,
    onOpenRenewal: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenStatistics: () -> Unit = {},
    toggleVpnTrigger: Long = 0L,
    onConsumeToggleVpn: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshOnReturn() }
    val context = LocalContext.current
    var permissionDenied by remember { androidx.compose.runtime.mutableStateOf(false) }
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        permissionDenied = result.resultCode != Activity.RESULT_OK
        if (!permissionDenied) {
            viewModel.connectNow()
        }
    }

    val handleConnectTap = {
        permissionDenied = false
        val current = state.session.status
        if (state.choosingServer || current == ConnectionStatus.CONNECTED ||
            current == ConnectionStatus.CONNECTING || current == ConnectionStatus.DISCONNECTING) {
            viewModel.toggleConnection()
        } else {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                viewModel.connectNow()
            }
        }
    }

    // Handle 1-tap connect trigger from Home-Screen Widget or Quick Settings Tile
    LaunchedEffect(toggleVpnTrigger) {
        if (toggleVpnTrigger > 0L) {
            onConsumeToggleVpn()
            handleConnectTap()
        }
    }

    val studio by viewModel.studio.collectAsStateWithLifecycle()
    HomeContent(
        state, permissionDenied, handleConnectTap, onOpenServers,
        onOpenRenewal, onOpenDiagnostics, onOpenProfiles, onOpenStatistics,
        viewModel::refreshSubscription, viewModel::dismissAnnouncement, viewModel::dismissCoachTip, studio
    )
}

@Composable
internal fun HomeContent(
    state: HomeUiState,
    permissionDenied: Boolean,
    handleConnectTap: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenRenewal: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenStatistics: () -> Unit,
    onRefresh: () -> Unit,
    onDismissAnnouncement: (String) -> Unit,
    onDismissTip: () -> Unit,
    studio: com.pasarguard.vpn.data.api.Studio
) {
    val colors = PasarGuardTheme.colors
    val scheme = MaterialTheme.colorScheme
    val connectionStatus = if (state.choosingServer) ConnectionStatus.CONNECTING else state.session.status
    val persianDigits = LocalPersianDigits.current
    val calendarSystem = LocalCalendarSystem.current
    val isPersian = state.settings.language == AppLanguage.PERSIAN
    val sub = state.subscription
    val daysLeft = sub?.remainingDays()
    val showRenewWarning = sub != null && (
        sub.status == SubscriptionStatus.EXPIRED ||
            sub.status == SubscriptionStatus.LIMITED ||
            (daysLeft != null && daysLeft <= BrandConfig.expiryWarningDaysThreshold) ||
            (!sub.isUnlimitedTraffic && (sub.remainingTrafficFraction * 100f) <= BrandConfig.lowTrafficWarningPercentThreshold)
        )
    val announceText = sub?.announce?.takeIf {
        it.isNotBlank() && it.hashCode().toString() != state.settings.dismissedAnnouncementHash
    }

    DeepSpaceBackground {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            val isWide = maxWidth >= 720.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = LocalDockClearance.current)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(Spacing.sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Image(painterResource(R.drawable.donino_mark), null, Modifier.size(39.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(BrandConfig.appName, style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    com.pasarguard.vpn.ui.screens.support.InboxBell()
                    IconButton(onClick = onOpenProfiles) {
                        Icon(Icons.Rounded.AccountCircle, stringResource(R.string.profiles_short),
                            tint = scheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        if (state.isRefreshing) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, stringResource(R.string.servers_refresh),
                            tint = scheme.onSurfaceVariant)
                    }
                }
                val problem = when {
                    permissionDenied -> R.string.connection_permission_denied
                    state.snackbarError == "NO_SERVERS" -> R.string.home_no_servers
                    state.snackbarError != null -> R.string.home_refresh_failure
                    else -> null
                }
                if (problem != null) {
                    Text(stringResource(problem), color = colors.statusWarning, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                }

                // Dismissible Panel Announcement Banner
                if (announceText != null) {
                    Spacer(Modifier.height(Spacing.sm))
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                text = announceText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDismissAnnouncement(announceText) }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = colors.textSecondary)
                            }
                        }
                    }
                }

                if (showRenewWarning) {
                    Spacer(Modifier.height(Spacing.sm))
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.statusWarning,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(Spacing.sm))
                                Text(
                                    text = stringResource(when (sub?.status) {
                                        SubscriptionStatus.EXPIRED -> R.string.sub_expired_banner_title
                                        SubscriptionStatus.LIMITED -> R.string.sub_limited_banner_title
                                        else -> R.string.home_renew_banner
                                    }),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = onOpenRenewal) {
                                Text(
                                    text = stringResource(R.string.home_renew_now),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                StudioStrip(studio, isPersian, onOpenServers, onOpenRenewal, onOpenStatistics, onOpenDiagnostics)
                ServiceIncidentBanner("connection", state.session.activeServer
                    ?: state.servers.firstOrNull { it.id == state.settings.selectedServerId })

                if (studio.radar) RouteRadar(state.servers, isPersian, onOpenServers)
                // Adaptive Layout: 2-pane on wide tablets, single column on phones
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            HeroConnectSection(
                                status = connectionStatus, startedAt = state.session.connectedSinceEpochMs,
                                errorMessage = state.session.errorMessage,
                                onOpenDiagnostics = onOpenDiagnostics,
                                onConnectTap = handleConnectTap
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1.2f)
                        ) {
                            HomeDashboardBody(
                    studio = studio,
                                state = state,
                                persianDigits = persianDigits,
                                calendarSystem = calendarSystem,
                                isPersian = isPersian,
                                onOpenServers = onOpenServers,
                                onOpenDiagnostics = onOpenDiagnostics,
                                onOpenRenewal = onOpenRenewal,
                                onOpenStatistics = onOpenStatistics
                            )
                        }
                    }
                } else {
                    HeroConnectSection(
                        status = connectionStatus, startedAt = state.session.connectedSinceEpochMs,
                        errorMessage = state.session.errorMessage,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onConnectTap = handleConnectTap
                    )
                    HomeDashboardBody(
                    studio = studio,
                        state = state,
                        persianDigits = persianDigits,
                        calendarSystem = calendarSystem,
                        isPersian = isPersian,
                        onOpenServers = onOpenServers,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onOpenRenewal = onOpenRenewal,
                        onOpenStatistics = onOpenStatistics
                    )
                }
                // First-run Coach Tip Banner
                if (!state.settings.coachTipsDismissed) {
                    Spacer(Modifier.height(Spacing.sm))
                    CoachTipBanner(
                        title = stringResource(R.string.coach_tip_title),
                        body = stringResource(R.string.coach_tip_body),
                        onDismiss = onDismissTip
                    )
                }

            }
        }
    }
}

@Composable
private fun HeroConnectSection(
    status: ConnectionStatus,
    startedAt: Long?,
    errorMessage: String?,
    onOpenDiagnostics: () -> Unit,
    onConnectTap: () -> Unit
) {
    val statusLabel = when (status) {
        ConnectionStatus.DISCONNECTED -> R.string.status_disconnected
        ConnectionStatus.CONNECTING -> R.string.status_connecting
        ConnectionStatus.CONNECTED -> R.string.status_connected
        ConnectionStatus.DISCONNECTING -> R.string.status_disconnecting
        ConnectionStatus.ERROR -> R.string.status_error
    }
    val actionLabel = when (status) {
        ConnectionStatus.DISCONNECTED -> R.string.connection_connect
        ConnectionStatus.CONNECTING -> R.string.connection_cancel
        ConnectionStatus.CONNECTED -> R.string.connection_disconnect
        ConnectionStatus.DISCONNECTING -> null
        ConnectionStatus.ERROR -> R.string.connection_retry
    }
    val scheme = MaterialTheme.colorScheme
    val tint = when (status) {
        ConnectionStatus.CONNECTED -> PasarGuardTheme.colors.statusConnected
        ConnectionStatus.ERROR -> PasarGuardTheme.colors.statusDanger
        ConnectionStatus.CONNECTING, ConnectionStatus.DISCONNECTING -> PasarGuardTheme.colors.statusWarning
        ConnectionStatus.DISCONNECTED -> scheme.onSurfaceVariant
    }
    Column(
        modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ConnectionDial(status, actionLabel?.let { stringResource(it) }, onConnectTap)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).background(tint, CircleShape))
            Text(stringResource(statusLabel), color = tint, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
            if (status == ConnectionStatus.CONNECTED && startedAt != null) {
                SessionTimer(startedAt)
            }
        }
        if (status == ConnectionStatus.ERROR) {
            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = tint,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Spacing.md))
            }
            TextButton(onClick = onOpenDiagnostics) { Text(stringResource(R.string.support_check_connection)) }
        }
    }
}

@Composable
private fun SessionTimer(startedAt: Long) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var elapsed by remember(startedAt) { mutableLongStateOf((System.currentTimeMillis() - startedAt).coerceAtLeast(0L)) }
    LaunchedEffect(lifecycle, startedAt) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                delay(1_000L - elapsed % 1_000L)
            }
        }
    }
    val time = Formatters.formatDuration(elapsed, LocalPersianDigits.current)
    val session = stringResource(R.string.home_session)
    Text(time, modifier = Modifier.semantics { contentDescription = "$session $time" },
        style = MaterialTheme.typography.titleLarge.copy(
            fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr),
        color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun HomeDashboardBody(
    studio: com.pasarguard.vpn.data.api.Studio,
    state: HomeUiState,
    persianDigits: Boolean,
    calendarSystem: com.pasarguard.vpn.domain.model.CalendarSystem,
    isPersian: Boolean,
    onOpenServers: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenRenewal: () -> Unit,
    onOpenStatistics: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val sub = state.subscription

    val activeServer = state.session.activeServer
        ?: state.servers.firstOrNull { it.id == state.settings.selectedServerId }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        onClick = onOpenServers
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 280.dp || LocalDensity.current.fontScale > 1.25f
            val ping = activeServer?.pingMs?.takeIf { it > 0 }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primary.copy(.12f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (activeServer != null && activeServer.countryCode != "GL" && activeServer.flagEmoji.isNotBlank()) {
                            Text(activeServer.flagEmoji, style = MaterialTheme.typography.headlineSmall)
                        } else Icon(Icons.Rounded.Public, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Column {
                        Text(
                            text = activeServer?.name ?: stringResource(
                                if (state.servers.isEmpty()) R.string.home_select_server else R.string.home_auto_best
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                activeServer != null -> listOfNotNull(
                                    activeServer.protocol.label,
                                    "Xray JSON".takeIf { !activeServer.rawXrayConfigJson.isNullOrBlank() },
                                    state.session.activeEngine.label.takeIf {
                                        state.session.status == ConnectionStatus.CONNECTED &&
                                            it != activeServer.protocol.label
                                    }
                                ).joinToString(" · ")
                                state.servers.isEmpty() -> stringResource(R.string.home_no_servers)
                                else -> stringResource(R.string.home_auto_server_hint)
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = if (activeServer != null) TextDirection.Ltr else TextDirection.Content
                            ),
                            color = colors.textSecondary
                        )
                        if (compact && ping != null) ServerPing(ping, persianDigits)
                    }
                }
                if (!compact && ping != null) ServerPing(ping, persianDigits)
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.padding(start = 8.dp).size(20.dp)
                )
            }
        }
    }

    Spacer(Modifier.height(Spacing.md))

    if (state.session.status == ConnectionStatus.CONNECTED) {
        GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenStatistics,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TelemetryCell(Icons.Rounded.ArrowDownward, stringResource(R.string.home_download),
                    Formatters.formatSpeed(state.session.downloadBytesPerSec, persianDigits),
                    colors.statusConnected, Modifier.weight(1f))
                Spacer(Modifier.size(1.dp, 38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                TelemetryCell(Icons.Rounded.ArrowUpward, stringResource(R.string.home_upload),
                    Formatters.formatSpeed(state.session.uploadBytesPerSec, persianDigits),
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
            SpeedTrace(state.session, colors.statusConnected, MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (sub != null) {
        val remDays = sub.remainingDays()
        val low = !sub.isUnlimitedTraffic && sub.remainingTrafficFraction <= .15f
        val expiring = sub.remainingSeconds()?.let { it <= 3 * 86400L } == true
        if (sub.status == SubscriptionStatus.ACTIVE && (low || expiring)) {
            GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenRenewal) {
                Text(when {
                    low && expiring -> if (isPersian) "حجم و زمان اشتراک رو به پایان است" else "Low data and time remaining"
                    low -> if (isPersian) "۱۵٪ یا کمتر از حجم باقی مانده" else "15% or less data remaining"
                    else -> if (isPersian) "تا پایان اشتراک سه روز یا کمتر مانده" else "Three days or less left"
                }, color = colors.statusWarning)
                Text(stringResource(R.string.home_renew_now), style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(8.dp))
        }
        val timeValue = when {
            sub.status == SubscriptionStatus.ON_HOLD -> stringResource(R.string.home_on_hold)
            sub.status == SubscriptionStatus.EXPIRED -> stringResource(R.string.home_expired)
            remDays == null -> stringResource(R.string.home_unlimited)
            else -> Formatters.toPersianDigitsIfNeeded(
                stringResource(R.string.home_days_unit, remDays), persianDigits
            )
        }
        val expiry = sub.expireEpochSeconds?.let {
            Formatters.formatEpochDate(
                epochSeconds = it,
                locale = if (isPersian) Locale("fa") else Locale.US,
                calendarSystem = calendarSystem,
                persianDigits = persianDigits
            )
        }
        val trafficFraction = sub.remainingTrafficFraction
        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            val color = when {
                trafficFraction < .15f -> colors.statusDanger
                trafficFraction < .30f -> colors.statusWarning
                else -> MaterialTheme.colorScheme.primary
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    QuotaValue(stringResource(R.string.home_traffic_remaining),
                        if (sub.isUnlimitedTraffic) stringResource(R.string.home_unlimited)
                        else "\u2066${Formatters.formatBytes(sub.remainingTrafficBytes ?: 0L, persianDigits)}\u2069",
                        color, if (sub.isUnlimitedTraffic) null else stringResource(
                            R.string.home_usage_total,
                            "\u2066${Formatters.formatBytes(sub.usedTrafficBytes, persianDigits)}\u2069",
                            "\u2066${Formatters.formatBytes(sub.dataLimitBytes ?: 0L, persianDigits)}\u2069"
                        ))
                }
                Column(Modifier.weight(1f)) {
                    QuotaValue(stringResource(R.string.home_days_remaining), timeValue,
                        if (sub.status == SubscriptionStatus.EXPIRED) colors.statusDanger
                        else MaterialTheme.colorScheme.secondary, expiry)
                }
            }
            if (!sub.isUnlimitedTraffic) {
                LinearProgressIndicator(progress = { trafficFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp),
                    color = color, trackColor = color.copy(.13f))
                if (studio.planner) UsagePlanner(sub, persianDigits, onOpenStatistics)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        QuickTool(Icons.Rounded.NetworkCheck, stringResource(R.string.diagnostics_short),
            onOpenDiagnostics, Modifier.weight(1f))
        QuickTool(Icons.Rounded.BarChart, stringResource(R.string.stats_short),
            onOpenStatistics, Modifier.weight(1f))
        QuickTool(Icons.Rounded.Timer, stringResource(R.string.home_renew_now),
            onOpenRenewal, Modifier.weight(1f))
    }
}

@Composable
private fun ServerPing(ping: Int, persianDigits: Boolean) {
    val colors = PasarGuardTheme.colors
    val color = if (ping < 250) colors.statusConnected else colors.statusWarning
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Rounded.SignalCellularAlt, null, tint = color, modifier = Modifier.size(18.dp))
        Text(Formatters.toPersianDigitsIfNeeded("$ping ms", persianDigits), color = color,
            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr))
    }
}

@Composable
private fun QuotaValue(label: String, value: String, color: Color, detail: String?) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = color)
    if (detail != null) {
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun QuickTool(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    TextButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(4.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primary.copy(.10f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.height(5.dp))
            Text(label, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TelemetryCell(icon: ImageVector, label: String, value: String, tint: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.titleMedium.copy(
            fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SpeedTrace(session: VpnSessionState, down: Color, up: Color) {
    val latest by rememberUpdatedState(session)
    val owner = LocalLifecycleOwner.current
    val samples = remember(session.connectedSinceEpochMs, session.activeServer?.id) {
        mutableStateListOf<Pair<Long, Long>>()
    }
    LaunchedEffect(owner, session.connectedSinceEpochMs, session.activeServer?.id) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            samples.clear()
            while (true) {
                if (samples.size >= 32) samples.removeAt(0)
                samples.add(latest.downloadBytesPerSec.coerceAtLeast(0) to latest.uploadBytesPerSec.coerceAtLeast(0))
                kotlinx.coroutines.delay(1000)
            }
        }
    }
    Canvas(Modifier.fillMaxWidth().padding(top=8.dp).height(28.dp)) {
        val peak = samples.maxOfOrNull { maxOf(it.first, it.second) }?.coerceAtLeast(1L) ?: return@Canvas
        val step = size.width / 31f
        val guide = down.copy(.17f)
        for (i in 0..31) drawCircle(guide, 1.dp.toPx(), androidx.compose.ui.geometry.Offset(step*i,size.height*.9f))
        fun trace(color: Color, value: (Pair<Long, Long>) -> Long) {
            val line = Path()
            var y = 0f
            samples.forEachIndexed { index, sample ->
                val x = size.width - step * (samples.lastIndex - index)
                val next = size.height * (.90f - .8f * (value(sample).toFloat() / peak))
                if (index == 0) line.moveTo(x, next)
                else line.cubicTo(x-step*.5f, y, x-step*.5f, next, x, next)
                y = next
            }
            if (samples.isNotEmpty()) drawCircle(color, 2.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width-2.dp.toPx(),y))
            drawPath(line, color.copy(.13f), style=Stroke(5.dp.toPx()))
            drawPath(line, color, style=Stroke(1.7.dp.toPx(),cap=StrokeCap.Round))
        }
        trace(down) { it.first }
        trace(up) { it.second }
    }
}
