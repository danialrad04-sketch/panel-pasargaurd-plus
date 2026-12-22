package com.pasarguard.vpn.data.repository

import android.content.Context
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.data.api.BillingBackendApi
import com.pasarguard.vpn.data.api.BillingFailure
import com.pasarguard.vpn.data.api.confirmsReceipt
import com.pasarguard.vpn.data.api.isAmbiguousBillingFailure
import com.pasarguard.vpn.data.api.normalizedReceiptDigits
import com.pasarguard.vpn.data.api.CreateOrderRequestDto
import com.pasarguard.vpn.data.api.DestinationCardDto
import com.pasarguard.vpn.data.api.OrderDto
import com.pasarguard.vpn.data.local.SecureTokenStore
import com.pasarguard.vpn.domain.model.CatalogPlan
import com.pasarguard.vpn.domain.model.CheckoutSession
import com.pasarguard.vpn.domain.model.DestinationCardInfo
import com.pasarguard.vpn.domain.model.DiscountValidationResult
import com.pasarguard.vpn.domain.model.OrderStatus
import com.pasarguard.vpn.domain.model.PaymentMethodType
import com.pasarguard.vpn.domain.model.newestPaymentStatus
import com.pasarguard.vpn.domain.model.PaymentOrder
import com.pasarguard.vpn.domain.model.PlanCategory
import com.pasarguard.vpn.domain.model.PlansCatalogConfig
import com.pasarguard.vpn.domain.model.RenewalPlan
import com.pasarguard.vpn.domain.repository.PaymentRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.util.Formatters
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.HttpException
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemotePaymentRepository @Inject constructor(
    private val subscriptions: SubscriptionRepository,
    private val tokens: SecureTokenStore,
    @ApplicationContext private val context: Context,
    json: Json
) : PaymentRepository {
    private data class BillingAuth(val token: String, val guest: Boolean, val session: String?, val generation: Long) {
        fun headers(useSubscription: Boolean = false): Map<String, String> = buildMap {
            if (session != null) put("Authorization", "Bearer $session")
            if (!guest && (session == null || useSubscription)) put("X-Subscription-Token", token)
            if (guest && session == null) put("X-Purchase-Token", token)
        }
    }
    private val orders = MutableStateFlow<Map<BillingAuth, List<PaymentOrder>>>(emptyMap())
    private val api by lazy {
        val url = BuildConfig.BILLING_BASE_URL.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.encodedPath != "/" || url.query != null || url.fragment != null
        ) throw BillingFailure(null, "BILLING_CONFIG")
        Retrofit.Builder()
            .baseUrl(url)
            .client(
                OkHttpClient.Builder()
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .retryOnConnectionFailure(false)
                    .connectTimeout(12, TimeUnit.SECONDS)
                    .callTimeout(35, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(BillingBackendApi::class.java)
    }

    private fun auth(createGuest: Boolean = true): BillingAuth {
        val generation = tokens.customerSessionChanges.value
        val session = tokens.customerToken()
        val credentials = subscriptions.getSavedCredentials()
        if (credentials == null) {
            val guest = if (session != null) "" else tokens.existingPurchaseToken()
                ?: if (createGuest) tokens.purchaseToken() else ""
            return BillingAuth(guest, true, session, generation)
        }
        val panel = credentials.baseUrl.toHttpUrlOrNull()
        val approved = BrandConfig.defaultBaseUrl.toHttpUrlOrNull()
        if (panel == null || !panel.isHttps || panel.host != approved?.host ||
            panel.username.isNotEmpty() || panel.password.isNotEmpty()
        ) throw BillingFailure(null, "FOREIGN_SUBSCRIPTION")
        return BillingAuth(credentials.token, false, session, generation)
    }

    private suspend fun <T> request(block: suspend (BillingAuth) -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            val owner = auth()
            val value = block(owner)
            if (owner != runCatching { auth(createGuest = false) }.getOrNull())
                throw BillingFailure(null, "ACCOUNT_CHANGED")
            Result.success(value)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(BillingFailure.from(error))
        }
    }

    private fun savedGuest(generation: Long): BillingAuth? = tokens.existingPurchaseToken()?.let { BillingAuth(it, true, null, generation) }

    private fun accessibleOrders(owner: BillingAuth): List<BillingAuth> =
        listOfNotNull(owner, if (!owner.guest || owner.session != null) savedGuest(owner.generation) else null,
            if (!owner.guest && owner.session != null) owner.copy(session = null) else null)

    private suspend fun <T> accessibleOrderRequest(block: suspend (BillingAuth) -> T) = request { owner ->
        var missing: HttpException? = null
        for (source in accessibleOrders(owner)) {
            try {
                return@request block(source)
            } catch (error: HttpException) {
                if (error.code() != 404) throw error
                missing = error
            }
        }
        throw checkNotNull(missing)
    }

    private suspend fun orderRequest(block: suspend (BillingAuth) -> PaymentOrder) =
        accessibleOrderRequest { owner -> remember(owner, block(owner)) }

    override suspend fun loadPlansCatalog() = withContext(Dispatchers.IO) {
        try {
            val catalog = api.listPlans(mapOf("X-Purchase-Token" to tokens.purchaseToken()))
            check(catalog.currency == "TOMAN")
            Result.success(PlansCatalogConfig(catalog.currency, catalog.paymentWindowMinutes, catalog.destinationCard.toDomain(),
                catalog.plans.map {
                    CatalogPlan(it.id, PlanCategory.valueOf(it.category), it.titleFa, it.titleEn,
                        it.durationDays, it.dataLimitGb, it.priceToman, it.oldPriceToman, it.tagFa,
                        it.tagEn, it.isPopular, it.isBestValue, it.maxDevices, it.featuresFa, it.featuresEn,
                        it.offerRevision)
                }, catalog.storefront, catalog.paymentMethods.mapNotNull { name ->
                    PaymentMethodType.entries.firstOrNull { it.name == name }
                }.toSet(), catalog.walletEnabled))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(BillingFailure.from(error))
        }
    }

    override suspend fun getAvailablePlans() = loadPlansCatalog().map { catalog ->
        catalog.plans.filter { it.category == PlanCategory.RENEW }.map {
            RenewalPlan(
                id = it.id, titleEn = it.titleEn, titleFa = it.titleFa, durationDays = it.durationDays,
                dataLimitGb = it.dataLimitGb, priceDisplayEn = "${Formatters.formatNumber(it.priceToman, false)} Toman",
                priceDisplayFa = "${Formatters.formatNumber(it.priceToman, true)} تومان",
                isPopular = it.isPopular, badgeEn = it.tagEn, badgeFa = it.tagFa
            )
        }
    }

    override suspend fun createCheckoutSession(planId: String, subscriptionToken: String, callbackUrl: String):
        Result<CheckoutSession> = Result.failure(UnsupportedOperationException("Open Plans for card-to-card checkout"))

    override suspend fun validateDiscountCode(planId: String, code: String) = request { owner ->
        val quote = api.validateDiscountCode(owner.headers(useSubscription = true),
            com.pasarguard.vpn.data.api.ValidateDiscountRequestDto(planId, code))
        DiscountValidationResult(quote.code, quote.valid, quote.discountAmountToman,
            quote.discountPercent, quote.messageFa, quote.messageEn)
    }

    override suspend fun createOrder(
        plan: CatalogPlan, paymentMethod: PaymentMethodType, discountCode: String?, idempotencyKey: String
    ) = request { owner ->
        val scope = checkoutScope(owner, plan.id, paymentMethod, discountCode)
        val checkoutKey = tokens.checkoutRequest(scope, idempotencyKey)
        val order = try {
            api.createOrder(
                owner.headers(useSubscription = true), checkoutKey,
                CreateOrderRequestDto(plan.id, paymentMethod.name, discountCode,
                    plan.priceToman, plan.offerRevision)
            ).toDomain(checkoutKey)
        } catch (error: HttpException) {
            if (error.code() in 400..499 && error.code() !in listOf(401, 403, 408, 425, 429)) {
                tokens.finishCheckoutRequest(scope, checkoutKey)
            }
            throw error
        }
        tokens.finishCheckoutRequest(scope, checkoutKey)
        remember(owner, order)
    }

    private fun checkoutScope(owner: BillingAuth, planId: String, method: PaymentMethodType, discount: String?): String =
        MessageDigest.getInstance("SHA-256")
            .digest(listOf(owner.token, owner.session.orEmpty(), planId, method.name, discount.orEmpty()).joinToString("\u0000").toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    override suspend fun submitCardReceipt(
        orderId: String, payerCardLast4: String, trackingNumber: String, receiptLocalPath: String?
    ) = orderRequest { owner ->
        val reference = normalizedReceiptDigits(trackingNumber)
        val last4 = normalizedReceiptDigits(payerCardLast4)
        if ((reference.isEmpty() && receiptLocalPath == null) ||
            reference.isNotEmpty() && !reference.matches(Regex("[0-9]{4,64}")) ||
            last4.isNotEmpty() && !last4.matches(Regex("[0-9]{4}"))
        ) throw BillingFailure(null, "RECEIPT_DETAILS_REQUIRED")
        val plain = "text/plain".toMediaType()
        val imageBytes = receiptLocalPath?.let { path ->
            val file = File(path).canonicalFile
            val directory = File(context.cacheDir, "receipts").canonicalFile
            if (file.parentFile != directory || !file.isFile || file.length() !in 1L..524_288L)
                throw BillingFailure(null, "INVALID_RECEIPT_IMAGE")
            file.readBytes()
        }
        val attachment = imageBytes?.let {
            MultipartBody.Part.createFormData(
                "receipt_image", "receipt.jpg", it.toRequestBody("image/jpeg".toMediaType())
            )
        }
        try {
            api.uploadOrderReceipt(owner.headers(), orderId, last4.toRequestBody(plain),
                reference.toRequestBody(plain), attachment).toDomain()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (original: Exception) {
            if (!isAmbiguousBillingFailure(original)) throw original
            val current = try {
                api.getOrderStatus(owner.headers(), orderId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw original
            }
            val digest = imageBytes?.let { MessageDigest.getInstance("SHA-256").digest(it) }
                ?.joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (!current.confirmsReceipt(orderId, reference, last4, digest)) throw original
            current.toDomain()
        }
    }

    override suspend fun openGateway(orderId: String) = accessibleOrderRequest { owner ->
        val link = api.openGateway(owner.headers(), orderId).paymentUrl
        validatedTetraPayUrl(link) ?: throw BillingFailure(null, "GATEWAY_LINK_INVALID")
    }

    override suspend fun verifyGateway(orderId: String) = orderRequest { owner ->
        val order = api.verifyGateway(owner.headers(), orderId).toDomain()
        check(order.id == orderId && order.paymentMethod == PaymentMethodType.ONLINE_GATEWAY)
        order
    }

    override suspend fun refreshOrderStatus(orderId: String) = orderRequest { owner ->
        api.getOrderStatus(owner.headers(), orderId).toDomain()
    }

    override suspend fun getPurchasedSubscription(orderId: String) = request { owner ->
        for (source in accessibleOrders(owner).filter { it.guest || it.session != null }) {
            try {
                return@request api.getPurchasedSubscription(source.headers(), orderId).subscriptionUrl
            } catch (error: HttpException) {
                if (error.code() != 404) throw error
            }
        }
        error("Subscription does not belong to this account")
    }

    private fun remember(owner: BillingAuth, order: PaymentOrder): PaymentOrder {
        val active = runCatching { auth(createGuest = false) }.getOrNull() ?: return order
        val allowed = accessibleOrders(active)
        if (owner !in allowed) return order
        orders.update { cache ->
            val known = cache[owner].orEmpty()
            val newest = newestPaymentStatus(known.firstOrNull { it.id == order.id }, order)
            cache.filterKeys { it in allowed } + (owner to (known.filterNot { it.id == order.id } + newest))
        }
        return orders.value[owner]?.firstOrNull { it.id == order.id } ?: order
    }

    private fun visibleOrders(): List<PaymentOrder> {
        val owner = runCatching { auth(createGuest = false) }.getOrNull() ?: return emptyList()
        return accessibleOrders(owner).flatMap { orders.value[it].orEmpty() }.distinctBy { it.id }.sortedByDescending { it.createdAtMs }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeOrders(): Flow<List<PaymentOrder>> = combine(
        orders,
        tokens.billingIdentityChanges.flatMapLatest {
            flow {
                while (true) {
                    emit(Unit)
                    val owner = request { it }.getOrNull()
                    if (owner != null) {
                        for (source in accessibleOrders(owner)) {
                            request { active ->
                                if (active != owner) throw BillingFailure(null, "ACCOUNT_CHANGED")
                                api.listOrders(source.headers()).orders.map { it.toDomain() }
                            }.onSuccess { remote ->
                                if (runCatching { auth(createGuest = false) }.getOrNull() == owner) {
                                    val allowed = accessibleOrders(owner)
                                    orders.update { cached ->
                                        val previous = cached[source].orEmpty().associateBy { it.id }
                                        // A limited page can predate an order just created or opened by ID.
                                        val merged = previous.toMutableMap()
                                        remote.forEach { merged[it.id] = newestPaymentStatus(previous[it.id], it) }
                                        cached.filterKeys { it in allowed } + (source to merged.values.toList())
                                    }
                                }
                            }
                        }
                    }
                    delay(15_000)
                }
            }
        }
    ) { _, _ -> visibleOrders() }

    override fun observeOrderById(orderId: String): Flow<PaymentOrder?> =
        combine(orders, tokens.billingIdentityChanges) { _, _ ->
            visibleOrders().firstOrNull { it.id == orderId }
        }

    override suspend fun getOrderById(orderId: String) = refreshOrderStatus(orderId).getOrNull()

    override suspend fun getActivePendingOrder() = request { owner ->
        api.listOrders(owner.headers()).orders.map { it.toDomain() }
            .firstOrNull { it.status == OrderStatus.AWAITING_RECEIPT || it.status == OrderStatus.PENDING_REVIEW ||
                owner.guest && it.newSubscription && it.status == OrderStatus.APPROVED }
    }.getOrNull()

    override suspend fun simulateOrderStatus(
        orderId: String, targetStatus: OrderStatus, reasonFa: String?, reasonEn: String?
    ): Result<PaymentOrder> = Result.failure(UnsupportedOperationException("Order status is managed by the server"))

    private fun DestinationCardDto.toDomain() =
        DestinationCardInfo(cardNumber, holderNameFa, holderNameEn, bankNameFa, bankNameEn)

    private fun OrderDto.toDomain(key: String = id) = PaymentOrder(
        id = id, idempotencyKey = key, planId = planId, planTitleFa = planTitleFa,
        planTitleEn = planTitleEn, planCategory = PlanCategory.valueOf(planCategory),
        paymentMethod = PaymentMethodType.valueOf(paymentMethod), status = OrderStatus.valueOf(status),
        basePriceToman = basePriceToman, discountCode = discountCode, discountAmountToman = discountAmountToman,
        finalPriceToman = finalPriceToman, destinationCardNumber = destinationCard.cardNumber,
        destinationCardHolderFa = destinationCard.holderNameFa, destinationCardHolderEn = destinationCard.holderNameEn,
        destinationBankFa = destinationCard.bankNameFa, destinationBankEn = destinationCard.bankNameEn,
        payerCardLast4 = payerCardLast4, trackingNumber = trackingNumber,
        rejectionReasonFa = rejectionReasonFa, rejectionReasonEn = rejectionReasonEn,
        createdAtMs = createdAtMs, expiresAtMs = expiresAtMs, submittedAtMs = submittedAtMs, reviewedAtMs = reviewedAtMs,
        newSubscription = newSubscription, activationStatus = activationStatus, activationReadyAtMs = activationReadyAtMs,
        hasReceiptImage = hasReceiptImage, gatewaySandbox = gatewaySandbox,
        verificationState = verificationState
    )
}

internal fun validatedTetraPayUrl(raw: String): String? {
    if (raw.length !in 1..2048 || raw.any { it.isWhitespace() || it.isISOControl() }) return null
    val url = raw.toHttpUrlOrNull() ?: return null
    return url.takeIf {
        it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
            it.fragment == null && it.host in setOf("tetrapay.online", "sandbox.tetra98.com")
    }?.toString()
}
