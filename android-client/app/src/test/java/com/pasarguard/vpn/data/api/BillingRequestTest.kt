package com.pasarguard.vpn.data.api

import com.pasarguard.vpn.domain.model.StorefrontLayout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

import com.pasarguard.vpn.data.repository.validatedTetraPayUrl

class BillingRequestTest {
    @Test
    fun gatewayCatalogDefaultsToCardAndReadsExplicitMethods() {
        val catalog = PlansCatalogResponseDto(
            destinationCard = DestinationCardDto("0000000000000000", "آزمایشی", "Test", "آزمایشی", "Test")
        )
        val oldCatalog = Json.encodeToString(PlansCatalogResponseDto.serializer(), catalog)
        assertFalse(oldCatalog.contains("payment_methods"))
        assertEquals(listOf("CARD_TO_CARD"),
            Json.decodeFromString(PlansCatalogResponseDto.serializer(), oldCatalog).paymentMethods)
        val enabled = oldCatalog.dropLast(1) + ""","payment_methods":["CARD_TO_CARD","ONLINE_GATEWAY"]}"""
        assertEquals(listOf("CARD_TO_CARD", "ONLINE_GATEWAY"),
            Json.decodeFromString(PlansCatalogResponseDto.serializer(), enabled).paymentMethods)
    }

    @Test
    fun onlineCheckoutOnlyOpensAnApprovedProviderOrigin() {
        assertEquals("https://tetrapay.online/pay/example",
            validatedTetraPayUrl("https://tetrapay.online/pay/example"))
        assertEquals("https://sandbox.tetra98.com/pay/example",
            validatedTetraPayUrl("https://sandbox.tetra98.com/pay/example"))
        listOf(
            "http://tetrapay.online/pay/example",
            "https://tetrapay.online.example.test/pay/example",
            "https://example.test/tetrapay.online",
            "https://tetrapay.online@elsewhere.test/pay/example",
            "https://customer@tetrapay.online/pay/example",
            "https://tetrapay.online:8443/pay/example",
            "https://tetrapay.online/pay/example#other",
            "tetrapay.online/pay/example",
            " https://tetrapay.online/pay/example"
        ).forEach { url -> assertEquals(null, validatedTetraPayUrl(url)) }
    }

    @Test
    fun cardPaymentMethodIsIncludedWhenDefaultFieldsAreOmitted() {
        val request = CreateOrderRequestDto("renew_1m_50g", "CARD_TO_CARD")
        val body = Json.encodeToString(CreateOrderRequestDto.serializer(), request)
        val payload = Json.parseToJsonElement(body).jsonObject

        assertEquals("renew_1m_50g", payload["plan_id"]?.jsonPrimitive?.content)
        assertEquals("CARD_TO_CARD", payload["payment_method"]?.jsonPrimitive?.content)
    }

    @Test
    fun checkoutSendsThePriceReviewedByTheCustomer() {
        val request = CreateOrderRequestDto("renew_1m_50g", "WALLET", expectedPriceToman = 125_000L)
        val body = Json.encodeToString(CreateOrderRequestDto.serializer(), request)
        assertEquals("125000", Json.parseToJsonElement(body).jsonObject["expected_price_toman"]?.jsonPrimitive?.content)
    }

    @Test
    fun storefrontConfigurationIsOptionalAndSupportsBothLayouts() {
        val persisted = PlansCatalogResponseDto(
            destinationCard = DestinationCardDto("0000000000000000", "آزمایشی", "Test", "آزمایشی", "Test")
        )
        val oldCatalog = Json.encodeToString(PlansCatalogResponseDto.serializer(), persisted)
        assertFalse(oldCatalog.contains("storefront"))
        assertEquals(StorefrontLayout.LIST,
            Json.decodeFromString(PlansCatalogResponseDto.serializer(), oldCatalog).storefront.layout)

        val configured = oldCatalog.dropLast(1) + ""","storefront":{"layout":"GRID","featured_plan_id":"plan_a","show_compare":false}}"""
        val storefront = Json.decodeFromString(PlansCatalogResponseDto.serializer(), configured).storefront
        assertEquals(StorefrontLayout.GRID, storefront.layout)
        assertEquals("plan_a", storefront.featuredPlanId)
        assertFalse(storefront.showCompare)
    }

    @Test
    fun lostReceiptResponseRequiresConfirmationFromTheSameOrder() {
        val dto = OrderDto(
            id = "PG-TEST",
            status = "PENDING_REVIEW",
            planId = "test",
            planTitleFa = "آزمایشی",
            planTitleEn = "Test",
            planCategory = "RENEW",
            paymentMethod = "CARD_TO_CARD",
            basePriceToman = 100,
            finalPriceToman = 100,
            destinationCard = DestinationCardDto("1234567890123456", "آزمایشی", "Test", "آزمایشی", "Test"),
            payerCardLast4 = "0123",
            trackingNumber = "123456",
            hasReceiptImage = true,
            receiptUploadSha256 = "abc",
            createdAtMs = 1,
            expiresAtMs = 10,
            submittedAtMs = 5
        )
        assertEquals("0123", normalizedReceiptDigits(" ۰١۲٣ "))
        assertTrue(dto.confirmsReceipt("PG-TEST", "123456", "0123", "abc"))
        assertFalse(dto.confirmsReceipt("PG-OTHER", "", "", "abc"))
        assertFalse(dto.confirmsReceipt("PG-TEST", "", "", "def"))
        assertTrue(dto.confirmsReceipt("PG-TEST", "123456", "", null))
        assertFalse(dto.confirmsReceipt("PG-TEST", "999999", "", "abc"))
        assertFalse(dto.copy(submittedAtMs = null).confirmsReceipt("PG-TEST", "", "", "abc"))
        assertFalse(dto.copy(hasReceiptImage = false).confirmsReceipt("PG-TEST", "123456", "0123", "abc"))
    }

    @Test
    fun publicBillingErrorDoesNotExposeRawNetworkMessage() {
        val error = BillingFailure.from(java.io.IOException("https://example.test/secret"))
        assertTrue(error.display(true).contains("اینترنت"))
        assertFalse(error.message.orEmpty().contains("secret"))
    }

}
