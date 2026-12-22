package com.pasarguard.vpn.ui.screens.billing

import com.pasarguard.vpn.ui.components.MotionCheck
import com.pasarguard.vpn.ui.components.StatusDial
import androidx.compose.runtime.rememberUpdatedState

import com.pasarguard.vpn.ui.navigation.crystalShared
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import com.pasarguard.vpn.domain.model.PaymentMethodType

import android.content.ActivityNotFoundException
import android.content.ClipData
import com.pasarguard.vpn.ui.screens.support.ServiceIncidentBanner
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.OrderStatus
import com.pasarguard.vpn.domain.model.PaymentOrder
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.Formatters
import com.pasarguard.vpn.util.ReceiptImageUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable
fun CheckoutScreen(
    planId: String?,
    orderId: String?,
    onBack: () -> Unit,
    onOpenOrders: () -> Unit,
    onDoneHome: () -> Unit,
    onViewSubscription: () -> Unit,
    onSupport: (String?) -> Unit = {},
    verifyReturnedPayment: Boolean = false,
    viewModel: CheckoutViewModel = hiltViewModel()
) {
    LaunchedEffect(planId, orderId) {
        viewModel.init(planId, orderId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOrder = state.order
    LaunchedEffect(verifyReturnedPayment, currentOrder?.id) {
        if (verifyReturnedPayment && currentOrder?.paymentMethod == PaymentMethodType.ONLINE_GATEWAY &&
            currentOrder.status != OrderStatus.APPROVED) viewModel.onGatewayReturn()
    }
    LaunchedEffect(Unit) { viewModel.loadWallet() }
    var pickingPhoto by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.purchaseConnected, state.selectedReceiptPath, state.isPreparingReceipt, state.isSubmittingReceipt, pickingPhoto) {
        if (state.purchaseConnected && state.selectedReceiptPath == null &&
            !state.isPreparingReceipt && !state.isSubmittingReceipt && !pickingPhoto) {
            onDoneHome()
        }
    }
    val colors = PasarGuardTheme.colors
    val context = LocalContext.current
    var gatewayBrowserOrder by rememberSaveable { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val returningFrom = gatewayBrowserOrder
        if (returningFrom != null && returningFrom == viewModel.uiState.value.order?.id) {
            gatewayBrowserOrder = null
            viewModel.onGatewayReturn()
        }
    }
    LaunchedEffect(state.gatewayUrl) {
        val url = state.gatewayUrl ?: return@LaunchedEffect
        viewModel.consumeGatewayLink(url)
        val currentOrder = viewModel.uiState.value.order
        if (currentOrder?.paymentMethod != PaymentMethodType.ONLINE_GATEWAY || currentOrder.status.isTerminal) {
            return@LaunchedEffect
        }
        gatewayBrowserOrder = currentOrder.id
        if (!openTetraPayPage(context, url)) {
            gatewayBrowserOrder = null
            Toast.makeText(context, R.string.gateway_browser_unavailable, Toast.LENGTH_LONG).show()
        }
    }
    val haptics = LocalHapticFeedback.current
    val persianDigits = LocalPersianDigits.current
    val isPersian = state.language == AppLanguage.PERSIAN
    val currency = stringResource(R.string.currency_toman)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.chooseReceipt(uri)
        pickingPhoto = false
    }
    val receiptContent: @Composable () -> Unit = {
        if (state.order?.paymentMethod == PaymentMethodType.CARD_TO_CARD) ReceiptAttachment(
            state, {
                pickingPhoto = true
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, viewModel::removeReceipt,
            onSubmit = if (state.step == CheckoutStep.CARD_TO_CARD) null else viewModel::submitReceipt
        )
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }

    BillingPage(
        title = stringResource(when (state.step) {
            CheckoutStep.SUMMARY -> R.string.checkout_summary_title
            CheckoutStep.CARD_TO_CARD -> R.string.checkout_card_title
            CheckoutStep.GATEWAY -> R.string.gateway_method_title
            CheckoutStep.WAITING -> R.string.checkout_waiting_title
            CheckoutStep.SUCCESS -> if (state.order?.gatewaySandbox == true) R.string.gateway_test_paid
                else R.string.checkout_success_title
        }),
        onBack = onBack,
        actions = {
            IconButton(onClick = { onSupport(state.order?.id ?: orderId) }) {
                Icon(Icons.Rounded.SupportAgent, contentDescription = stringResource(R.string.support_center))
            }
        }
    ) {
        ServiceIncidentBanner("payment")
        if (!state.isLoading && (state.plan != null || state.order != null)) {
            CheckoutStageProgress(state.step, persianDigits)
        }

        if (state.order != null && state.statusStale) {
            BillingError(stringResource(R.string.billing_status_could_not_refresh), viewModel::checkOrderStatusNow)
            Spacer(Modifier.height(Spacing.sm))
        }
        state.errorMessage?.takeIf { state.order != null && state.step in setOf(CheckoutStep.WAITING, CheckoutStep.SUCCESS) }?.let {
            BillingError(it)
            Spacer(Modifier.height(Spacing.sm))
        }

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.heroEnd)
            }
        } else {
            if (state.step == CheckoutStep.SUMMARY && state.plan == null && state.errorMessage != null) {
                BillingError(
                    message = state.errorMessage ?: stringResource(R.string.checkout_unavailable),
                    onRetry = { viewModel.retryLoad(planId, orderId) }
                )
            } else when (state.step) {
                CheckoutStep.SUMMARY -> SummaryAndMethodStep(
                    state = state,
                    isPersian = isPersian,
                    persianDigits = persianDigits,
                    currency = currency,
                    onEdit = viewModel::editCoupon, onApply = viewModel::checkCoupon,
                    onSelectMethod = viewModel::selectPaymentMethod,
                    onContinue = viewModel::proceedToPayment,
                    onWallet = viewModel::payWithWallet
                )

                CheckoutStep.CARD_TO_CARD -> {
                    val order = state.order
                    if (order != null) {
                        CardToCardStep(
                            state = state,
                            order = order,
                            isPersian = isPersian,
                            persianDigits = persianDigits,
                            currency = currency,
                            onCopyCard = { copyText("Card", order.destinationCardNumber) },
                            onCopyAmount = { copyText("Amount", order.finalPriceToman.toString()) },
                            onCardLast4Change = viewModel::updatePayerCardLast4,
                            onTrackingChange = viewModel::updateTrackingNumber,
                            receiptContent = receiptContent,
                            onSubmit = viewModel::submitReceipt,
                            onExpired = viewModel::checkOrderStatusNow
                        )
                    }
                }

                CheckoutStep.GATEWAY -> state.order?.let { order ->
                    GatewayPaymentStep(
                        state = state,
                        order = order,
                        isPersian = isPersian,
                        persianDigits = persianDigits,
                        currency = currency,
                        onOpenGateway = viewModel::openGateway,
                        onCheckNow = viewModel::checkOrderStatusNow,
                        onOpenOrders = onOpenOrders,
                        onCopyOrder = { copyText("Order ID", order.id) }
                    )
                }

                CheckoutStep.WAITING -> {
                    val order = state.order
                    if (order != null) {
                        WaitingConfirmationStep(
                            order = order,
                            isPersian = isPersian,
                            onCheckNow = viewModel::checkOrderStatusNow,
                            isCheckingStatus = state.isCheckingStatus,
                            onStartNewOrder = onBack,
                            supportUrl = BrandConfig.supportTelegramUrl.ifBlank { BrandConfig.supportWhatsappUrl },
                            onCopyOrder = { copyText("Order ID", order.id) },
                            onTrackInOrders = onOpenOrders,
                            receiptContent = receiptContent
                        )
                    }
                }

                CheckoutStep.SUCCESS -> if (state.order?.gatewaySandbox == true) {
                    SandboxPaymentSuccess(onOpenOrders)
                } else {
                    SuccessCelebrationStep(
                        order = state.order,
                        isRefreshingSub = state.isRefreshingSubscription,
                        isPersian = isPersian,
                        purchaseImportFailed = state.purchaseImportFailed,
                        needsActivation = state.order?.newSubscription == true && !state.purchaseConnected,
                        receiptContent = receiptContent,
                        onActivatePurchase = viewModel::activatePurchase,
                        isCheckingStatus = state.isCheckingStatus,
                        onCheckNow = viewModel::checkOrderStatusNow,
                        onDoneHome = if (state.order?.newSubscription == false) onViewSubscription else onDoneHome,
                        onViewOrders = onOpenOrders
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckoutStageProgress(step: CheckoutStep, persianDigits: Boolean) {
    val index = when (step) {
        CheckoutStep.SUMMARY -> 1
        CheckoutStep.CARD_TO_CARD, CheckoutStep.GATEWAY -> 2
        CheckoutStep.WAITING -> 3
        CheckoutStep.SUCCESS -> 4
    }
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            stringResource(R.string.checkout_stage_number, Formatters.formatNumber(index.toLong(), persianDigits),
                Formatters.formatNumber(4L, persianDigits)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { position ->
                Box(Modifier.weight(1f)) {
                    ComparisonTrack(if (position < index) 1f else 0f, MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SummaryAndMethodStep(
    onEdit: (String) -> Unit, onApply: () -> Unit,
    state: CheckoutUiState,
    isPersian: Boolean,
    persianDigits: Boolean,
    currency: String,
    onSelectMethod: (PaymentMethodType) -> Unit,
    onContinue: () -> Unit,
    onWallet: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val plan = state.plan ?: return

    val total = plan.priceToman - (state.applied?.discountAmountToman ?: 0L)
    val ready = !state.isCreatingOrder && !state.checkingCoupon && (state.coupon.isBlank() || state.applied != null)
    val paymentAction: @Composable () -> Unit = {
        val selected = state.paymentMethod
        if (selected in state.paymentMethods) {
            val online = selected == PaymentMethodType.ONLINE_GATEWAY
            BillingButton(
                text = stringResource(if (online) R.string.gateway_open else R.string.checkout_continue_card),
                onClick = onContinue, enabled = ready,
                isLoading = state.isCreatingOrder,
                leadingIcon = if (online) Icons.Rounded.Language else Icons.Rounded.CreditCard,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            BillingError(stringResource(R.string.gateway_no_payment_method))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Keep the main action in reach on a regular phone; allow everything to
        // scroll on short windows or when large text needs more room.
        val pinPayment = maxHeight >= 480.dp && LocalDensity.current.fontScale <= 1.3f
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                // Order summary card
                BillingCard(modifier = Modifier.crystalShared("plan-" + plan.id).fillMaxWidth(), cornerRadius = 24.dp) {
                    Text(
                        text = storefrontText(plan.titleFa, plan.titleEn, isPersian),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    PriceLineRow(
                        label = stringResource(R.string.checkout_base_price),
                        value = "${Formatters.formatNumber(plan.priceToman, persianDigits)} $currency"
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = state.coupon, onValueChange = onEdit, singleLine = true,
                        enabled = !state.isCreatingOrder && !state.checkingCoupon,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.v3_code)) },
                        trailingIcon = {
                            if (state.coupon.isNotEmpty()) androidx.compose.material3.TextButton(
                                enabled = !state.isCreatingOrder && !state.checkingCoupon,
                                onClick = { if (state.applied == null) onApply() else onEdit("") }
                            ) { Text(if (state.checkingCoupon) "…" else if (state.applied == null)
                                stringResource(R.string.v3_apply) else "×") }
                        })
                    state.applied?.let {
                        PriceLineRow("✓ " + it.code, "−" + Formatters.formatNumber(it.discountAmountToman, persianDigits) + " " + currency)
                        PriceLineRow(stringResource(R.string.v3_total), Formatters.formatNumber(total, persianDigits) + " " + currency)
                    }
                    planDuration(plan)?.let { PriceLineRow(stringResource(R.string.compare_duration), it) }
                    planData(plan)?.let { PriceLineRow(stringResource(R.string.compare_data), it) }
                    planDevices(plan)?.let { PriceLineRow(stringResource(R.string.compare_devices), it) }
                    state.walletBalance?.let { balance ->
                        PriceLineRow(
                            label = stringResource(R.string.account_wallet),
                            value = "${Formatters.formatNumber(balance, persianDigits)} $currency"
                        )
                    }
                    if (state.paymentMethod == PaymentMethodType.CARD_TO_CARD) {
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            stringResource(R.string.checkout_card_amount_reservation),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }

                BillingCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    BillingSectionTitle(stringResource(R.string.checkout_method_title))
                    Spacer(Modifier.height(Spacing.sm))
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (PaymentMethodType.ONLINE_GATEWAY in state.paymentMethods) {
                            PaymentMethodRow(
                                icon = Icons.Rounded.Language,
                                title = stringResource(R.string.gateway_method_title),
                                subtitle = stringResource(R.string.gateway_method_description),
                                selected = state.paymentMethod == PaymentMethodType.ONLINE_GATEWAY,
                                enabled = !state.isCreatingOrder,
                                onClick = { onSelectMethod(PaymentMethodType.ONLINE_GATEWAY) }
                            )
                        }
                        if (PaymentMethodType.CARD_TO_CARD in state.paymentMethods) {
                            PaymentMethodRow(
                                icon = Icons.Rounded.CreditCard,
                                title = stringResource(R.string.checkout_method_card),
                                subtitle = stringResource(R.string.checkout_method_card_desc),
                                selected = state.paymentMethod == PaymentMethodType.CARD_TO_CARD,
                                enabled = !state.isCreatingOrder,
                                onClick = { onSelectMethod(PaymentMethodType.CARD_TO_CARD) }
                            )
                        }
                    }
                }

                if (state.errorMessage != null) {
                    BillingError(state.errorMessage)
                }

                if (state.walletEnabled && (state.walletBalance ?: 0L) >= total) {
                    OutlinedButton(onClick = onWallet, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.account_wallet_pay))
                    }
                }
                if (!pinPayment) paymentAction()
            }
            if (pinPayment) {
                Box(Modifier.fillMaxWidth().padding(top = Spacing.sm, bottom = Spacing.md)) {
                    paymentAction()
                }
            }
        }
    }
}

@Composable
private fun CardToCardStep(
    state: CheckoutUiState,
    order: PaymentOrder,
    isPersian: Boolean,
    persianDigits: Boolean,
    currency: String,
    onCopyCard: () -> Unit,
    onCopyAmount: () -> Unit,
    onCardLast4Change: (String) -> Unit,
    onTrackingChange: (String) -> Unit,
    receiptContent: @Composable () -> Unit,
    onSubmit: () -> Unit,
    onExpired: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val remainingMs by rememberPaymentWindow(order, onExpired)

    val formattedCard = order.destinationCardNumber.filter(Char::isDigit).chunked(4).joinToString(" ")

    Column(
        modifier = Modifier
            .fillMaxSize().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        AuroraPass(art = com.pasarguard.vpn.ui.screens.billing.PassArt.BANK) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(26.dp))
                Text(
                    text = if (isPersian) order.destinationBankFa else order.destinationBankEn,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onCopyCard,
                    modifier = Modifier.background(Color.White.copy(.12f), RoundedCornerShape(17.dp))
                ) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.billing_copy_destination_card))
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = Formatters.toPersianDigitsIfNeeded(formattedCard, persianDigits),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Ltr,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = .4.sp
                ),
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (isPersian) order.destinationCardHolderFa else order.destinationCardHolderEn,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(.94f)
            )
        }

        BillingCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.checkout_exact_amount), style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary)
                    Text(
                        text = "${Formatters.formatNumber(order.finalPriceToman, persianDigits)} $currency",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onCopyAmount,
                    modifier = Modifier.background(MaterialTheme.colorScheme.primary.copy(.12f), RoundedCornerShape(17.dp))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.billing_copy_exact_amount),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = stringResource(R.string.checkout_do_not_round_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.statusWarning
            )
            Spacer(Modifier.height(14.dp))
            PaymentWindow(order, remainingMs, persianDigits)
        }

        VerificationNotice(order)

        // Step-by-step instructions
        BillingCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
            Text(
                text = stringResource(R.string.checkout_steps_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = stringResource(R.string.checkout_step_1),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Text(
                text = stringResource(R.string.checkout_step_2),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Text(
                text = stringResource(R.string.checkout_step_3),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        // Payer Receipt Form
        BillingCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            Text(
                text = stringResource(R.string.checkout_payer_form_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )
            Spacer(Modifier.height(Spacing.sm))
            OutlinedTextField(
                value = state.payerCardLast4,
                onValueChange = onCardLast4Change,
                label = { Text(stringResource(R.string.checkout_payer_last4)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(Spacing.sm))
            OutlinedTextField(
                value = state.trackingNumber,
                onValueChange = onTrackingChange,
                label = { Text(stringResource(R.string.checkout_tracking_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(Spacing.md))
            receiptContent()

            Text(
                text = stringResource(R.string.billing_receipt_help),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        if (state.errorMessage != null) {
            BillingError(state.errorMessage)
        }

        BillingButton(
            text = stringResource(R.string.checkout_submit_receipt_cta),
            onClick = onSubmit,
            isLoading = state.isSubmittingReceipt,
            enabled = remainingMs > 0L && !state.isPreparingReceipt,
            leadingIcon = Icons.Rounded.CheckCircle,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun ReceiptAttachment(
    state: CheckoutUiState,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    onSubmit: (() -> Unit)?
) {
    val order = state.order ?: return
    val colors = PasarGuardTheme.colors
    if (order.paymentMethod != PaymentMethodType.CARD_TO_CARD) return
    if (order.hasReceiptImage) {
        Text(stringResource(R.string.checkout_receipt_image_saved), color = colors.statusConnected)
        return
    }
    val path = state.selectedReceiptPath
    val preview by produceState<ImageBitmap?>(null, path) {
        value = null
        value = withContext(Dispatchers.IO) { path?.let { ReceiptImageUtils.decodePreviewBitmap(it)?.asImageBitmap() } }
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        preview?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.checkout_upload_receipt),
                modifier = Modifier.fillMaxWidth().heightIn(max = 156.dp)
            )
        }
        if (path != null) {
            Text(stringResource(R.string.checkout_receipt_attached), color = colors.textSecondary)
            TextButton(onClick = onRemove, enabled = !state.isSubmittingReceipt && !state.isPreparingReceipt) {
                Text(stringResource(R.string.checkout_remove_receipt))
            }
        }
        OutlinedButton(
            onClick = onPick,
            enabled = !state.isPreparingReceipt && !state.isSubmittingReceipt,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Image, contentDescription = null)
            Spacer(Modifier.width(Spacing.xs))
            Text(stringResource(if (state.isPreparingReceipt) R.string.checkout_receipt_preparing else R.string.checkout_upload_receipt))
        }
        if (state.receiptImageError) {
            Text(stringResource(R.string.checkout_receipt_image_problem), color = colors.statusDanger)
        }
        if (onSubmit != null && path != null) {
            BillingButton(
                text = stringResource(R.string.checkout_submit_receipt_cta),
                onClick = onSubmit,
                isLoading = state.isSubmittingReceipt,
                enabled = !state.isPreparingReceipt,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WaitingConfirmationStep(
    order: PaymentOrder,
    isPersian: Boolean,
    onCheckNow: () -> Unit,
    isCheckingStatus: Boolean,
    onStartNewOrder: () -> Unit,
    supportUrl: String,
    onCopyOrder: () -> Unit,
    onTrackInOrders: () -> Unit,
    receiptContent: @Composable () -> Unit
) {
    val colors = PasarGuardTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when (order.status) {
            OrderStatus.PENDING_REVIEW -> {
                StatusDial(colors.statusWarning, Modifier.size(82.dp))
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    text = stringResource(R.string.checkout_pending_heading),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(R.string.checkout_pending_desc, order.id),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
                if (order.createdAtMs > 0) {
                    val created = remember(order.createdAtMs) {
                        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                            .format(java.util.Date(order.createdAtMs))
                    }
                    Text(stringResource(R.string.notice_order_time, created),
                        style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
                Spacer(Modifier.height(Spacing.lg))
                BillingButton(
                    text = stringResource(if (isCheckingStatus) R.string.billing_status_checking else R.string.renew_check_again),
                    onClick = onCheckNow,
                    isLoading = isCheckingStatus,
                    leadingIcon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Spacing.sm))
                OutlinedButton(onClick = onTrackInOrders, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.checkout_leave_and_track))
                }
                Spacer(Modifier.height(Spacing.md))
                receiptContent()
            }

            OrderStatus.REJECTED -> {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = null,
                    tint = colors.statusDanger,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(Modifier.height(Spacing.md))
                Text(
                    text = stringResource(R.string.checkout_rejected_heading),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.statusDanger,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = (if (isPersian) order.rejectionReasonFa else order.rejectionReasonEn ?: order.rejectionReasonFa)
                        ?: stringResource(R.string.checkout_rejected_default),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.lg))
                BillingButton(
                    text = stringResource(R.string.checkout_start_new_order),
                    onClick = onStartNewOrder,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OrderStatus.EXPIRED -> {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = colors.statusDanger,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(Modifier.height(Spacing.md))
                Text(
                    text = stringResource(R.string.checkout_expired_heading),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.statusDanger,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(R.string.billing_window_ended),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(Spacing.lg))
                BillingButton(
                    text = stringResource(R.string.checkout_start_new_order),
                    onClick = onStartNewOrder,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            else -> Unit
        }

        Spacer(Modifier.height(Spacing.md))
        OrderProgressTimeline(order, isPersian)
        Spacer(Modifier.height(Spacing.sm))
        TextButton(onClick = onCopyOrder) { Text(stringResource(R.string.orders_copy_id)) }
        if (supportUrl.isNotBlank()) {
            val context = LocalContext.current
            TextButton(onClick = { Formatters.openExternalUrl(context, supportUrl) }) {
                Icon(Icons.Rounded.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.sub_contact_support))
            }
        }
    }
}

@Composable
private fun SuccessCelebrationStep(
    order: PaymentOrder?,
    isRefreshingSub: Boolean,
    isPersian: Boolean,
    purchaseImportFailed: Boolean,
    needsActivation: Boolean,
    receiptContent: @Composable () -> Unit,
    onActivatePurchase: () -> Unit,
    isCheckingStatus: Boolean,
    onCheckNow: () -> Unit,
    onDoneHome: () -> Unit,
    onViewOrders: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val awaitingApplication = order?.activationStatus == "PENDING"
    val subscriptionReady = order?.activationStatus == "READY"
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (awaitingApplication) {
            StatusDial(colors.statusWarning, Modifier.size(82.dp))
        } else {
            SuccessSeal(colors.statusConnected)
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(when {
                subscriptionReady -> R.string.billing_activation_ready
                else -> R.string.renew_payment_approved
            }),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = if (order != null) {
                "${if (isPersian) order.planTitleFa else order.planTitleEn} (${order.id})"
            } else {
                stringResource(R.string.renew_success_desc)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (awaitingApplication || isRefreshingSub) {
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.heroEnd)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(when {
                        awaitingApplication -> R.string.renew_applying
                        needsActivation -> R.string.purchase_preparing
                        else -> R.string.checkout_syncing_sub
                    }),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.heroEnd
                )
            }
        }
        if (purchaseImportFailed) {
            Text(stringResource(R.string.purchase_activation_retry), color = colors.statusDanger, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Spacing.xl))
        order?.let { OrderProgressTimeline(it, isPersian) }
        Spacer(Modifier.height(Spacing.md))
        receiptContent()
        Spacer(Modifier.height(Spacing.md))
        BillingButton(
            text = stringResource(when {
                awaitingApplication -> R.string.renew_check_again
                needsActivation && subscriptionReady -> R.string.purchase_activate
                needsActivation -> R.string.renew_check_again
                order?.newSubscription == false -> R.string.checkout_view_subscription
                else -> R.string.renew_done
            }),
            onClick = when {
                awaitingApplication || (needsActivation && !subscriptionReady) -> onCheckNow
                needsActivation -> onActivatePurchase
                else -> onDoneHome
            },
            isLoading = isCheckingStatus || isRefreshingSub,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(Spacing.sm))
        OutlinedButton(onClick = onViewOrders, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (order?.paymentMethod == PaymentMethodType.ONLINE_GATEWAY)
                R.string.orders_title else R.string.orders_view_receipt))
        }
    }
}

@Composable
private fun PriceLineRow(
    label: String,
    value: String,
    valueColor: Color = PasarGuardTheme.colors.textPrimary,
    bold: Boolean = false
) {
    val colors = PasarGuardTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodySmall,
            color = if (bold) colors.textPrimary else colors.textSecondary
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor
        )
    }
}

@Composable
private fun PaymentMethodRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) colors.heroEnd.copy(alpha = 0.14f) else colors.glassSurface.copy(alpha = 0.5f)
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.heroEnd else colors.glassBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.heroEnd else colors.textSecondary.copy(alpha = alpha),
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(Spacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary.copy(alpha = alpha)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary.copy(alpha = alpha)
            )
        }
        MotionCheck(selected, colors.heroEnd.copy(alpha = alpha), Modifier.size(20.dp))
    }
}

@Composable
private fun GatewayPaymentStep(
    state: CheckoutUiState,
    order: PaymentOrder,
    isPersian: Boolean,
    persianDigits: Boolean,
    currency: String,
    onOpenGateway: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenOrders: () -> Unit,
    onCopyOrder: () -> Unit
) {
    val terminal = order.status.isTerminal
    val remainingMs by rememberPaymentWindow(order)
    val linkExpired = remainingMs == 0L
    val isPending = order.status == OrderStatus.PENDING_REVIEW
    val colors = PasarGuardTheme.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        BillingCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            BillingSectionTitle(storefrontText(order.planTitleFa, order.planTitleEn, isPersian))
            Spacer(Modifier.height(Spacing.sm))
            PriceLineRow(
                label = stringResource(R.string.checkout_base_price),
                value = "${Formatters.formatNumber(order.basePriceToman, persianDigits)} $currency"
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(when (order.status) {
                    OrderStatus.EXPIRED -> R.string.order_status_expired
                    OrderStatus.REJECTED -> R.string.order_status_rejected
                    OrderStatus.PENDING_REVIEW -> R.string.gateway_pending
                    else -> R.string.gateway_awaiting
                }),
                style = MaterialTheme.typography.titleSmall,
                color = if (terminal) colors.statusWarning else colors.heroEnd
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                stringResource(if (terminal || linkExpired) R.string.gateway_late_payment else R.string.gateway_return_help),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            if (!terminal && !linkExpired) {
                Spacer(Modifier.height(Spacing.md))
                PaymentWindow(order, remainingMs, persianDigits)
            } else if (isPending) {
                Spacer(Modifier.height(Spacing.sm))
                StatusDial(colors.statusWarning, Modifier.size(42.dp))
            }
            if (order.gatewaySandbox) {
                Spacer(Modifier.height(Spacing.xs))
                Text(stringResource(R.string.gateway_test_notice), color = colors.statusWarning)
            }
        }
        state.errorMessage?.let { BillingError(it) }
        if (!terminal && !linkExpired) BillingButton(
            text = stringResource(if (isPending) R.string.gateway_resume else R.string.gateway_open),
            onClick = onOpenGateway,
            enabled = !state.isCheckingStatus,
            isLoading = state.isOpeningGateway,
            leadingIcon = Icons.Rounded.Language,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(
            onClick = onCheckNow,
            enabled = !state.isCheckingStatus && !state.isOpeningGateway,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(if (state.isCheckingStatus) R.string.billing_status_checking
                else R.string.renew_check_again))
        }
        OrderProgressTimeline(order, isPersian)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onCopyOrder) { Text(stringResource(R.string.orders_copy_id)) }
            TextButton(onClick = onOpenOrders) { Text(stringResource(R.string.orders_title)) }
        }
    }
}

