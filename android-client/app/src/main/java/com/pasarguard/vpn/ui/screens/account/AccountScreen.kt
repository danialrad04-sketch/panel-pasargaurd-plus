package com.pasarguard.vpn.ui.screens.account

import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.ui.components.AtlasPlate
import com.pasarguard.vpn.ui.components.Plate
import com.pasarguard.vpn.ui.screens.billing.crystalReveal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import com.pasarguard.vpn.ui.components.PasarDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.screens.billing.AuroraPass
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.data.api.CustomerApi
import com.pasarguard.vpn.data.api.CustomerRequestException
import com.pasarguard.vpn.data.api.CancelQuote
import com.pasarguard.vpn.data.api.CustomerWallet
import com.pasarguard.vpn.data.api.OrderDto
import com.pasarguard.vpn.domain.usecase.ValidateAndLoginUseCase
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.updates.LocalAutoDownloadSetting
import com.pasarguard.vpn.ui.updates.LocalCheckForUpdates
import com.pasarguard.vpn.util.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@HiltViewModel
class AccountViewModel @Inject constructor(
    internal val api: CustomerApi,
    private val validate: ValidateAndLoginUseCase
) : ViewModel() {
    var email by mutableStateOf<String?>(null)
        private set
    var wallet by mutableStateOf<CustomerWallet?>(null)
        private set
    var orders by mutableStateOf(emptyList<OrderDto>())
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<Int?>(null)
        private set
    var needsCode by mutableStateOf(false)
        private set

    fun reload() = run { if (api.signedIn) load() }
    fun send(email: String) = run {
        api.sendCode(email)
        needsCode = true
        notice = R.string.account_code_sent
    }
    fun authenticate(email: String, password: String, code: String?, onSuccess: () -> Unit) = run {
        api.login(email, password, code)
        needsCode = false
        onSuccess()
        load()
    }
    fun logout() = run {
        try { api.logout() } finally { clear() }
    }
    fun connect(id: String, done: () -> Unit) = run {
        validate(api.subscription(id), requireServers = true).getOrThrow()
        done()
    }
    suspend fun preview(id: String) = api.cancelPreview(id)

    suspend fun cancel(id: String, quote: String) {
        api.cancel(id, quote)
        reload()
    }

    private suspend fun load() {
        email = api.email()
        wallet = api.wallet()
        orders = api.orders()
    }

    private fun clear() {
        email = null
        orders = emptyList()
        wallet = null
    }

    private fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = null
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!api.signedIn) clear()
                notice = when {
                    error !is CustomerRequestException -> R.string.account_error
                    error.code == "INVALID_VERIFICATION_CODE" -> R.string.account_bad_code
                    error.status == 401 -> R.string.account_bad_login
                    error.status == 429 -> R.string.account_try_later
                    error.code == "CUSTOMER_EMAIL_UNAVAILABLE" -> R.string.account_email_unavailable
                    else -> R.string.account_error
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun AccountScreen(
    onBack: () -> Unit, onPlans: () -> Unit, onSettings: () -> Unit, onOrder: (String) -> Unit,
    onConnect: () -> Unit, onSupport: () -> Unit = {}, onServiceStatus: () -> Unit = {},
    viewModel: AccountViewModel = hiltViewModel()
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var cancelId by remember { mutableStateOf<String?>(null) }
    val update = LocalCheckForUpdates.current
    val autoDownload = LocalAutoDownloadSetting.current
    val persian = LocalPersianDigits.current
    val isPersian = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(Unit) { viewModel.reload() }
    DeepSpaceBackground {
        LazyColumn(
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 680.dp).fillMaxSize()
                .systemBarsPadding().imePadding().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                    Text(stringResource(R.string.customer_portal), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.nav_settings))
                    }
                }
            }
            if (viewModel.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            viewModel.notice?.let { message -> item { Text(stringResource(message), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            if (viewModel.email == null) {
                item {
                    AtlasPlate(Plate.ID)
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(if (viewModel.needsCode) R.string.account_verify else R.string.account_login),
                                style = MaterialTheme.typography.headlineMedium
                            )
                            OutlinedTextField(email, { email = it }, label = { Text("Gmail") }, singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Email, null) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                            if (viewModel.needsCode) {
                                OutlinedTextField(code, { code = it.mapNotNull { digit -> digit.digitToIntOrNull() }.take(6).joinToString("") },
                                    label = { Text(stringResource(R.string.account_code)) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            }
                            OutlinedTextField(password, { password = it }, label = { Text(stringResource(R.string.account_password)) },
                                visualTransformation = PasswordVisualTransformation(), singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                            GradientButton(
                                text = stringResource(if (viewModel.needsCode) R.string.account_verify else R.string.account_login),
                                enabled = !viewModel.busy && email.isNotBlank() && password.isNotBlank() && (!viewModel.needsCode || code.length == 6),
                                onClick = {
                                    viewModel.authenticate(email, password, code.takeIf { viewModel.needsCode }) {
                                        code = ""; password = ""
                                    }
                                }, modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(enabled = !viewModel.busy && email.isNotBlank(), onClick = { viewModel.send(email) },
                                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_signup_reset)) }
                        }
                    }
                }
            } else {
                item { ClubCard(viewModel.api, isPersian, viewModel.email.orEmpty(), viewModel::reload) }
                item {
                    AuroraPass(art = com.pasarguard.vpn.ui.screens.billing.PassArt.WALLET) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AccountBalanceWallet, null)
                            Text(stringResource(R.string.account_wallet), Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = viewModel::reload, enabled = !viewModel.busy) {
                                Icon(Icons.Rounded.Refresh, stringResource(R.string.account_refresh))
                            }
                        }
                        Text(
                            viewModel.wallet?.balance?.let {
                                stringResource(R.string.account_wallet_amount, Formatters.formatNumber(it, persian))
                            } ?: "—",
                            modifier = Modifier.padding(vertical = 12.dp).crystalReveal(viewModel.wallet?.balance, BrandConfig.cobalt),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            viewModel.email.orEmpty(),
                            color = Color.White.copy(.84f),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                        )
                    }
                }
                item {
                    GradientButton(
                        text = stringResource(R.string.account_purchase),
                        onClick = onPlans,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (viewModel.orders.isNotEmpty()) item {
                    Text(stringResource(R.string.orders_title), style = MaterialTheme.typography.titleMedium)
                }
                items(viewModel.orders, key = { it.id }) { order ->
                    val refund = viewModel.wallet?.refunds?.firstOrNull { it.orderId == order.id }
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Text(if (isPersian) order.planTitleFa else order.planTitleEn, style = MaterialTheme.typography.titleMedium)
                        when {
                            refund != null -> {
                                Text(stringResource(if (refund.finished == null) R.string.account_cancelling else R.string.account_cancelled))
                                refund.amount?.let {
                                    Text(stringResource(R.string.refund_credited, Formatters.formatNumber(it, persian)))
                                }
                            }
                            order.newSubscription && order.activationStatus == "READY" -> {
                                RenewalControl(viewModel.api, order.id, isPersian)
                                TextButton(enabled = !viewModel.busy, onClick = { viewModel.connect(order.id, onConnect) }) {
                                    Text(stringResource(R.string.login_connect_cta))
                                }
                                TextButton(enabled = !viewModel.busy, onClick = { cancelId = order.id }) {
                                    Text(stringResource(R.string.account_cancel))
                                }
                            }
                            else -> TextButton(onClick = { onOrder(order.id) }) { Text(stringResource(R.string.orders_title)) }
                        }
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    if (viewModel.email != null) {
                        TextButton(onClick = onSupport, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.SupportAgent, null)
                            Text(stringResource(R.string.support_center), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    TextButton(onClick = onServiceStatus, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.service_status))
                    }
                    update?.let { TextButton(onClick = it) { Text(stringResource(R.string.settings_check_updates)) } }
                    autoDownload?.let { option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.update_auto_download), modifier = Modifier.weight(1f))
                            Switch(checked = option.enabled, onCheckedChange = option.onChange)
                        }
                    }
                    if (viewModel.email != null) {
                        TextButton(onClick = viewModel::logout, enabled = !viewModel.busy) { Text(stringResource(R.string.account_logout)) }
                    }
                }
            }
        }
    }

    val pendingRefund = viewModel.wallet?.refunds?.any { it.finished == null } == true
    LaunchedEffect(pendingRefund) {
        while (pendingRefund) {
            kotlinx.coroutines.delay(8_000)
            viewModel.reload()
        }
    }

    cancelId?.let { id ->
        var quote by remember(id) { mutableStateOf<CancelQuote?>(null) }
        var error by remember(id) { mutableStateOf<Int?>(null) }
        var attempt by remember(id) { mutableStateOf(0) }
        var sending by remember(id) { mutableStateOf(false) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        LaunchedEffect(id, attempt) {
            try {
                quote = viewModel.preview(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = when ((failure as? CustomerRequestException)?.code) {
                    "RENEWAL_IN_PROGRESS", "RENEWAL_OWNER_MISMATCH" -> R.string.refund_renewal_conflict
                    "SUBSCRIPTION_EXPIRED" -> R.string.refund_expired
                    "REFUND_IN_PROGRESS" -> R.string.account_cancelling
                    else -> R.string.refund_preview_error
                }
            }
        }
        PasarDialog(onDismissRequest = { if (!sending) cancelId = null },
            title = { Text(stringResource(R.string.account_cancel)) },
            text = {
                Column {
                    Text(stringResource(R.string.account_cancel_confirm))
                    val current = quote
                    when {
                        sending -> Text(stringResource(R.string.account_cancelling))
                        error != null -> Text(stringResource(error ?: R.string.refund_preview_error))
                        current == null -> Text(stringResource(R.string.refund_loading))
                        else -> {
                            Text(stringResource(R.string.refund_estimate, Formatters.formatNumber(current.amount, persian)))
                            Text(stringResource(R.string.account_wallet_amount, Formatters.formatNumber(current.balance, persian)))
                            Text(stringResource(R.string.refund_after, Formatters.formatNumber(current.balance + current.amount, persian)))
                        }
                    }
                }
            },
            confirmButton = {
                val current = quote
                TextButton(enabled = !sending && (current != null || error != null), onClick = {
                    if (current == null) {
                        error = null
                        attempt++
                    } else {
                        sending = true
                        scope.launch {
                            try {
                                viewModel.cancel(id, current.quote)
                                cancelId = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                quote = null
                                error = if ((failure as? CustomerRequestException)?.code == "REFUND_QUOTE_CHANGED")
                                    R.string.refund_changed else R.string.refund_preview_error
                            } finally {
                                sending = false
                            }
                        }
                    }
                }) { Text(stringResource(if (error != null) R.string.refund_refresh else R.string.action_confirm)) }
            },
            dismissButton = { TextButton(enabled = !sending, onClick = { cancelId = null }) { Text(stringResource(R.string.action_cancel)) } })
    }
}
