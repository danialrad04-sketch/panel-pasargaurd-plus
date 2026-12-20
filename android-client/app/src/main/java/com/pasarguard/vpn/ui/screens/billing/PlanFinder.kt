package com.pasarguard.vpn.ui.screens.billing

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.CatalogPlan
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import com.pasarguard.vpn.util.Formatters
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Device-local bookmarks carry only public catalog IDs, never a quote or subscription token.
private val Context.bookmarks by preferencesDataStore("plan_bookmarks")
private val savedIds = stringSetPreferencesKey("ids")

@Composable
internal fun rememberBookmarks(): Pair<Set<String>, (String) -> Unit> {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val error = stringResource(R.string.finder_save_failed)
    val ids by remember(context) {
        context.bookmarks.data.map { it[savedIds].orEmpty() }
            .catch { if (it is IOException) emit(emptySet()) else throw it }
    }.collectAsStateWithLifecycle(initialValue = emptySet())
    return Pair(ids) { id ->
        scope.launch {
            try {
                context.bookmarks.edit { prefs ->
                    val old = prefs[savedIds].orEmpty()
                    prefs[savedIds] = if (id in old) old - id else old + id
                }
            } catch (_: IOException) {
                android.widget.Toast.makeText(context, error, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}

internal enum class PlanSort(val label: Int) {
    DEFAULT(R.string.finder_default), PRICE(R.string.finder_price),
    DURATION(R.string.finder_duration), VOLUME(R.string.finder_volume),
    DISCOUNT(R.string.finder_discount)
}

private fun String.searchKey(): String = buildString {
    for (c in this@searchKey.lowercase()) append(when (c) {
        'ي', 'ى' -> 'ی'
        'ك' -> 'ک'
        '‌' -> ' '
        else -> c.digitToIntOrNull()?.digitToChar() ?: c
    })
}

internal data class PlanCriteria(
    val query: String = "",
    val price: String = "",
    val devices: String = "",
    val savedOnly: Boolean = false,
    val dealsOnly: Boolean = false,
    val sort: PlanSort = PlanSort.DEFAULT
) {
    fun applyTo(plans: List<CatalogPlan>, favorites: Set<String>): List<CatalogPlan> {
        val budget = price.toLongOrNull() ?: Long.MAX_VALUE
        val minimum = devices.toIntOrNull() ?: 0
        val words = query.searchKey().split(' ').filter(String::isNotBlank)
        val results = plans.filter { p ->
            p.priceToman <= budget && (p.maxDevices ?: 0) >= minimum &&
                (!savedOnly || p.id in favorites) &&
                (!dealsOnly || (p.oldPriceToman ?: 0L) > p.priceToman) &&
                (words.isEmpty() || run {
                    val text = (listOfNotNull(p.titleFa, p.titleEn, p.tagFa, p.tagEn) +
                        p.featuresFa + p.featuresEn).joinToString(" ").searchKey()
                    words.all(text::contains)
                })
        }
        return when (sort) {
            PlanSort.DEFAULT -> results
            PlanSort.PRICE -> results.sortedBy { it.priceToman }
            PlanSort.DURATION -> results.sortedByDescending { it.durationDays }
            PlanSort.VOLUME -> results.sortedByDescending { it.dataLimitGb ?: Int.MAX_VALUE }
            PlanSort.DISCOUNT -> results.sortedByDescending { it.discountPercent ?: 0 }
        }
    }

    companion object {
        val saver = listSaver<PlanCriteria, Any>(
            save = { listOf(it.query, it.price, it.devices, it.savedOnly, it.dealsOnly, it.sort.name) },
            restore = { PlanCriteria(it[0] as String, it[1] as String, it[2] as String,
                it[3] as Boolean, it[4] as Boolean, PlanSort.valueOf(it[5] as String)) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanFinder(
    filter: PlanCriteria,
    count: Int,
    total: Int,
    update: (PlanCriteria) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val digits = LocalPersianDigits.current
    val active = filter != PlanCriteria()
    val motion = if (rememberReduceMotion()) Modifier else Modifier.animateContentSize()
    BillingCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        Column(motion.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Tune, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (expanded) R.string.finder_collapse else R.string.finder_search))
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                Text(stringResource(R.string.finder_count, Formatters.formatNumber(count.toLong(), digits),
                    Formatters.formatNumber(total.toLong(), digits)), style = MaterialTheme.typography.labelMedium)
                if (active) IconButton(onClick = { update(PlanCriteria()) }) {
                    Icon(Icons.Rounded.RestartAlt, stringResource(R.string.finder_reset))
                }
            }
            if (expanded) {
                OutlinedTextField(filter.query, { update(filter.copy(query = it.take(80))) },
                    label = { Text(stringResource(R.string.finder_query)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Rounded.Search, null) })
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable fun number(value: String, label: Int, limit: Int, change: (String) -> Unit) {
                        OutlinedTextField(value, { input ->
                            val clean = input.filter(Char::isDigit).searchKey()
                            if (clean.length <= limit) change(clean)
                        }, label = { Text(stringResource(label)) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.widthIn(min = 142.dp).weight(1f))
                    }
                    number(filter.price, R.string.finder_budget, 12) { update(filter.copy(price = it)) }
                    number(filter.devices, R.string.finder_devices, 4) { update(filter.copy(devices = it)) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    AssistChip(onClick = { menu = true }, label = { Text(stringResource(filter.sort.label)) },
                        leadingIcon = { Icon(Icons.Rounded.Sort, null, Modifier.size(18.dp)) })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        PlanSort.entries.forEach { order ->
                            DropdownMenuItem(text = { Text(stringResource(order.label)) }, onClick = {
                                menu = false
                                update(filter.copy(sort = order))
                            })
                        }
                    }
                }
                FilterChip(filter.savedOnly, { update(filter.copy(savedOnly = !filter.savedOnly)) },
                    label = { Text(stringResource(R.string.finder_saved)) })
                FilterChip(filter.dealsOnly, { update(filter.copy(dealsOnly = !filter.dealsOnly)) },
                    label = { Text(stringResource(R.string.finder_offers)) })
            }
            if (count == 0) {
                Text(stringResource(R.string.finder_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { update(PlanCriteria()) }) { Text(stringResource(R.string.finder_reset)) }
            }
        }
    }
}