@Composable
private fun rememberPaymentWindow(order: PaymentOrder, onExpired: (() -> Unit)? = null): androidx.compose.runtime.State<Long> {
    val latestExpiryAction by rememberUpdatedState(onExpired)
    return produceState(order.remainingPaymentWindowMs(), order.id, order.expiresAtMs, order.status.isTerminal) {
        while (!order.status.isTerminal) {
            val left = order.remainingPaymentWindowMs()
            value = left
            if (left == 0L) {
                latestExpiryAction?.invoke()
                break
            }
            delay((left % 1_000L).takeIf { it > 0L } ?: 1_000L)
        }
    }
}

@Composable
private fun PaymentWindow(order: PaymentOrder, remainingMs: Long, persianDigits: Boolean) {
    val colors = PasarGuardTheme.colors
    val color = when {
        remainingMs <= 120_000L -> colors.statusDanger
        remainingMs <= 300_000L -> colors.statusWarning
        else -> colors.heroEnd
    }
    val totalMs = (order.expiresAtMs - order.createdAtMs).coerceAtLeast(1L)
    val seconds = (remainingMs + 999L) / 1_000L
    val timer = Formatters.toPersianDigitsIfNeeded(
        "%02d:%02d".format(java.util.Locale.ROOT, seconds / 60L, seconds % 60L), persianDigits
    )
    Row(
        Modifier.fillMaxWidth().background(color.copy(alpha = .10f), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusDial(color, Modifier.size(34.dp), fraction = remainingMs.toFloat() / totalMs.toFloat())
        Text(stringResource(R.string.checkout_window_remaining), Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
        Text(timer, color = color, style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr
        ))
    }
}

@Composable
private fun SandboxPaymentSuccess(onOpenOrders: () -> Unit) {
    val colors = PasarGuardTheme.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterVertically)
    ) {
        SuccessSeal(colors.statusConnected)
        Text(stringResource(R.string.gateway_test_paid), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(R.string.gateway_test_notice),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        BillingButton(
            text = stringResource(R.string.orders_title),
            onClick = onOpenOrders,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// Use the system browser so the customer can see the gateway's actual origin.
private fun openTetraPayPage(context: Context, url: String): Boolean {
    val uri = Uri.parse(url)
    return try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
        true
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    } catch (_: SecurityException) {
        false
    }
}


@Composable
internal fun VerificationNotice(order: PaymentOrder) {
    if (order.status.isTerminal || order.gatewaySandbox) return
    val message = when (order.verificationState) {
        "BANK_WAIT" -> R.string.verify_bank_wait
        "GATEWAY_WAIT" -> R.string.verify_online_wait
        "GATEWAY_RETRY" -> R.string.verify_online_retry
        "REVIEW" -> R.string.verify_review
        else -> return
    }
    val colors = PasarGuardTheme.colors
    val warn = order.verificationState == "REVIEW" || order.verificationState == "GATEWAY_RETRY"
    val tone = if (warn) colors.statusWarning else colors.heroEnd
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .background(tone.copy(alpha = .10f), RoundedCornerShape(16.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.HourglassTop, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    }
}
