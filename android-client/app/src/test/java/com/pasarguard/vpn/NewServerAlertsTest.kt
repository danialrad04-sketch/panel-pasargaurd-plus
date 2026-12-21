package com.pasarguard.vpn

import com.pasarguard.vpn.data.db.ServerEntity
import com.pasarguard.vpn.data.repository.pendingServerIds
import org.junit.Assert.assertEquals
import org.junit.Test

class NewServerAlertsTest {
    private val old = ServerEntity("old", "Alpha", "VLESS", "a.example", 443, "", "", "",
        pingMs = null, isFavorite = false, sortOrder = 0)
    private val hosts = listOf(old, old.copy(id = "b", address = "b.example"), old.copy(id = "c", address = "c.example"))

    @Test fun firstImportAndManualCopiesDoNotTrigger() {
        assertEquals(emptySet<String>(), pendingServerIds(emptyList(), hosts, emptySet()))
        assertEquals(emptySet<String>(), pendingServerIds(listOf(old.copy(groupName = "Manual")), hosts, emptySet()))
    }

    @Test fun groupsTwoHostsAndKeepsOnlyUnseenEndpointsAcrossSyncs() {
        val added = pendingServerIds(listOf(old), hosts + old.copy(id = "alias", address = "A.EXAMPLE."), emptySet())
        assertEquals(setOf("b", "c"), added)
        assertEquals(added, pendingServerIds(hosts, hosts.reversed(), added))
        assertEquals(setOf("c"), pendingServerIds(hosts, hosts, added - "b"))
        assertEquals(emptySet<String>(), pendingServerIds(hosts, hosts, emptySet()))
        assertEquals(emptySet<String>(), pendingServerIds(hosts, listOf(old), added))
    }
}
