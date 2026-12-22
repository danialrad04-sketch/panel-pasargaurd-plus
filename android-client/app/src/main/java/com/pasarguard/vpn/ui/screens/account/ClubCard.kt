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
internal fun ClubCard(api: CustomerApi, fa: Boolean, email: String) = key(email) {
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
                data = api.club(action, entry.trim())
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
                    Button(enabled = !busy && member.points >= member.cost, onClick = { confirm = true }) {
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
            if (member.enabled) {
                OutlinedButton(enabled = !busy, onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                        t("دعوت به دونینو · کد من ", "Join Donino · my code ") + member.invite + "\n" + member.share)
                    context.startActivity(Intent.createChooser(send, null))
                }) { Text(t("دعوت دوستان · ", "Invite · ") + member.invite) }
                if (member.canJoin) {
                    OutlinedTextField(entry, { entry = it.take(24) }, singleLine = true,
                        label = { Text(t("کد معرف پیش از اولین خرید", "Referral before first purchase")) },
                        trailingIcon = { TextButton(enabled = !busy && entry.isNotBlank(), onClick = { load("join") }) {
                            Text(t("ثبت", "Join"))
                        } })
                }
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
