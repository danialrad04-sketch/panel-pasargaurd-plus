package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.PlanCategory
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import com.pasarguard.vpn.util.Formatters

private val Champagne = Color(0xFFF3D4A5)
private val BronzeInk = Color(0xFF362318)

@Composable
internal fun PremiumShortcut(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, shape).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(33.dp).background(Color(0xFF402C24), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.StarOutline, null, Modifier.size(19.dp), tint = Champagne)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.premium_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.premium_shortcut_hint), style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PremiumScreen(
    onBack: () -> Unit,
    onPlans: () -> Unit,
    onPlan: (String) -> Unit,
    onOrders: () -> Unit,
    onResumeOrder: (String) -> Unit,
    viewModel: PlansViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val plans = remember(state.plans) { state.plans.filter { it.category == PlanCategory.RENEW } }
    val featured = plans.firstOrNull { it.id == state.storefront.featuredPlanId }
        ?: plans.firstOrNull { it.isPopular } ?: plans.minByOrNull { it.priceToman }
    val isPersian = state.language == AppLanguage.PERSIAN
    val digits = LocalPersianDigits.current
    BillingPage(title = stringResource(R.string.premium_title), onBack = onBack, actions = {
        IconButton(onClick = onOrders) {
            Icon(Icons.AutoMirrored.Rounded.ReceiptLong, stringResource(R.string.orders_title))
        }
    }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(17.dp)) {
            PremiumHero(onPlans)
            state.activePendingOrder?.let { order ->
                StorefrontPendingOrder(order, isPersian, onResume = { onResumeOrder(order.id) })
            }
            val cheapest = plans.minOfOrNull { it.priceToman }
            when {
                state.isLoading -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(23.dp), strokeWidth = 2.dp)
                }
                state.loadFailed -> BillingError(stringResource(R.string.plans_error_title), onRetry = viewModel::reload)
                featured != null && cheapest != null -> BillingCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.premium_plan_heading), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge)
                        if (cheapest < featured.priceToman) {
                            Text(stringResource(R.string.premium_starting_price,
                                Formatters.formatNumber(cheapest, digits), stringResource(R.string.currency_toman)),
                                color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider(color = scheme.outlineVariant)
                        Text(if (isPersian) featured.titleFa else featured.titleEn,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        val details = listOfNotNull(planDuration(featured), planData(featured),
                            planDevices(featured)?.let { stringResource(R.string.premium_devices, it) })
                        if (details.isNotEmpty()) FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            details.forEach { detail ->
                                Text(detail, Modifier.background(scheme.surfaceContainerHigh, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                    color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Text(stringResource(R.string.storefront_price, Formatters.formatNumber(featured.priceToman, digits),
                            stringResource(R.string.currency_toman)), style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(onClick = { onPlan(featured.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.premium_view_plan))
                        }
                    }
                }
                else -> Text(stringResource(R.string.storefront_no_plans_description),
                    color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.premium_purchase_heading), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                PremiumDetail(R.string.premium_activate_title, R.string.premium_activate_body)
                PremiumDetail(R.string.premium_payment_title, R.string.premium_payment_body)
                PremiumDetail(R.string.premium_manage_title, R.string.premium_manage_body)
            }
        }
    }
}

@Composable
private fun PremiumHero(onPlans: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF201719))
        .border(1.dp, Color(0xFF785B4D), shape)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.95f)) {
            Image(painterResource(R.drawable.donino_premium_pass), null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, Color.Transparent, Color(0xFF201719))
            )))
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.premium_hero_title), Modifier.semantics { heading() },
                color = Color(0xFFFFF8EE), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.premium_hero_body), color = Color(0xFFE5D0C6),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onPlans, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Champagne, contentColor = BronzeInk)) {
                Text(stringResource(R.string.premium_see_plans), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun PremiumDetail(title: Int, body: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    val scheme = MaterialTheme.colorScheme
    val stateLabel = stringResource(if (open) R.string.premium_expanded else R.string.premium_collapsed)
    val motion = !rememberReduceMotion()
    Column(Modifier.fillMaxWidth().clip(shape).background(scheme.surfaceContainer)
        .then(if (motion) Modifier.animateContentSize() else Modifier)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 49.dp).semantics { stateDescription = stateLabel }
                .clickable(role = Role.Button) { open = !open }.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = if (open) 180f else 0f })
        }
        if (open) Text(stringResource(body), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
