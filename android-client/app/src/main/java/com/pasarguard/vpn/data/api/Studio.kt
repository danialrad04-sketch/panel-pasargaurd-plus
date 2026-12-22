package com.pasarguard.vpn.data.api

import kotlinx.serialization.Serializable

@Serializable
data class Story(val title: String, val body: String, val action: String, val label: String,
                 val art: String, val until: Long = 0)

@Serializable
data class Studio(val revision: Long = 0, val stories: List<Story> = emptyList(),
                  val maintenance: String = "", val minimum: Int = 0,
                  val club: Boolean = false, val planner: Boolean = true, val radar: Boolean = true)

@Serializable
data class Club(val tier: String, val paid: Int, val points: Int, val invited: Int,
                val invite: String, val canJoin: Boolean, val cost: Int, val percent: Int,
                val codes: List<String>, val messages: List<String>, val sessions: Int,
                val share: String, val enabled: Boolean)
