package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

import com.pasarguard.vpn.ui.navigation.crystalShared
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.IconToggleButton
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.CatalogPlan
import com.pasarguard.vpn.domain.model.OrderStatus
import com.pasarguard.vpn.domain.model.PaymentOrder
import com.pasarguard.vpn.domain.model.StorefrontConfig
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.util.Formatters

internal fun storefrontText(farsi: String, english: String, isPersian: Boolean): String =
    if (isPersian) farsi.ifBlank { english } else english.ifBlank { farsi }

@Composable
internal fun StorefrontHero(config: StorefrontConfig, isPersian: Boolean, guest: Boolean) {
    val title = storefrontText(config.titleFa, config.titleEn, isPersian).ifBlank {
        stringResource(if (guest) R.string.purchase_new_subscription else R.string.storefront_renew_title)
    }
    val subtitle = storefrontText(config.subtitleFa, config.subtitleEn, isPersian).ifBlank {
        stringResource(R.string.storefront_hero_subtitle)
    }
    val campaignTitle = storefrontText(config.bannerTitleFa, config.bannerTitleEn, isPersian)
    val campaignBody = storefrontText(config.bannerBodyFa, config.bannerBodyEn, isPersian)
    AuroraPass {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = .14f)) {
                Icon(Icons.Rounded.ShoppingBag, null, Modifier.padding(12.dp).size(24.dp), tint = Color.White)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = BrandConfig.orangeSoft)
            }
        }
        if (campaignTitle.isNotBlank() || campaignBody.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(15.dp),
                color = BrandConfig.cobaltSoft.copy(alpha = .35f),
                contentColor = BrandConfig.cobalt
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (campaignTitle.isNotBlank()) {
                        Text(campaignTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    if (campaignBody.isNotBlank()) {
                        Text(campaignBody, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun StorefrontPendingOrder(order: PaymentOrder, isPersian: Boolean, onResume: () -> Unit) {
    val ink = PasarGuardTheme.colors.statusWarning
    BillingCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.PendingActions, null, tint = ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val title = if (order.newSubscription && order.status == OrderStatus.APPROVED) {
                    R.string.purchase_activate
                } else R.string.plans_resume_order_title
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = ink)
                Text(storefrontText(order.planTitleFa, order.planTitleEn, isPersian),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = onResume, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.plans_resume_cta))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorefrontPlanCard(
    plan: CatalogPlan,
    isPersian: Boolean,
    featured: Boolean,
    recommended: Boolean,
    compact: Boolean,
    showUnitPrices: Boolean,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onChoose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val accent = if (featured) BrandConfig.orange else scheme.primary
    val primaryInk = if (featured) Color.White else scheme.onSurface
    val secondaryInk = if (featured) BrandConfig.orangeSoft else scheme.onSurfaceVariant
    val favoriteScale = remember(plan.id) { Animatable(1f) }
    val reduceMotion = rememberReduceMotion()
    var wasFavorite by remember(plan.id) { mutableStateOf(favorite) }
    LaunchedEffect(favorite, reduceMotion) {
        val justAdded = favorite && !wasFavorite
        wasFavorite = favorite
        favoriteScale.snapTo(1f)
        if (justAdded && !reduceMotion) {
            favoriteScale.animateTo(1.24f, tween(115))
            favoriteScale.animateTo(1f, tween(145))
        }
    }
    val data = planData(plan)
    val duration = planDuration(plan)
    val devices = planDevices(plan)
    val badge = storefrontText(plan.tagFa.orEmpty(), plan.tagEn.orEmpty(), isPersian).takeIf { it.isNotBlank() }
    val discount = plan.discountPercent?.takeIf { it > 0 }
    val features = if (isPersian) plan.featuresFa.ifEmpty { plan.featuresEn } else plan.featuresEn.ifEmpty { plan.featuresFa }
    val content: @Composable ColumnScope.() -> Unit = {
        PlanLandscape(plan.id, plan.durationDays.toInt())
        val featureLabel = when {
            featured && recommended -> R.string.plans_recommended_for_you
            featured -> R.string.storefront_featured
            recommended -> R.string.plans_recommended_for_you
            plan.isBestValue && badge == null -> R.string.storefront_best_value
            plan.isPopular && badge == null -> R.string.storefront_popular
            else -> null
        }
        if (featureLabel != null || badge != null || discount != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                featureLabel?.let { StorefrontBadge(stringResource(it), accent) }
                badge?.let { StorefrontBadge(it, accent) }
                discount?.let {
                    StorefrontBadge(
                        stringResource(R.string.storefront_discount, displayNumber(it.toLong())),
                        if (featured) BrandConfig.orangeSoft else colors.statusDanger
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val title = storefrontText(plan.titleFa, plan.titleEn, isPersian)
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                color = primaryInk
            )
            IconToggleButton(checked = favorite, onCheckedChange = { onFavorite() }) {
                Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    stringResource(if (favorite) R.string.finder_remove else R.string.finder_add, title),
                    modifier = Modifier.graphicsLayer {
                        scaleX = favoriteScale.value
                        scaleY = scaleX
                    },
                    tint = if (favorite) accent else secondaryInk)
            }
        }
        if (data != null || duration != null || devices != null) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                data?.let { StorefrontMetric(Icons.Rounded.Storage, stringResource(R.string.compare_data), it, accent, primaryInk, secondaryInk) }
                duration?.let { StorefrontMetric(Icons.Rounded.Timelapse, stringResource(R.string.compare_duration), it, accent, primaryInk, secondaryInk) }
                devices?.let { StorefrontMetric(Icons.Rounded.Devices, stringResource(R.string.compare_devices), it, accent, primaryInk, secondaryInk) }
            }
        }
        if (features.isNotEmpty()) {
            var expanded by rememberSaveable(plan.id) { mutableStateOf(false) }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                (if (expanded) features else features.take(2)).forEach { feature ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Check, null, Modifier.padding(top = 2.dp).size(16.dp), tint = accent)
                        Text(feature, style = MaterialTheme.typography.bodySmall, color = secondaryInk)
                    }
                }
                if (features.size > 2) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(stringResource(if (expanded) R.string.storefront_hide_details else R.string.storefront_show_details))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        com.pasarguard.vpn.ui.components.TicketSeam(accent)
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                displayPrice(plan.priceToman),
                style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                color = primaryInk,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            plan.oldPriceToman?.takeIf { it > plan.priceToman }?.let {
                Text(
                    displayPrice(it),
                    style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.LineThrough),
                    color = secondaryInk,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
        }
        plan.oldPriceToman?.takeIf { it > plan.priceToman }?.let {
            Text(stringResource(R.string.finder_saving, displayPrice(it - plan.priceToman)),
                style = MaterialTheme.typography.labelMedium, color = accent)
        }
        if (showUnitPrices) {
            val perGb = plan.pricePerGbToman?.takeIf { it > 0 }
            val perDay = plan.pricePerDayToman?.takeIf { it > 0 }
            if (perGb != null || perDay != null) {
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    perGb?.let { Text(stringResource(R.string.storefront_price_per_gb, displayPrice(it)), color = secondaryInk, style = MaterialTheme.typography.labelSmall) }
                    perDay?.let { Text(stringResource(R.string.storefront_price_per_day, displayPrice(it)), color = secondaryInk, style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (featured) {
            BillingButton(
                text = stringResource(R.string.plans_choose_cta), onClick = onChoose,
                leadingIcon = Icons.AutoMirrored.Rounded.ArrowForward, modifier = Modifier.fillMaxWidth()
            )
        } else {
            OutlinedButton(onClick = onChoose, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.plans_choose_cta))
            }
        }
    }
    val surface = Modifier.crystalShared("plan-" + plan.id)
        .crystalPress(if (featured) 28.dp else 24.dp, accent)
    if (featured) {
        AuroraPass(surface, PassArt.OFFER, content)
    } else {
        BillingCard(
            modifier = surface.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(if (compact) 12.dp else 16.dp),
            content = content
        )
    }
}

@Composable
private fun StorefrontMetric(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    primaryInk: Color,
    secondaryInk: Color
) {
    Surface(shape = RoundedCornerShape(14.dp), color = accent.copy(alpha = .10f)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp), tint = accent)
            Column {
                Text(value, style = MaterialTheme.typography.labelLarge, color = primaryInk)
                Text(label, style = MaterialTheme.typography.labelSmall, color = secondaryInk)
            }
        }
    }
}

