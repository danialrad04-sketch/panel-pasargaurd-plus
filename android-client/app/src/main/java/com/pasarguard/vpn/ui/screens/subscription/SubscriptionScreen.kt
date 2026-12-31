package com.pasarguard.vpn.ui.screens.subscription

import com.pasarguard.vpn.ui.components.StatusDial

import com.pasarguard.vpn.ui.components.PasarSheetHandle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import androidx.compose.animation.core.tween
import com.pasarguard.vpn.ui.components.LocalDockClearance
import com.pasarguard.vpn.ui.screens.billing.AuroraPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.SubscriptionInfo
import com.pasarguard.vpn.domain.model.SubscriptionStatus
import com.pasarguard.vpn.domain.model.UsageForecast
import com.pasarguard.vpn.domain.model.UsageForecastCalculator
import com.pasarguard.vpn.domain.model.UsagePoint
import com.pasarguard.vpn.domain.repository.PaymentRepository
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.domain.usecase.SyncSubscriptionUseCase
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.components.UsageHistoryChart
import com.pasarguard.vpn.ui.theme.LocalCalendarSystem
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.ui.updates.LocalCheckForUpdates
import com.pasarguard.vpn.util.Formatters
import com.pasarguard.vpn.util.QrCodeGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class SubscriptionUiState(
    val subscription: SubscriptionInfo? = null,
    val usagePoints: List<UsagePoint> = emptyList(),
    val forecast: UsageForecast = UsageForecast(0L, null, 0L, null, false, null),
    val language: AppLanguage = AppLanguage.PERSIAN,
    val isSyncing: Boolean = false,
    val pendingOrderCount: Int = 0,
)

