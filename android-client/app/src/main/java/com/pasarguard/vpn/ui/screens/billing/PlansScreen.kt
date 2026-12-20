package com.pasarguard.vpn.ui.screens.billing

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.CatalogPlan
import com.pasarguard.vpn.domain.model.PaymentOrder
import com.pasarguard.vpn.domain.model.PlanCategory
import com.pasarguard.vpn.domain.model.StorefrontConfig
import com.pasarguard.vpn.domain.model.StorefrontLayout
import com.pasarguard.vpn.domain.model.UsageForecastCalculator
import com.pasarguard.vpn.domain.repository.PaymentRepository
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.ui.components.PasarSheetHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlansUiState(
    val isLoading: Boolean = true,
    val plans: List<CatalogPlan> = emptyList(),
    val selectedCategory: PlanCategory = PlanCategory.RENEW,
    val recommendedPlanId: String? = null,
    val activePendingOrder: PaymentOrder? = null,
    val guestCheckout: Boolean = false,
    val language: AppLanguage = AppLanguage.PERSIAN,
    val loadFailed: Boolean = false,
    val storefront: StorefrontConfig = StorefrontConfig()
)

@HiltViewModel
class PlansViewModel @Inject constructor(
    private val paymentRepository: PaymentRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlansUiState())
    val uiState: StateFlow<PlansUiState> = _uiState.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadFailed = false) }
            val settings = settingsRepository.getSnapshot()
            val guestCheckout = subscriptionRepository.getSavedCredentials() == null
            _uiState.update { it.copy(guestCheckout = guestCheckout, language = settings.language) }
            val sub = subscriptionRepository.observeSubscription().firstOrNull()
            val usage = subscriptionRepository.observeUsageHistory().firstOrNull().orEmpty()
            val pending = paymentRepository.getActivePendingOrder()

            paymentRepository.loadPlansCatalog()
                .onSuccess { catalog ->
                    val forecast = UsageForecastCalculator.calculate(sub, usage, catalog.plans)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            plans = catalog.plans,
                            recommendedPlanId = forecast.recommendedPlanId,
                            activePendingOrder = pending,
                            storefront = catalog.storefront,
                            language = settings.language
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            language = settings.language,
                            activePendingOrder = pending,
                            loadFailed = true
                        )
                    }
                }
        }
    }

    fun selectCategory(category: PlanCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansScreen(
    onBack: () -> Unit,
    onSelectPlan: (String) -> Unit,
    onResumeOrder: (String) -> Unit,
    onOpenOrders: () -> Unit,
    viewModel: PlansViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showComparison by rememberSaveable { mutableStateOf(false) }
    val storefront = state.storefront
    val isPersian = state.language == AppLanguage.PERSIAN
    val categories = remember(state.plans, state.guestCheckout) {
        PlanCategory.entries.filter { category ->
            (!state.guestCheckout || category == PlanCategory.RENEW) &&
                state.plans.any { it.category == category }
        }
    }
    val activeCategory = state.selectedCategory.takeIf { it in categories } ?: categories.firstOrNull()
    val (favorites, toggleFavorite) = rememberBookmarks()
    var filter by rememberSaveable(stateSaver = PlanCriteria.saver) { mutableStateOf(PlanCriteria()) }
    val categoryPlans = remember(state.plans, activeCategory) { state.plans.filter { it.category == activeCategory } }
    val visiblePlans = remember(categoryPlans, filter, favorites) { filter.applyTo(categoryPlans, favorites) }
    val featured = if (filter.sort != PlanSort.DEFAULT) null else {
        visiblePlans.firstOrNull { it.id == storefront.featuredPlanId }
            ?: visiblePlans.firstOrNull { !state.guestCheckout && it.id == state.recommendedPlanId }
            ?: visiblePlans.firstOrNull { it.isPopular }
    }
    val otherPlans = visiblePlans.filter { it.id != featured?.id }
    val canCompare = storefront.showCompare && visiblePlans.size >= 2 && !state.isLoading && !state.loadFailed

    BillingPage(
        title = stringResource(R.string.storefront_navigation_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = onOpenOrders) {
                Icon(Icons.AutoMirrored.Rounded.ReceiptLong, stringResource(R.string.orders_title))
            }
            IconButton(onClick = viewModel::reload, enabled = !state.isLoading) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.storefront_reload))
            }
        }
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val useGrid = storefront.layout == StorefrontLayout.GRID &&
                maxWidth >= 364.dp && LocalDensity.current.fontScale <= 1.15f
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (useGrid) 2 else 1),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "storefront-hero", span = { GridItemSpan(maxLineSpan) }) {
                    StorefrontHero(storefront, isPersian, state.guestCheckout)
                }
                state.activePendingOrder?.let { pending ->
                    item(key = "pending-order", span = { GridItemSpan(maxLineSpan) }) {
                        StorefrontPendingOrder(pending, isPersian, onResume = { onResumeOrder(pending.id) })
                    }
                }
                when {
                    state.isLoading -> item(key = "storefront-loading", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.loadFailed -> item(key = "storefront-error", span = { GridItemSpan(maxLineSpan) }) {
                        BillingError(
                            stringResource(
                                if (state.guestCheckout) R.string.purchase_unavailable else R.string.plans_error_title
                            ),
                            onRetry = viewModel::reload
                        )
                    }
                    categoryPlans.isEmpty() -> item(key = "storefront-empty", span = { GridItemSpan(maxLineSpan) }) {
                        BillingCard(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.storefront_no_plans), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.storefront_no_plans_description),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        if (categories.size > 1) {
                            item(key = "storefront-categories", span = { GridItemSpan(maxLineSpan) }) {
                                androidx.compose.foundation.layout.Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    categories.forEach { category ->
                                        BillingFilter(
                                            selected = category == activeCategory,
                                            label = { Text(stringResource(category.label())) },
                                            onClick = { viewModel.selectCategory(category) }
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "plan-finder", span = { GridItemSpan(maxLineSpan) }) {
                            PlanFinder(filter, visiblePlans.size, categoryPlans.size) { filter = it }
                        }
                        if (canCompare) {
                            item(key = "storefront-compare", span = { GridItemSpan(maxLineSpan) }) {
                                OutlinedButton(onClick = { showComparison = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.plans_compare))
                                }
                            }
                        }
                        if (featured != null) {
                            item(key = "offer:${featured.id}", span = { GridItemSpan(maxLineSpan) }) {
                                StorefrontPlanCard(
                                    plan = featured,
                                    isPersian = isPersian,
                                    featured = true,
                                    recommended = !state.guestCheckout && featured.id == state.recommendedPlanId,
                                    compact = false,
                                    showUnitPrices = storefront.showUnitPrices,
                                    favorite = featured.id in favorites,
                                    onFavorite = { toggleFavorite(featured.id) },
                                    onChoose = { onSelectPlan(featured.id) }
                                )
                            }
                        }
                        if (otherPlans.isNotEmpty()) {
                            item(key = "storefront-list-title", span = { GridItemSpan(maxLineSpan) }) {
                                BillingSectionTitle(stringResource(
                                    if (featured == null) R.string.storefront_all_plans else R.string.storefront_other_plans
                                ))
                            }
                        }
                        items(otherPlans, key = { "plan:${it.id}" }) { plan ->
                            StorefrontPlanCard(
                                plan = plan,
                                isPersian = isPersian,
                                featured = false,
                                recommended = !state.guestCheckout && plan.id == state.recommendedPlanId,
                                compact = useGrid,
                                showUnitPrices = storefront.showUnitPrices,
                                favorite = plan.id in favorites,
                                onFavorite = { toggleFavorite(plan.id) },
                                onChoose = { onSelectPlan(plan.id) }
                            )
                        }
                    }
                }
                if (!state.isLoading && !state.loadFailed && storefront.faq.isNotEmpty()) {
                    item(key = "storefront-faq-title", span = { GridItemSpan(maxLineSpan) }) {
                        BillingSectionTitle(stringResource(R.string.storefront_faq))
                    }
                    items(
                        count = storefront.faq.size,
                        key = { "faq:$it" },
                        span = { GridItemSpan(maxLineSpan) }
                    ) { index ->
                        val entry = storefront.faq[index]
                        StorefrontFaqItem(
                            question = storefrontText(entry.questionFa, entry.questionEn, isPersian),
                            answer = storefrontText(entry.answerFa, entry.answerEn, isPersian)
                        )
                    }
                }
            }
        }
    }

    if (showComparison && canCompare) {
        ModalBottomSheet(onDismissRequest = { showComparison = false }, dragHandle = { PasarSheetHandle() }) {
            StorefrontComparison(
                plans = visiblePlans,
                isPersian = isPersian,
                showUnitPrices = storefront.showUnitPrices,
                onChoose = { id ->
                    showComparison = false
                    onSelectPlan(id)
                }
            )
        }
    }
}

@StringRes
private fun PlanCategory.label(): Int = when (this) {
    PlanCategory.RENEW -> R.string.plans_cat_renew
    PlanCategory.UPGRADE -> R.string.plans_cat_upgrade
    PlanCategory.EXTRA_TRAFFIC -> R.string.plans_cat_extra_traffic
    PlanCategory.EXTRA_DAYS -> R.string.plans_cat_extra_days
}
