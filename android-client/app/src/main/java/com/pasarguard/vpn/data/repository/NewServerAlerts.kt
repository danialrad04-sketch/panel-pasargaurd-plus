package com.pasarguard.vpn.data.repository

import android.content.Context
import com.pasarguard.vpn.data.db.ServerEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun pendingServerIds(previous: Collection<ServerEntity>, current: List<ServerEntity>, pending: Set<String>): Set<String> {
    fun ServerEntity.endpoint() = address.trim().trim('[', ']').trimEnd('.').lowercase() to port
    val old = previous.filter { it.groupName != "Manual" && !it.id.startsWith("community-") }
    if (old.isEmpty()) return emptySet()
    val known = old.mapTo(hashSetOf()) { it.endpoint() }
    val unseen = old.filter { it.id in pending }.mapTo(hashSetOf()) { it.endpoint() }
    return current.distinctBy { it.endpoint() }
        .filter { it.endpoint() !in known || it.endpoint() in unseen }
        .mapTo(linkedSetOf()) { it.id }
}

@Singleton
class NewServerAlerts @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("new-servers", Context.MODE_PRIVATE)
    private val ids = MutableStateFlow(prefs.getStringSet("pending", null).orEmpty().toSet())
    val pending = ids.asStateFlow()
    private val highlights = MutableStateFlow(ids.value)
    val recent = highlights.asStateFlow()

    @Synchronized
    fun synced(previous: Collection<ServerEntity>, current: List<ServerEntity>) {
        val next = pendingServerIds(previous, current, ids.value)
        highlights.value = next + highlights.value.intersect(current.mapTo(hashSetOf()) { it.id })
        save(next)
    }

    @Synchronized
    fun dismiss(shown: Set<String>) = save(ids.value - shown)

    @Synchronized
    fun reset() {
        highlights.value = emptySet()
        save(emptySet())
    }

    private fun save(next: Set<String>) {
        if (next == ids.value) return
        prefs.edit().putStringSet("pending", next).apply()
        ids.value = next
    }
}