@HiltViewModel
class SubscriptionViewModel @Inject constructor(
    private val subscriptionRepository: SubscriptionRepository,
    settingsRepository: SettingsRepository,
    paymentRepository: PaymentRepository,
    private val syncSubscription: SyncSubscriptionUseCase
) : ViewModel() {

    private val isSyncing = MutableStateFlow(false)

    private val baseFlow = combine(
        subscriptionRepository.observeSubscription(),
        subscriptionRepository.observeUsageHistory(),
        settingsRepository.settings,
        paymentRepository.observeOrders()
    ) { sub, usage, settings, orders ->
        val pendingCount = orders.count { !it.status.isTerminal }
        Triple(sub to usage, settings.language, pendingCount)
    }

    val uiState: StateFlow<SubscriptionUiState> = combine(
        baseFlow,
        isSyncing
    ) { base, syncing ->
        val (sub, usage) = base.first
        val forecast = UsageForecastCalculator.calculate(sub, usage)
        SubscriptionUiState(
            subscription = sub,
            usagePoints = usage,
            forecast = forecast,
            language = base.second,
            isSyncing = syncing,
            pendingOrderCount = base.third,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionUiState())

    fun syncNow() {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                syncSubscription()
            } finally {
                isSyncing.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    onOpenAccount: () -> Unit,
    onOpenRenewal: () -> Unit,
    onOpenOrders: () -> Unit = {},
    viewModel: SubscriptionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = PasarGuardTheme.colors
    val context = LocalContext.current
    val checkForUpdates = LocalCheckForUpdates.current
    val persianDigits = LocalPersianDigits.current
    val calendarSystem = LocalCalendarSystem.current
    val sub = state.subscription
    val isPersian = state.language == AppLanguage.PERSIAN
    val locale = if (isPersian) Locale("fa") else Locale.US

    var chartRangeDays by remember { mutableIntStateOf(7) }
    var showQrSheet by remember { mutableStateOf(false) }
    val primarySupport = sub?.supportUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }
        ?: BrandConfig.supportTelegramUrl
    val secondarySupport = BrandConfig.supportWhatsappUrl
    var showSupportSheet by remember { mutableStateOf(false) }

    // Live 1-minute countdown ticker for expiry card
    var nowEpochSec by remember { mutableStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    val isExpiredOrLimited = sub != null && (
        sub.status == SubscriptionStatus.EXPIRED ||
            sub.status == SubscriptionStatus.LIMITED ||
            sub.status == SubscriptionStatus.DISABLED
        )

    DeepSpaceBackground {
        PullToRefreshBox(
            isRefreshing = state.isSyncing,
            onRefresh = { viewModel.syncNow() },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = LocalDockClearance.current)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md)
            ) {
                Spacer(Modifier.height(Spacing.sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.sub_title),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onOpenOrders) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                contentDescription = stringResource(R.string.orders_title),
                                tint = colors.heroEnd
                            )
                        }
                        IconButton(onClick = { viewModel.syncNow() }, enabled = !state.isSyncing) {
                            if (state.isSyncing) {
                                StatusDial(colors.heroEnd, Modifier.size(22.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.sub_sync_now),
                                    tint = colors.textPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Spacing.sm))

                // Expired / Limited prominent state banner (works even while VPN is OFF)
                if (isExpiredOrLimited) {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, colors.statusDanger.copy(alpha = 0.7f), RoundedCornerShape(24.dp)),
                        cornerRadius = 24.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = colors.statusDanger,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(
                                        if (sub?.status == SubscriptionStatus.LIMITED) {
                                            R.string.sub_limited_banner_title
                                        } else {
                                            R.string.sub_expired_banner_title
                                        }
                                    ),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.statusDanger
                                )
                                Text(
                                    text = stringResource(R.string.sub_expired_banner_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.md))
                        GradientButton(
                            text = stringResource(R.string.sub_renew_now_cta),
                            onClick = onOpenRenewal,
                            leadingIcon = Icons.Rounded.AutoAwesome,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(Spacing.md))
                }

                AuroraPass(art = com.pasarguard.vpn.ui.screens.billing.PassArt.SUBSCRIPTION) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                sub?.profileTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sub_account),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(.8f)
                            )
                            Text(
                                sub?.username ?: "—",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                        }
                        StatusBadgePill(sub?.status ?: SubscriptionStatus.UNKNOWN)
                    }
                    Spacer(Modifier.height(20.dp))
                    val used = "\u2066${Formatters.formatBytes(sub?.usedTrafficBytes ?: 0L, persianDigits)}\u2069"
                    val traffic = when {
                        sub == null -> "—"
                        sub.isUnlimitedTraffic -> stringResource(R.string.sub_used_unlimited, used)
                        else -> stringResource(
                            R.string.sub_used_of, used,
                            "\u2066${Formatters.formatBytes(sub.dataLimitBytes ?: 0L, persianDigits)}\u2069"
                        )
                    }
                    Text(stringResource(R.string.subscription_usage_label), style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(.8f))
                    Text(traffic, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    if (sub != null && !sub.isUnlimitedTraffic) {
                        val fraction = (1f - sub.remainingTrafficFraction).coerceIn(0f, 1f)
                        val reduce = rememberReduceMotion()
                        val meter = remember(sub.username) { Animatable(if (reduce) fraction else 0f) }
                        LaunchedEffect(meter, fraction, reduce) {
                            if (reduce) meter.snapTo(fraction) else meter.animateTo(fraction, tween(600))
                        }
                        Row(
                            modifier = Modifier.padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Canvas(Modifier.weight(1f).height(42.dp)) {
                                val count = 36
                                val pitch = size.width / count

                                repeat(count) { i ->
                                    val position = if (layoutDirection == LayoutDirection.Rtl) count - i - 1 else i
                                    val segment = Size(pitch * .66f, size.height * (.32f + .68f * (i+1) / count))
                                    val at = Offset(position * pitch, size.height - segment.height)
                                    drawRoundRect(
                                        color = Color.White.copy(.18f), topLeft = at, size = segment,
                                        cornerRadius = CornerRadius(pitch)
                                    )
                                    val fill = (meter.value * count - i).coerceIn(0f, 1f)
                                    if (fill > 0f) drawRoundRect(
                                        color = BrandConfig.cobalt.copy(alpha = fill), topLeft = at, size = segment,
                                        cornerRadius = CornerRadius(pitch)
                                    )
                                }
                            }
                            Text(
                                Formatters.toPersianDigitsIfNeeded("${(fraction * 100).roundToInt()}%", persianDigits),
                                style = MaterialTheme.typography.titleMedium, color = BrandConfig.cobalt
                            )
                        }
                        sub.remainingTrafficBytes?.let { remaining ->
                            Text(stringResource(R.string.notice_remaining, Formatters.formatBytes(remaining, persianDigits)),
                                color = if (fraction >= .9f) BrandConfig.orangeSoft else BrandConfig.cobalt,
                                style = MaterialTheme.typography.titleSmall)
                        }
                    } else Spacer(Modifier.height(12.dp))
                    Text(formatLiveCountdown(sub, nowEpochSec, isPersian, persianDigits),
                        style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    if (sub != null) {
                        Text(
                            stringResource(R.string.sub_last_synced, Formatters.formatRelativeSync(sub.lastSyncedEpochMs, persianDigits)),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(.8f)
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.md))
                if (!isExpiredOrLimited) {
                    GradientButton(
                        text = stringResource(R.string.sub_renew_cta),
                        onClick = onOpenRenewal,
                        leadingIcon = Icons.Rounded.AutoAwesome,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(Spacing.md))
                }
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SubscriptionDetail(
                        Icons.Rounded.CalendarMonth,
                        stringResource(R.string.sub_expiry_label),
                        if (sub == null) "—" else sub.expireEpochSeconds?.let {
                            Formatters.formatEpochDate(it, locale, calendarSystem, persianDigits)
                        } ?: stringResource(R.string.home_unlimited)
                    )
                    SubscriptionDetail(
                        Icons.Rounded.Repeat,
                        stringResource(R.string.sub_reset_label),
                        when (val cycle = sub?.resetStrategy?.trim()?.lowercase()) {
                            null, "" -> "—"
                            "no_reset" -> stringResource(R.string.cycle_none)
                            "day", "daily" -> stringResource(R.string.cycle_day)
                            "week", "weekly" -> stringResource(R.string.cycle_week)
                            "month", "monthly" -> stringResource(R.string.cycle_month)
                            "year", "yearly" -> stringResource(R.string.cycle_year)
                            else -> cycle.replace("_", " ").replaceFirstChar { it.uppercase() }
                        }
                    )
                    SubscriptionDetail(
                        Icons.Rounded.Devices,
                        stringResource(R.string.sub_hwid_label),
                        if (sub == null) "—" else sub.hwidLimit?.let { Formatters.formatNumber(it.toLong(), persianDigits) } ?: "∞"
                    )
                }
                Spacer(Modifier.height(Spacing.md))

                // Usage Insights & Forecast Card
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.sub_usage_chart_title),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = chartRangeDays == 7,
                                onClick = { chartRangeDays = 7 },
                                label = {
                                    Text(
                                        Formatters.toPersianDigitsIfNeeded(
                                            if (isPersian) "۷ روز" else "7d",
                                            persianDigits
                                        )
                                    )
                                }
                            )
                            FilterChip(
                                selected = chartRangeDays == 30,
                                onClick = { chartRangeDays = 30 },
                                label = {
                                    Text(
                                        Formatters.toPersianDigitsIfNeeded(
                                            if (isPersian) "۳۰ روز" else "30d",
                                            persianDigits
                                        )
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(Spacing.sm))

                    val visiblePoints = remember(state.usagePoints, chartRangeDays) {
                        state.usagePoints.takeLast(chartRangeDays)
                    }
                    UsageHistoryChart(
                        points = visiblePoints,
                        emptyText = stringResource(R.string.sub_usage_empty)
                    )

                    Spacer(Modifier.height(Spacing.md))
                    HorizontalDivider(color = colors.glassBorder)
                    Spacer(Modifier.height(Spacing.sm))

                    // Forecast metrics
                    val forecast = state.forecast
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sub_avg_daily),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            Text(
                                text = Formatters.formatBytes(forecast.averageDailyBytes, persianDigits),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sub_peak_day),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            Text(
                                text = if (forecast.peakDayBytes > 0L) {
                                    "${forecast.peakDayLabel.orEmpty()} • ${Formatters.formatBytes(forecast.peakDayBytes, persianDigits)}"
                                } else "—",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (forecast.estimatedDaysRemaining != null) {
                        Spacer(Modifier.height(Spacing.sm))
                        val tint = if (forecast.willRunOutBeforeExpiry) colors.statusWarning else colors.statusConnected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tint.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (forecast.willRunOutBeforeExpiry) Icons.Rounded.WarningAmber else Icons.AutoMirrored.Rounded.TrendingUp,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                text = if (forecast.willRunOutBeforeExpiry) {
                                    stringResource(
                                        R.string.sub_forecast_runout_warning,
                                        Formatters.formatNumber(forecast.estimatedDaysRemaining.toLong(), persianDigits)
                                    )
                                } else {
                                    stringResource(
                                        R.string.sub_forecast_days,
                                        Formatters.formatNumber(forecast.estimatedDaysRemaining.toLong(), persianDigits)
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = tint
                            )
                        }
                    }
                }

                Spacer(Modifier.height(Spacing.md))

                // Subscription Link Tools Card
                if (!sub?.subscriptionUrl.isNullOrBlank()) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                        Text(
                            text = stringResource(R.string.sub_link_tools_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.sub_link_private_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.statusWarning
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Subscription", sub!!.subscriptionUrl))
                                    Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_copy), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, sub!!.subscriptionUrl)
                                    }
                                    context.startActivity(Intent.createChooser(intent, null))
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_share), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showQrSheet = true },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("QR", maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.md))
                }

                // Account Actions & History Card
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    Text(
                        text = stringResource(R.string.sub_account_actions_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        ActionTileButton(
                            icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                            label = if (state.pendingOrderCount > 0) {
                                "${stringResource(R.string.orders_title)} (${Formatters.formatNumber(state.pendingOrderCount.toLong(), persianDigits)})"
                            } else {
                                stringResource(R.string.orders_title)
                            },
                            onClick = onOpenOrders,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    OutlinedButton(
                        onClick = { showSupportSheet = true },
                        enabled = primarySupport.isNotBlank() || secondarySupport.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(R.string.sub_contact_support))
                    }
                }

                checkForUpdates?.let {
                    OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
                if (BuildConfig.BILLING_BASE_URL.isNotBlank()) {
                    OutlinedButton(
                        onClick = onOpenAccount,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.customer_portal)) }
                }

            }
        }
    }

    // Subscription QR Modal Bottom Sheet
    if (showQrSheet && !sub?.subscriptionUrl.isNullOrBlank()) {
        val qrBmp = remember(sub!!.subscriptionUrl) {
            QrCodeGenerator.generateBitmap(sub.subscriptionUrl, 520)
        }
        ModalBottomSheet(dragHandle = { PasarSheetHandle() },onDismissRequest = { showQrSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.sub_qr_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = stringResource(R.string.sub_link_private_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.statusWarning,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.md))
                if (qrBmp != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .padding(14.dp)
                    ) {
                        Image(
                            bitmap = qrBmp,
                            contentDescription = "Subscription QR",
                            modifier = Modifier.size(220.dp)
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.lg))
            }
        }
    }

    // Configured support channels
    if (showSupportSheet) {
        ModalBottomSheet(dragHandle = { PasarSheetHandle() },onDismissRequest = { showSupportSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Text(
                    text = stringResource(R.string.sub_contact_support),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    if (primarySupport.isNotBlank()) {
                        OutlinedButton(
                            onClick = { Formatters.openExternalUrl(context, primarySupport) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(if (primarySupport == BrandConfig.supportTelegramUrl)
                                R.string.settings_telegram else R.string.sub_contact_support))
                        }
                    }
                    if (secondarySupport.isNotBlank()) {
                        OutlinedButton(
                            onClick = { Formatters.openExternalUrl(context, secondarySupport) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.settings_whatsapp))
                        }
                    }
                }
            }
        }
    }
}

