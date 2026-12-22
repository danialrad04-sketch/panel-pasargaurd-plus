package com.pasarguard.vpn.data.api

import kotlinx.serialization.Serializable

@Serializable
data class Story(val title: String, val body: String, val action: String, val label: String,
                 val art: String, val poster: String = "", val until: Long = 0)

@Serializable
data class Studio(val palette: String = "", val revision: Long = 0, val stories: List<Story> = emptyList(),
                  val maintenance: String = "", val minimum: Int = 0,
                  val club: Boolean = false, val planner: Boolean = true, val radar: Boolean = true)

@Serializable
data class Club(val tier: String, val paid: Int, val points: Int, val invited: Int,
                val invite: String, val canJoin: Boolean, val cost: Int, val percent: Int,
                val codes: List<String>, val messages: List<String>, val sessions: Int,
                val share: String, val enabled: Boolean, val gifts: Boolean = false,
                val prize: Int = 0, val wheel: Boolean = false, val spins: Int = 0, val milestone: Int = 3, val reported: Boolean = false)

@Serializable
data class RenewalChoice(val mode: String, val consented: Long = 0, val price: Long = 0,
                         val title: String = "", val revision: String = "", val wallet: Boolean = false)

@Serializable
data class GiftPlan(val id: String, val title: String, val price: Long, val revision: String)

@Serializable
data class Gifts(val balance: Long, val offers: List<GiftPlan>)
