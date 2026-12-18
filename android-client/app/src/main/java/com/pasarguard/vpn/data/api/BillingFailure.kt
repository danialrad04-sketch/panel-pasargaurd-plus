package com.pasarguard.vpn.data.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import java.io.IOException

/** Only allowlisted messages leave the billing transport. Responses can contain sensitive data. */
class BillingFailure internal constructor(
    val httpStatus: Int?,
    private val code: String?
) : Exception(messageFor(httpStatus, code).second) {
    val offerChanged: Boolean get() = code == "PRICE_CHANGED" || code == "OFFER_CHANGED"

    fun display(persian: Boolean): String =
        messageFor(httpStatus, code).let { if (persian) it.first else it.second }

    companion object {
        internal fun from(error: Exception): BillingFailure {
            if (error is BillingFailure) return error
            if (error is HttpException) {
                val response = error.response()?.errorBody()
                val code = runCatching {
                    response?.use { body ->
                        val source = body.source()
                        source.request(4097)
                        if (source.buffer.size > 4096) null else
                            Json.parseToJsonElement(source.readUtf8()).jsonObject["detail"]?.jsonPrimitive?.content
                    }
                }.getOrNull()
                return BillingFailure(error.code(), code)
            }
            return BillingFailure(null, when (error) {
                is IOException -> "NETWORK"
                is SerializationException -> "RESPONSE"
                else -> null
            })
        }

        private fun messageFor(status: Int?, code: String?): Pair<String, String> = when (code) {
            "RECEIPT_ALREADY_USED" -> "این رسید برای سفارش دیگری ثبت شده است." to
                "This receipt is already attached to another order."
            "RECEIPT_CONFLICT" -> "اطلاعات رسید با رسید ثبت‌شده فرق دارد. سفارش را دوباره بررسی کنید." to
                "The receipt differs from the one on file. Refresh the order and review it."
            "RECEIPT_DETAILS_REQUIRED" -> "شمارهٔ پیگیری یا عکس معتبر رسید را وارد کنید." to
                "Enter a valid reference or attach a receipt."
            "INVALID_RECEIPT_IMAGE", "RECEIPT_TOO_LARGE" -> "عکس رسید قابل ارسال نیست. عکس را دوباره انتخاب کنید." to
                "The receipt image could not be uploaded. Select the image again."
            "PAYMENT_WINDOW_EXPIRED", "ORDER_CLOSED" -> "مهلت این سفارش تمام شده یا سفارش بسته شده است." to
                "This order is closed or the payment window has expired."
            "OFFER_CHANGED" -> "شرایط پلن تغییر کرده است. قبل از ادامه جزئیات را دوباره بررسی کنید." to
                "The plan terms changed. Review the details before continuing."
            "GATEWAY_LINK_INVALID" -> "نشانی درگاه قابل تأیید نیست. دوباره تلاش کنید." to
                "The payment page address could not be verified. Try again."
            "GATEWAY_LINK_CLOSED" -> "مهلت این لینک تمام شده است. اگر پرداخت کرده‌اید، وضعیت را بررسی کنید." to
                "This payment link has expired. If you already paid, check its status."
            "GATEWAY_PAYMENT_MISMATCH" -> "اطلاعات دریافتی با سفارش همخوانی ندارد. اگر پرداخت انجام شده، با پشتیبانی تماس بگیرید." to
                "The payment does not match the order. If you paid, contact support."
            "GATEWAY_RETRY" -> "درگاه در حال پردازش درخواست است. چند ثانیه صبر کنید و دوباره تلاش کنید." to
                "The gateway is processing a request. Wait a few seconds and try again."
            "GATEWAY_UNAVAILABLE", "GATEWAY_INVALID_RESULT" -> "ارتباط با درگاه پرداخت برقرار نشد. دوباره تلاش کنید." to
                "The payment gateway is unavailable. Try again."
            "PRICE_CHANGED" -> "قیمت پلن تغییر کرده است. قبل از ادامه مبلغ را دوباره بررسی کنید." to
                "The plan price changed. Review the amount before continuing."
            "INSUFFICIENT_WALLET" -> "موجودی کیف پول کافی نیست." to "Your wallet balance is too low."
            "BILLING_CONFIG" -> "نشانی امن سرویس پرداخت برای این نسخه تنظیم نشده است." to
                "A secure billing address is missing from this build."
            "FOREIGN_SUBSCRIPTION" -> "برای تمدید، اشتراک صادرشده از پنل دُنینو را انتخاب کنید." to
                "Select a subscription issued by Donino to renew it."
            "ACCOUNT_CHANGED" -> "حساب فعال تغییر کرد. سفارش را دوباره باز کنید." to
                "The active account changed. Open the order again."
            "NETWORK" -> "ارتباط با سرویس پرداخت برقرار نشد. اتصال اینترنت را بررسی و دوباره امتحان کنید." to
                "Billing could not be reached. Check the connection and try again."
            "RESPONSE" -> "پاسخ سرویس پرداخت قابل خواندن نیست." to "Billing returned an unreadable response."
            else -> when (status ?: 0) {
                401, 403 -> "دسترسی این حساب به سفارش تأیید نشد." to
                    "This account could not be verified for the order."
                404 -> "سفارش یا پلن در این حساب پیدا نشد." to "The order or plan is unavailable for this account."
                409 -> "وضعیت سفارش تغییر کرده است. سفارش را تازه‌سازی کنید." to
                    "The order status has changed. Refresh the order."
                413 -> "حجم عکس رسید بیش از حد مجاز است." to "The receipt image is too large."
                429 -> "تعداد درخواست‌ها زیاد است. کمی صبر کنید و دوباره امتحان کنید." to
                    "Too many requests. Wait a moment and try again."
                in 500..599 -> "سرویس پرداخت موقتاً در دسترس نیست. کمی بعد دوباره امتحان کنید." to
                    "Billing is temporarily unavailable. Try again shortly."
                else -> "عملیات پرداخت تکمیل نشد. سفارش را بررسی و دوباره تلاش کنید." to
                    "The payment action did not finish. Check the order and try again."
            }
        }
    }
}

internal fun isAmbiguousBillingFailure(error: Exception): Boolean =
    error is IOException || error is SerializationException ||
        error is HttpException && (error.code() == 408 || error.code() >= 500)

internal fun normalizedReceiptDigits(value: String): String =
    value.trim().map { char ->
        when (char) {
            in '۰'..'۹' -> '0' + (char - '۰')
            in '٠'..'٩' -> '0' + (char - '٠')
            else -> char
        }
    }.joinToString("")

internal fun OrderDto.confirmsReceipt(orderId: String, reference: String, cardLast4: String, imageSha256: String?): Boolean {
    if (id != orderId || status !in listOf("PENDING_REVIEW", "APPROVED") || submittedAtMs == null) return false
    return (reference.isEmpty() || trackingNumber == reference) &&
        (cardLast4.isEmpty() || payerCardLast4 == cardLast4) &&
        (imageSha256 == null || hasReceiptImage && imageSha256 == receiptUploadSha256)
}
