package com.pasarguard.vpn.ui.screens.account

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.data.api.Club
import com.pasarguard.vpn.data.api.CustomerApi
import com.pasarguard.vpn.ui.screens.billing.AuroraPass
import com.pasarguard.vpn.ui.screens.billing.PassArt
import kotlinx.coroutines.launch

@Composable
internal fun ClubCard(api: CustomerApi, fa: Boolean, email: String, updateWallet: () -> Unit) = key(email) {
    var data by remember { mutableStateOf<Club?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var entry by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun t(a: String, b: String) = if (fa) a else b
    fun load(action: String = "") {
        if (busy) return
        busy = true
        feedback = ""
        scope.launch {
            try {
                val payload = when (action) {
                    "version" -> com.pasarguard.vpn.BuildConfig.VERSION_CODE.toString()
                    "spin" -> data?.spins.toString()
                    else -> entry.trim()
                }
                data = api.club(action, payload)
                entry = ""
                if (action.isNotEmpty()) feedback = t("انجام شد", "Done")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { feedback = t("نتیجه دریافت نشد. ابتدا تازه‌سازی کنید.", "Refresh to check the result.") }
            finally { busy = false }
        }
    }
    LaunchedEffect(email) { load() }
    val member = data
    if (confirm && member != null) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(t("تبدیل امتیاز", "Redeem points")) },
        text = { Text(t("با ${member.cost} امتیاز یک کد ${member.percent}٪ برای پلن بدون کمپین بگیرید.",
            "Spend ${member.cost} points for ${member.percent}% off a non-sale plan.")) },
        confirmButton = { TextButton(onClick = { confirm = false; load("redeem") }) { Text(t("تأیید", "Confirm")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(t("بازگشت", "Back")) } }
    )
    if (member != null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AuroraPass(art = PassArt.SUBSCRIPTION) {
                Text("DONINO   /   " + member.tier, style = MaterialTheme.typography.titleLarge)
                Text(t("${member.points} امتیاز  ·  ${member.paid} خرید  ·  ${member.invited} دعوت موفق",
                    "${member.points} points · ${member.paid} purchases · ${member.invited} referrals"))
                LinearProgressIndicator(progress = { (member.points.toFloat() / member.cost.coerceAtLeast(1)).coerceIn(0f,1f) },
                    modifier = Modifier.fillMaxWidth())
                if (member.enabled) {
                    Text(t("هر خرید موفق ۱۰۰ و اولین خرید دوست دعوت‌شده ۵۰ امتیاز دارد.",
                        "100 points per purchase and 50 per friend's first purchase."))
                    Button(enabled = !busy && member.codes.isEmpty() && member.points >= member.cost, onClick = { confirm = true }) {
                        Text(t("کد تخفیف · ${member.cost} امتیاز", "Discount · ${member.cost} points"))
                    }
                }
            }
            member.messages.forEach { message ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    SelectionContainer { Text(message, Modifier.fillMaxWidth().padding(16.dp)) }
                }
            }
            member.codes.forEach { code ->
                SelectionContainer { Text(t("کد من · ", "My code · ") + code, style = MaterialTheme.typography.titleMedium) }
            }
            if (member.enabled || member.gifts) {
                OutlinedButton(enabled = !busy, onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                        t("دعوت به دونینو · کد من ", "Join Donino · my code ") + member.invite + "\n" + member.share)
                    context.startActivity(Intent.createChooser(send, null))
                }) { Text(t("دعوت دوستان · ", "Invite · ") + member.invite) }
                if (member.enabled && member.canJoin) {
                    OutlinedTextField(entry, { entry = it.take(24) }, singleLine = true,
                        label = { Text(t("کد معرف پیش از اولین خرید", "Referral before first purchase")) },
                        trailingIcon = { TextButton(enabled = !busy && entry.isNotBlank(), onClick = { load("join") }) {
                            Text(t("ثبت", "Join"))
                        } })
                }
            }
            if (member.gifts) GiftShop(api, fa) { load(); updateWallet() }
            if (member.wheel && member.milestone > 0) {
                RewardDial(member.prize, member.spins)
                val turn = member.paid / member.milestone > member.spins
                Text(t("هر ${member.milestone} خرید یک شانس رایگان · ۱۰، ۲۰، ۳۰ یا ۴۰ امتیاز با احتمال برابر",
                    "Every ${member.milestone} purchases earns one free draw · equal odds of 10, 20, 30 or 40 points"))
                Button(enabled = turn && !busy, onClick = { load("spin") }) {
                    Text(t("دریافت جایزهٔ گردونه", "Claim draw"))
                }
            }
            TextButton(enabled = !busy, onClick = { load(if (member.reported) "forget" else "version") }) {
                Text(if (member.reported) t("حذف گزارش نسخهٔ من", "Delete my version report")
                    else t("ارسال اختیاری شماره نسخه با حساب من", "Report app version with my account"))
            }
            if (member.sessions > 1) OutlinedButton(enabled = !busy, onClick = { load("logoutOthers") }) {
                Text(t("خروج از سایر نشست‌ها (${member.sessions - 1})", "Sign out other sessions (${member.sessions - 1})"))
            }
            if (feedback.isNotBlank()) Text(feedback)
            TextButton(enabled = !busy, onClick = { load() }) { Text(t("تازه‌سازی باشگاه", "Refresh club")) }
        }
    } else if (feedback.isNotBlank()) {
        TextButton(onClick = { load() }) { Text(feedback) }
    }
}