@Composable
private fun StorefrontBadge(label: String, accent: Color) {
    Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = .13f)) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

@Composable
internal fun StorefrontFaqItem(question: String, answer: String) {
    var expanded by rememberSaveable(question, answer) { mutableStateOf(false) }
    BillingCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text(question, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                stringResource(if (expanded) R.string.storefront_hide_answer else R.string.storefront_show_answer))
        }
        if (expanded) {
            Text(answer, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun StorefrontComparison(
    plans: List<CatalogPlan>,
    isPersian: Boolean,
    showUnitPrices: Boolean,
    onChoose: (String) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxVolume = plans.maxOfOrNull { it.dataLimitGb ?: 0 }?.coerceAtLeast(1) ?: 1
        val maxDays = plans.maxOfOrNull { it.durationDays }?.coerceAtLeast(1) ?: 1
        val maxDevices = plans.maxOfOrNull { it.maxDevices ?: 0 }?.coerceAtLeast(1) ?: 1
        val cardWidth = (maxWidth * .66f).coerceIn(180.dp, 280.dp)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.plans_compare), Modifier.padding(horizontal = 18.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(plans, key = { it.id }) { plan ->
                    val accent = MaterialTheme.colorScheme.primary
                    BillingCard(Modifier.width(cardWidth).crystalPress(20.dp, accent), contentPadding = PaddingValues(14.dp)) {
                        Text(storefrontText(plan.titleFa, plan.titleEn, isPersian),
                            style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(displayPrice(plan.priceToman), color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleLarge)
                        HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        ComparisonMetric(stringResource(R.string.compare_data), planData(plan))
                        ComparisonTrack((plan.dataLimitGb ?: maxVolume).toFloat() / maxVolume, accent)
                        ComparisonMetric(stringResource(R.string.compare_duration), planDuration(plan))
                        ComparisonTrack(plan.durationDays.toFloat() / maxDays, accent)
                        ComparisonMetric(stringResource(R.string.compare_devices), planDevices(plan))
                        ComparisonTrack((plan.maxDevices ?: 0).toFloat() / maxDevices, accent)
                        if (showUnitPrices) {
                            ComparisonMetric(
                                stringResource(R.string.compare_per_gb),
                                plan.pricePerGbToman?.takeIf { it > 0 }?.let { displayPrice(it) }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { onChoose(plan.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.plans_choose_cta))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonMetric(label: String, value: String?) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        Text(value ?: stringResource(R.string.storefront_not_included), Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun planData(plan: CatalogPlan): String? {
    val limit = plan.dataLimitGb ?: return stringResource(R.string.home_unlimited)
    return limit.takeIf { it > 0 }?.let { stringResource(R.string.storefront_gb, displayNumber(it.toLong())) }
}

@Composable
internal fun planDuration(plan: CatalogPlan): String? = plan.durationDays.takeIf { it > 0 }?.let {
    stringResource(R.string.storefront_days, displayNumber(it.toLong()))
}

@Composable
internal fun planDevices(plan: CatalogPlan): String? =
    plan.maxDevices?.let { displayNumber(it.toLong()) }

@Composable
private fun displayPrice(value: Long): String =
    stringResource(R.string.storefront_price, displayNumber(value), stringResource(R.string.currency_toman))

@Composable
private fun displayNumber(value: Long): String = Formatters.formatNumber(value, LocalPersianDigits.current)
