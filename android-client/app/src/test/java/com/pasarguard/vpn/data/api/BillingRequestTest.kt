package com.pasarguard.vpn.data.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingRequestTest {
    @Test
    fun cardPaymentMethodIsIncludedWhenDefaultFieldsAreOmitted() {
        val request = CreateOrderRequestDto("renew_1m_50g", "CARD_TO_CARD")
        val body = Json.encodeToString(CreateOrderRequestDto.serializer(), request)
        val payload = Json.parseToJsonElement(body).jsonObject

        assertEquals("renew_1m_50g", payload["plan_id"]?.jsonPrimitive?.content)
        assertEquals("CARD_TO_CARD", payload["payment_method"]?.jsonPrimitive?.content)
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