@Composable
internal fun RenewalControl(api: CustomerApi, order: String, fa: Boolean) = key(order) {
    var quote by remember { mutableStateOf<com.pasarguard.vpn.data.api.RenewalChoice?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun t(a: String, b: String) = if (fa) a else b
    fun update(mode: String? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = api.renewalChoice(order, mode, quote)
                quote = if (mode == null) result else null
                message = if (mode == null) "" else t("تنظیمات ذخیره شد.", "Saved.")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                quote = null
                message = t("نتیجه مشخص نیست. وضعیت را دوباره بررسی کنید.", "Please check your renewal settings again.")
            } finally { busy = false }
        }
    }
    TextButton(enabled = !busy, onClick = { update() }) {
        Text(t("یادآوری و تمدید خودکار", "Reminders and auto-renewal"))
    }
    if (message.isNotBlank()) Text(message)
    quote?.let { q ->
        AlertDialog(onDismissRequest = { if (!busy) quote = null },
            title = { Text(t("تمدید اشتراک", "Renewal")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when(q.mode) {
                        "wallet" -> t("فعال · ${q.consented} تومان در هر دوره", "Active · ${q.consented} Toman per cycle")
                        "reminder" -> t("فقط یادآوری", "Reminder only")
                        else -> t("خاموش", "Off")
                    })
                    if (q.wallet && q.price > 0) {
                        Text(t("در ۲۴ ساعت آخر هر دوره، فقط با همین قیمت و شرایط از کیف پول برداشت می‌شود. از همین‌جا لغو کنید. خروج از حساب آن را لغو نمی‌کند.",
                            "Debited in the last 24 hours of each cycle only at these terms. Cancel here. Signing out does not cancel."))
                        Button(enabled = !busy, onClick = { update("wallet") }) {
                            Text(t("فعال‌سازی · ${q.title} · ${q.price} تومان", "Enable · ${q.title} · ${q.price} Toman"))
                        }
                    }
                    OutlinedButton(enabled = !busy, onClick = { update("reminder") }) {
                        Text(t("فقط پیام سه روز قبل در باشگاه", "Club reminder only · 3 days before"))
                    }
                }
            },
            confirmButton = { TextButton(enabled = !busy, onClick = { quote = null }) { Text(t("بستن","Close")) } },
            dismissButton = { if (q.mode != "off") TextButton(enabled = !busy, onClick = { update("off") }) {
                Text(t("لغو تمدید و یادآوری","Disable both"))
            } })
    }
}

@Composable
private fun GiftShop(api: CustomerApi, fa: Boolean, reload: () -> Unit) {
    var offers by remember { mutableStateOf<com.pasarguard.vpn.data.api.Gifts?>(null) }
    var selected by remember { mutableStateOf<com.pasarguard.vpn.data.api.GiftPlan?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val key = remember(code, selected) { java.util.UUID.randomUUID().toString() }
    fun t(a: String, b: String) = if (fa) a else b
    fun runRequest(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try { block() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                notice = t("نتیجه مشخص نیست. قبل از تلاش دوباره کیف پول و پیام‌های باشگاه را بررسی کنید.",
                    "Check your balance and club messages before retrying.")
            } finally { busy = false }
        }
    }
    Button(enabled = !busy, onClick = {
        if (offers != null) offers = null else runRequest { offers = api.gifts() }
    }) { Text(t("خرید اشتراک هدیه", "Gift a subscription")) }
    offers?.let { gifts ->
        Text(t("هر روز یک هدیه برای هر گیرنده. کد دعوت گیرنده را از خودش بگیرید.",
            "One gift per recipient per day. Ask them for their invitation code."))
        OutlinedTextField(code, { code = it.trim().uppercase().take(12) }, singleLine = true,
            label = { Text(t("کد گیرنده", "Recipient code")) })
        gifts.offers.forEach { plan ->
            OutlinedButton(enabled = !busy && gifts.balance >= plan.price && code.matches(Regex("[A-F0-9]{12}")),
                onClick = { selected = plan }) {
                Text(plan.title + " · " + plan.price + t(" تومان", " Toman"))
            }
        }
    }
    selected?.let { plan ->
        AlertDialog(onDismissRequest = { if (!busy) selected = null },
            title = { Text(t("تأیید هدیه", "Confirm gift")) },
            text = { Text(t("برای ${plan.title} مبلغ ${plan.price} تومان از کیف پول شما کم می‌شود. مالک اشتراک و دریافت‌کنندهٔ هر بازپرداخت، حساب $code است. این انتقال برگشت‌پذیر نیست.",
                "Charge ${plan.price} Toman for ${plan.title}. Account $code will own the subscription and any refund. This transfer cannot be undone.")) },
            confirmButton = { Button(enabled = !busy, onClick = {
                runRequest {
                    try {
                        api.gift(code, plan, key)
                        offers = null
                        notice = t("هدیه در حساب گیرنده ثبت شد.", "Gift delivered to the account.")
                        reload()
                    } finally { selected = null }
                }
            }) { Text(t("پرداخت و ارسال", "Pay and send")) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { selected = null }) { Text(t("انصراف", "Cancel")) } })
    }
    if (notice.isNotBlank()) Text(notice)
}
