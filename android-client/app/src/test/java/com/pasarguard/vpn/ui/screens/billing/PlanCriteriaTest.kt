package com.pasarguard.vpn.ui.screens.billing

import com.pasarguard.vpn.domain.model.CatalogPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanCriteriaTest {
    private val regular = CatalogPlan("a", titleFa = "بسته یک", titleEn = "Starter", dataLimitGb = 10,
        priceToman = 50000, maxDevices = 1)
    private val offer = CatalogPlan("b", titleFa = "بسته ۲۰", titleEn = "Unlimited", tagFa = "تخفیف ویژه",
        priceToman = 90000, oldPriceToman = 120000, maxDevices = 3, offerRevision = "revision")
    private val all = listOf(regular, offer)

    @Test fun discountAndFavoritesPreserveOffer() {
        val filter = PlanCriteria("ويژه 20", "۹۰۰۰۰", "۳", savedOnly = true, dealsOnly = true)
        assertEquals(listOf(offer), filter.applyTo(all, setOf("b")))
        assertEquals(emptyList<CatalogPlan>(), filter.applyTo(all, setOf("a")))
        assertEquals(emptyList<CatalogPlan>(), filter.copy(price = "89999").applyTo(all, setOf("b")))
    }

    @Test fun sortAndResetKeepCatalogOrderIntact() {
        assertEquals(listOf(offer, regular), PlanCriteria(sort = PlanSort.VOLUME).applyTo(all, emptySet()))
        assertEquals(all, PlanCriteria(sort = PlanSort.PRICE).applyTo(all.reversed(), emptySet()))
        assertEquals(all, PlanCriteria().applyTo(all, emptySet()))
    }
}