private fun formatLiveCountdown(
    sub: SubscriptionInfo?,
    nowEpochSec: Long,
    isPersian: Boolean,
    persianDigits: Boolean
): String {
    if (sub == null) return "—"
    val secs = sub.remainingSeconds(nowEpochSec) ?: return if (isPersian) "زمان نامحدود" else "Never expires"
    if (secs <= 0L) return if (isPersian) "منقضی شده" else "Expired"
    val days = secs / 86_400L
    val hours = (secs % 86_400L) / 3_600L
    val mins = (secs % 3_600L) / 60L
    val raw = if (isPersian) {
        "$days روز و $hours ساعت و $mins دقیقه باقی‌مانده"
    } else {
        "${days}d ${hours}h ${mins}m remaining"
    }
    return Formatters.toPersianDigitsIfNeeded(raw, persianDigits)
}

@Composable
private fun StatusBadgePill(status: SubscriptionStatus) {
    val labelRes = when (status) {
        SubscriptionStatus.ACTIVE -> R.string.sub_status_active
        SubscriptionStatus.ON_HOLD -> R.string.sub_status_on_hold
        SubscriptionStatus.LIMITED -> R.string.sub_status_limited
        SubscriptionStatus.EXPIRED -> R.string.sub_status_expired
        SubscriptionStatus.DISABLED -> R.string.sub_status_disabled
        SubscriptionStatus.UNKNOWN -> R.string.subscription_unknown_status
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White
        )
    }
}

@Composable
private fun SubscriptionDetail(icon: ImageVector, label: String, value: String) {
    val colors = PasarGuardTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.heroEnd, modifier = Modifier.size(20.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary,
            textAlign = TextAlign.End)
    }
}

@Composable
private fun ActionTileButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PasarGuardTheme.colors
    GlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = colors.heroEnd, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
