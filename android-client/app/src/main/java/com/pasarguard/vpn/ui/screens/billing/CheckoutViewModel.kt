package com.pasarguard.vpn.ui.screens.billing

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.data.api.BillingFailure
import com.pasarguard.vpn.data.api.CustomerApi
import com.pasarguard.vpn.data.api.normalizedReceiptDigits
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.CatalogPlan
import com.pasarguard.vpn.domain.model.OrderStateMachine
import com.pasarguard.vpn.domain.model.OrderStatus
import com.pasarguard.vpn.domain.model.PaymentMethodType
import com.pasarguard.vpn.domain.model.PaymentOrder
import com.pasarguard.vpn.domain.repository.PaymentRepository
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.usecase.SyncSubscriptionUseCase
import com.pasarguard.vpn.domain.usecase.ValidateAndLoginUseCase
import com.pasarguard.vpn.util.ReceiptImageUtils
import com.pasarguard.vpn.worker.NotificationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.io.File
import javax.inject.Inject

enum class CheckoutStep {
    SUMMARY,
    CARD_TO_CARD,
    WAITING,
    SUCCESS
}

data class CheckoutUiState(
    val isLoading: Boolean = true,
    val step: CheckoutStep = CheckoutStep.SUMMARY,
    val language: AppLanguage = AppLanguage.PERSIAN,
    val plan: CatalogPlan? = null,
    val paymentMethod: PaymentMethodType = PaymentMethodType.CARD_TO_CARD,
    val walletBalance: Long? = null,
    val order: PaymentOrder? = null,
    val isCreatingOrder: Boolean = false,
    val payerCardLast4: String = "",
    val trackingNumber: String = "",
    val isSubmittingReceipt: Boolean = false,
    val selectedReceiptPath: String? = null,
    val isPreparingReceipt: Boolean = false,
    val receiptImageError: Boolean = false,
    val isRefreshingSubscription: Boolean = false,
    val isCheckingStatus: Boolean = false,
    val statusStale: Boolean = false,
    val purchaseConnected: Boolean = false,
    val purchaseImportFailed: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class CheckoutViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val savedState: SavedStateHandle,
    private val paymentRepository: PaymentRepository,
    private val settingsRepository: SettingsRepository,
    private val syncSubscription: SyncSubscriptionUseCase,
    private val validateAndLogin: ValidateAndLoginUseCase,
    private val customer: CustomerApi,
    private val notificationHelper: NotificationHelper
) : ViewModel() {

    private val _uiState = MutableStateFlow(CheckoutUiState())
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private val idempotencyKey: String = savedState.get<String>("checkoutRequestId")
        ?: UUID.randomUUID().toString().also { savedState["checkoutRequestId"] = it }
    private var pollJob: Job? = null
    private var observeOrderJob: Job? = null
    private var initializedKey: String? = null
    private var approvedHandledForOrderId: String? = null


    fun init(planId: String?, orderId: String?) {
        val key = "${planId.orEmpty()}|${orderId.orEmpty()}"
        if (initializedKey == key) return
        initializedKey = key

        viewModelScope.launch {
            val lang = settingsRepository.getSnapshot().language
            _uiState.update { it.copy(isLoading = true, language = lang, errorMessage = null) }

            val restoreOrderId = orderId?.takeIf(String::isNotBlank) ?: savedState.get<String>("checkoutOrderId")
            if (restoreOrderId != null) {
                paymentRepository.refreshOrderStatus(restoreOrderId)
                    .onSuccess(::attachOrder)
                    .onFailure { failure ->
                        _uiState.update { it.copy(isLoading = false, errorMessage = failure.displayBillingError(R.string.billing_status_unavailable)) }
                    }
                return@launch
            }

            val catalogResult = paymentRepository.loadPlansCatalog()
            val catalog = catalogResult.getOrNull()
            val selectedPlan = if (planId.isNullOrBlank()) catalog?.plans?.firstOrNull()
                else catalog?.plans?.firstOrNull { it.id == planId }

            if (selectedPlan == null) {
                val message = catalogResult.exceptionOrNull().displayBillingError(R.string.checkout_unavailable)
                _uiState.update { it.copy(isLoading = false, errorMessage = message) }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    step = CheckoutStep.SUMMARY,
                    plan = selectedPlan
                )
            }
        }
    }

    fun retryLoad(planId: String?, orderId: String?) {
        initializedKey = null
        init(planId, orderId)
    }

    private fun Throwable?.displayBillingError(fallback: Int): String =
        (this as? BillingFailure)?.display(_uiState.value.language == AppLanguage.PERSIAN)
            ?: appContext.getString(fallback)

    private fun attachOrder(order: PaymentOrder) {
        savedState["checkoutOrderId"] = order.id
        val step = when (order.status) {
            OrderStatus.AWAITING_RECEIPT -> CheckoutStep.CARD_TO_CARD
            OrderStatus.PENDING_REVIEW, OrderStatus.REJECTED, OrderStatus.EXPIRED -> CheckoutStep.WAITING
            OrderStatus.APPROVED -> CheckoutStep.SUCCESS
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                order = order,
                step = step,
                payerCardLast4 = order.payerCardLast4.orEmpty(),
                trackingNumber = order.trackingNumber.orEmpty()
            )
        }
        observeOrderUpdates(order.id)
        if (needsPolling(order)) startPollingOrder(order.id)
        if (order.status == OrderStatus.APPROVED) onOrderApproved(order)
    }

    private fun observeOrderUpdates(orderId: String) {
        observeOrderJob?.cancel()
        observeOrderJob = viewModelScope.launch {
            paymentRepository.observeOrderById(orderId).collect { latest ->
                if (latest == null) {
                    clearUnavailableOrder(orderId)
                    return@collect
                }
                _uiState.update { cur ->
                    val nextStep = when {
                        latest.status == OrderStatus.APPROVED -> CheckoutStep.SUCCESS
                        latest.status == OrderStatus.PENDING_REVIEW || latest.status == OrderStatus.EXPIRED ||
                            latest.status == OrderStatus.REJECTED -> CheckoutStep.WAITING
                        else -> cur.step
                    }
                    cur.copy(order = latest, step = nextStep)
                }
                if (latest.status == OrderStatus.APPROVED) {
                    if (!needsPolling(latest)) pollJob?.cancel()
                    onOrderApproved(latest)
                } else if (latest.status == OrderStatus.REJECTED || latest.status == OrderStatus.EXPIRED) {
                    pollJob?.cancel()
                }
            }
        }
    }

    private fun clearUnavailableOrder(orderId: String) {
        val state = _uiState.value
        if (state.order?.id != orderId) return
        pollJob?.cancel()
        state.selectedReceiptPath?.let { File(it).delete() }
        _uiState.value = CheckoutUiState(
            isLoading = false,
            language = state.language,
            errorMessage = appContext.getString(R.string.billing_status_unavailable)
        )
    }

    fun loadWallet() {
        if (!customer.signedIn) return
        viewModelScope.launch {
            runCatching { customer.wallet().balance }.onSuccess { balance ->
                _uiState.update { it.copy(walletBalance = balance) }
            }
        }
    }

    fun payWithWallet() = proceedToCardToCard(PaymentMethodType.WALLET)

    fun proceedToCardToCard() = proceedToCardToCard(PaymentMethodType.CARD_TO_CARD)

    private fun proceedToCardToCard(method: PaymentMethodType) {
        val state = _uiState.value
        val plan = state.plan ?: return
        if (state.isCreatingOrder) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingOrder = true, errorMessage = null) }
            paymentRepository.createOrder(
                plan = plan,
                paymentMethod = method,
                discountCode = null,
                idempotencyKey = if (method == PaymentMethodType.WALLET) {
                    UUID.nameUUIDFromBytes((idempotencyKey + ":wallet").toByteArray()).toString()
                } else idempotencyKey
            ).onSuccess { order ->
                _uiState.update { it.copy(isCreatingOrder = false) }
                attachOrder(order)
            }.onFailure { err ->
                val offerChanged = (err as? BillingFailure)?.offerChanged == true
                val currentPlan = if (offerChanged) {
                    paymentRepository.loadPlansCatalog().getOrNull()?.plans?.firstOrNull { it.id == plan.id }
                } else plan
                _uiState.update {
                    it.copy(
                        plan = currentPlan,
                        isCreatingOrder = false,
                        errorMessage = err.displayBillingError(R.string.checkout_unavailable)
                    )
                }
            }
        }
    }

    fun updatePayerCardLast4(raw: String) {
        val digits = normalizedReceiptDigits(raw).filter { it in '0'..'9' }.take(4)
        _uiState.update { it.copy(payerCardLast4 = digits, errorMessage = null) }
    }

    fun updateTrackingNumber(raw: String) {
        _uiState.update { it.copy(trackingNumber = normalizedReceiptDigits(raw).filter { it in '0'..'9' }.take(64), errorMessage = null) }
    }

    fun chooseReceipt(uri: Uri) {
        val state = _uiState.value
        val order = state.order ?: return
        if (state.isPreparingReceipt || state.isSubmittingReceipt || order.hasReceiptImage ||
            order.paymentMethod != PaymentMethodType.CARD_TO_CARD) return
        _uiState.update { it.copy(isPreparingReceipt = true, receiptImageError = false, errorMessage = null) }
        viewModelScope.launch {
            val result = ReceiptImageUtils.compressReceiptUri(appContext, uri)
            if (_uiState.value.order?.id != order.id) {
                result.getOrNull()?.let { File(it.filePath).delete() }
                return@launch
            }
            if (result.isSuccess) {
                _uiState.value.selectedReceiptPath?.let { File(it).delete() }
                _uiState.update { it.copy(selectedReceiptPath = result.getOrThrow().filePath, isPreparingReceipt = false) }
            } else {
                _uiState.update { it.copy(isPreparingReceipt = false, receiptImageError = true) }
            }
        }
    }

    fun removeReceipt() {
        if (_uiState.value.isSubmittingReceipt || _uiState.value.isPreparingReceipt) return
        _uiState.value.selectedReceiptPath?.let { File(it).delete() }
        _uiState.update { it.copy(selectedReceiptPath = null, receiptImageError = false) }
    }

    fun submitReceipt() {
        val state = _uiState.value
        val order = state.order ?: return
        if (state.isSubmittingReceipt || state.isPreparingReceipt || order.paymentMethod != PaymentMethodType.CARD_TO_CARD) return
        val tracking = state.trackingNumber.trim()
        if (tracking.length in 1..3 || tracking.isEmpty() && state.selectedReceiptPath == null) {
            _uiState.update {
                it.copy(
                    errorMessage = if (state.language == AppLanguage.PERSIAN) {
                        "شمارهٔ پیگیری معتبر یا عکس فیش پرداخت را وارد کنید."
                    } else {
                        "Enter a valid tracking number or attach a payment receipt."
                    }
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingReceipt = true, errorMessage = null) }
            paymentRepository.submitCardReceipt(
                orderId = order.id,
                payerCardLast4 = state.payerCardLast4,
                trackingNumber = state.trackingNumber,
                receiptLocalPath = state.selectedReceiptPath
            ).onSuccess { updated ->
                if (_uiState.value.order?.id != order.id) return@onSuccess
                val imageSaved = state.selectedReceiptPath == null || updated.hasReceiptImage
                if (imageSaved) state.selectedReceiptPath?.let { File(it).delete() }
                _uiState.update {
                    it.copy(
                        isSubmittingReceipt = false,
                        selectedReceiptPath = if (imageSaved) null else it.selectedReceiptPath,
                        receiptImageError = !imageSaved,
                        order = updated,
                        step = if (updated.status == OrderStatus.APPROVED) CheckoutStep.SUCCESS else CheckoutStep.WAITING
                    )
                }
                if (updated.status == OrderStatus.APPROVED) onOrderApproved(updated)
                if (needsPolling(updated)) startPollingOrder(updated.id)
            }.onFailure { error ->
                if (_uiState.value.order?.id != order.id) return@onFailure
                val status = (error as? BillingFailure)?.httpStatus ?: (error as? retrofit2.HttpException)?.code()
                if (status == 409) paymentRepository.refreshOrderStatus(order.id)
                val message = error.displayBillingError(R.string.checkout_receipt_image_problem)
                _uiState.update { it.copy(isSubmittingReceipt = false, receiptImageError = false, errorMessage = message) }
            }
        }
    }

    fun checkOrderStatusNow() {
        val orderId = _uiState.value.order?.id ?: return
        if (_uiState.value.isCheckingStatus) return
        _uiState.update { it.copy(isCheckingStatus = true) }
        viewModelScope.launch {
            val result = paymentRepository.refreshOrderStatus(orderId)
            _uiState.update {
                if (it.order?.id == orderId) it.copy(isCheckingStatus = false, statusStale = result.isFailure) else it
            }
        }
    }

    private fun startPollingOrder(orderId: String) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var attempt = 0
            while (true) {
                delay(OrderStateMachine.nextPollDelayMs(attempt))
                if (!_uiState.value.isCheckingStatus && !_uiState.value.isSubmittingReceipt) {
                    val result = paymentRepository.refreshOrderStatus(orderId)
                    _uiState.update {
                        if (it.order?.id == orderId) it.copy(statusStale = result.isFailure) else it
                    }
                    val latest = result.getOrNull()
                    if (latest != null && !needsPolling(latest)) break
                }
                attempt = (attempt + 1).coerceAtMost(6)
            }
        }
    }

    private fun needsPolling(order: PaymentOrder): Boolean =
        order.status == OrderStatus.PENDING_REVIEW || order.status == OrderStatus.AWAITING_RECEIPT ||
            order.status == OrderStatus.APPROVED && order.activationStatus == "PENDING"

    private fun onOrderApproved(order: PaymentOrder) {
        if (order.activationStatus == "PENDING") return
        if (approvedHandledForOrderId != order.id) {
            approvedHandledForOrderId = order.id
            val planTitle = if (_uiState.value.language == AppLanguage.PERSIAN) order.planTitleFa else order.planTitleEn
            notificationHelper.showOrderApprovedNotification(order.id, planTitle)
            if (!order.newSubscription) {
                viewModelScope.launch {
                    _uiState.update { it.copy(isRefreshingSubscription = true) }
                    syncSubscription()
                    _uiState.update { it.copy(isRefreshingSubscription = false) }
                }
            }
        }

    }

    fun activatePurchase() {
        val order = _uiState.value.order ?: return
        if (!order.newSubscription || _uiState.value.isRefreshingSubscription) return
        if (order.activationStatus != "READY") {
            checkOrderStatusNow()
            return
        }
        _uiState.update { it.copy(isRefreshingSubscription = true, purchaseImportFailed = false) }
        viewModelScope.launch {
            val link = paymentRepository.getPurchasedSubscription(order.id)
            val connected = link.isSuccess && validateAndLogin(link.getOrThrow(), requireServers = true).isSuccess
            _uiState.update {
                if (it.order?.id == order.id)
                    it.copy(isRefreshingSubscription = false, purchaseConnected = connected, purchaseImportFailed = !connected)
                else it
            }
        }
    }

    override fun onCleared() {
        _uiState.value.selectedReceiptPath?.let { File(it).delete() }
        pollJob?.cancel()
        observeOrderJob?.cancel()
        super.onCleared()
    }
}
