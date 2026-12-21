package com.pasarguard.vpn.data.repository

import androidx.room.withTransaction
import com.pasarguard.vpn.data.db.PasarGuardDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import android.content.Context
import com.pasarguard.vpn.data.api.PasarGuardApi
import com.pasarguard.vpn.data.db.ServerDao
import com.pasarguard.vpn.data.db.ServerEntity
import com.pasarguard.vpn.data.db.SubscriptionDao
import com.pasarguard.vpn.data.db.SubscriptionEntity
import com.pasarguard.vpn.data.db.SubscriptionProfileDao
import com.pasarguard.vpn.data.db.SubscriptionProfileEntity
import com.pasarguard.vpn.data.db.UsageDao
import com.pasarguard.vpn.data.db.UsagePointEntity
import com.pasarguard.vpn.data.local.SecureTokenStore
import com.pasarguard.vpn.data.parser.ProxyLinkParser
import com.pasarguard.vpn.data.parser.SubscriptionHeaderParser
import com.pasarguard.vpn.domain.model.SubscriptionCredentials
import com.pasarguard.vpn.domain.model.SubscriptionFormatStrategy
import com.pasarguard.vpn.domain.model.SubscriptionHeadersMeta
import com.pasarguard.vpn.domain.model.SubscriptionInfo
import com.pasarguard.vpn.domain.model.SubscriptionProfile
import com.pasarguard.vpn.domain.model.SubscriptionStatus
import com.pasarguard.vpn.domain.model.UsagePoint
import com.pasarguard.vpn.domain.model.VpnServer
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.domain.usecase.ParseSubscriptionInputUseCase
import com.pasarguard.vpn.util.SanitizedLogBuffer
import com.pasarguard.vpn.worker.SubscriptionSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SubscriptionRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: PasarGuardApi,
    private val parser: ProxyLinkParser,
    private val headerParser: SubscriptionHeaderParser,
    private val parseInput: ParseSubscriptionInputUseCase,
    private val tokenStore: SecureTokenStore,
    private val settingsRepository: SettingsRepository,
    private val database: PasarGuardDatabase,
    private val alerts: NewServerAlerts,
    private val subscriptionDao: SubscriptionDao,
    private val profileDao: SubscriptionProfileDao,
    private val serverDao: ServerDao,
    private val usageDao: UsageDao,
    private val logBuffer: SanitizedLogBuffer
) : SubscriptionRepository {

    private val mutationLock = Mutex()

    private suspend fun <T> updateSubscription(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutationLock.withLock { block() } }

    private inline fun <T> attempt(operation: () -> T): Result<T> = try {
        Result.success(operation())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    override fun observeSubscription(): Flow<SubscriptionInfo?> =
        subscriptionDao.observeSubscription().map { it?.toDomain() }

    override fun observeUsageHistory(): Flow<List<UsagePoint>> =
        usageDao.observeUsage().map { list ->
            list.map { UsagePoint(periodStart = it.periodStart, bytes = it.bytes) }
        }

    override fun observeProfiles(): Flow<List<SubscriptionProfile>> =
        profileDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun getSavedCredentials(): SubscriptionCredentials? = tokenStore.getCredentials()

    override suspend fun validateAndSaveSubscription(
        credentials: SubscriptionCredentials,
        requireServers: Boolean
    ): Result<SubscriptionInfo> = updateSubscription {
        fetchAndPersist(credentials, requireServers = requireServers, saveCredentials = true) { info ->
            ensureProfileEntry(
                url = credentials.fullSubscriptionUrl,
                title = info.profileTitle ?: info.username,
                supportUrl = info.supportUrl,
                webPageUrl = info.profileWebPageUrl,
                announce = info.announce,
                intervalHours = info.suggestedUpdateIntervalHours
            )
        }
    }

    override suspend fun addProfile(
        name: String,
        rawUrl: String,
        colorHex: Long
    ): Result<SubscriptionProfile> = updateSubscription {
        val creds = parseInput(rawUrl).getOrElse { return@updateSubscription Result.failure(it) }
        val profile = SubscriptionProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { creds.token.take(10) },
            subscriptionUrl = creds.fullSubscriptionUrl,
            colorHex = colorHex,
            isActive = false
        )
        profileDao.upsert(profile)
        logBuffer.info("Profiles", "Added profile '${profile.name}'")
        Result.success(profile.toDomain())
    }

    override suspend fun switchProfile(profileId: String): Result<SubscriptionInfo> = updateSubscription {
        val profile = profileDao.getById(profileId)
            ?: return@updateSubscription Result.failure(IllegalArgumentException("Profile not found"))
        val creds = parseInput(profile.subscriptionUrl)
            .getOrElse { return@updateSubscription Result.failure(it) }

        fetchAndPersist(creds, groupLabel = profile.name, requireServers = true, saveCredentials = true) { info ->
            profileDao.setActive(profileId)
            profileDao.upsert(
                profile.copy(
                    isActive = true,
                    supportUrl = info.supportUrl ?: profile.supportUrl,
                    webPageUrl = info.profileWebPageUrl ?: profile.webPageUrl,
                    announce = info.announce ?: profile.announce,
                    updateIntervalHours = info.suggestedUpdateIntervalHours ?: profile.updateIntervalHours,
                    lastSyncedEpochMs = System.currentTimeMillis()
                )
            )
            logBuffer.info("Profiles", "Switched active profile to '${profile.name}'")
        }
    }

    override suspend fun deleteProfile(profileId: String) = updateSubscription {
        profileDao.deleteById(profileId)
        logBuffer.info("Profiles", "Removed profile")
    }

    override suspend fun syncSubscription(): Result<SubscriptionInfo> = updateSubscription {
        val credentials = tokenStore.getCredentials()
            ?: return@updateSubscription Result.failure(IllegalStateException("NOT_LOGGED_IN"))
        val activeProfile = profileDao.getAll().firstOrNull { it.isActive }
        fetchAndPersist(credentials, groupLabel = activeProfile?.name ?: "Subscription") { info ->
            if (activeProfile != null) {
                profileDao.upsert(
                    activeProfile.copy(
                        supportUrl = info.supportUrl ?: activeProfile.supportUrl,
                        webPageUrl = info.profileWebPageUrl ?: activeProfile.webPageUrl,
                        announce = info.announce ?: activeProfile.announce,
                        updateIntervalHours = info.suggestedUpdateIntervalHours ?: activeProfile.updateIntervalHours,
                        lastSyncedEpochMs = System.currentTimeMillis()
                    )
                )
            } else {
                ensureProfileEntry(
                    url = credentials.fullSubscriptionUrl,
                    title = info.profileTitle ?: info.username,
                    supportUrl = info.supportUrl,
                    webPageUrl = info.profileWebPageUrl,
                    announce = info.announce,
                    intervalHours = info.suggestedUpdateIntervalHours
                )
            }
        }
    }

    override suspend fun clearSession() = updateSubscription {
        withContext(NonCancellable) {
            database.withTransaction {
                subscriptionDao.clear()
                profileDao.clearAll()
                serverDao.clearAll()
                usageDao.clearAll()
            }
            alerts.reset()
            tokenStore.clear()
        }
    }

    private suspend fun ensureProfileEntry(
        url: String,
        title: String,
        supportUrl: String?,
        webPageUrl: String?,
        announce: String?,
        intervalHours: Int?
    ) {
        val existing = profileDao.getAll().firstOrNull { it.subscriptionUrl == url }
        val id = existing?.id ?: UUID.randomUUID().toString()
        profileDao.upsert(
            SubscriptionProfileEntity(
                id = id,
                name = existing?.name ?: title,
                subscriptionUrl = url,
                colorHex = existing?.colorHex ?: 0xFF06B6D4L,
                isActive = true,
                supportUrl = supportUrl,
                webPageUrl = webPageUrl,
                announce = announce,
                updateIntervalHours = intervalHours,
                lastSyncedEpochMs = System.currentTimeMillis()
            )
        )
        profileDao.setActive(id)
    }

    private suspend fun fetchAndPersist(
        credentials: SubscriptionCredentials,
        groupLabel: String = "Subscription",
        requireServers: Boolean = false,
        saveCredentials: Boolean = false,
        updateProfile: suspend (SubscriptionInfo) -> Unit
    ): Result<SubscriptionInfo> = attempt {
        val baseSubUrl = credentials.fullSubscriptionUrl
        val nowMs = System.currentTimeMillis()
        val settings = settingsRepository.getSnapshot()
        val strategy = settings.subscriptionFormatStrategy

        val collectedHeaders = LinkedHashMap<String, String>()

        val infoResponse = attempt { api.getSubscriptionInfo("$baseSubUrl/info") }.getOrNull()
        val infoDto = infoResponse?.takeIf { it.isSuccessful }?.body()
        infoResponse?.headers()?.let { hdrs ->
            for (name in hdrs.names()) {
                hdrs[name]?.let { collectedHeaders[name] = it }
            }
        }

        var parsedServers: List<VpnServer> = emptyList()
        var headerUserInfo: com.pasarguard.vpn.data.parser.SubscriptionHeaderUserInfo? = null

        if (strategy == SubscriptionFormatStrategy.PREFER_XRAY_JSON) {
            for (suffix in listOf("xray", "v2ray-json")) {
                val resp = attempt { api.getClientSubscription("$baseSubUrl/$suffix") }.getOrNull()
                if (resp != null && resp.isSuccessful) {
                    for (name in resp.headers().names()) {
                        resp.headers()[name]?.let { collectedHeaders[name] = it }
                    }
                    val bodyStr = resp.body()?.string().orEmpty()
                    val jsonServers = parser.parseXrayJsonSubscription(bodyStr)
                    if (jsonServers.isNotEmpty()) {
                        parsedServers = jsonServers
                        headerUserInfo = parser.parseSubscriptionUserInfoHeader(
                            resp.headers()["subscription-userinfo"]
                        )
                        logBuffer.info("Sync", "Loaded ${jsonServers.size} servers from panel Xray-JSON ($suffix)")
                        break
                    }
                }
            }
        }

        if (parsedServers.isEmpty()) {
            val rawResp = attempt { api.getRawLinks("$baseSubUrl/raw") }.getOrNull()
            if (rawResp != null && rawResp.isSuccessful) {
                for (name in rawResp.headers().names()) {
                    rawResp.headers()[name]?.let { collectedHeaders[name] = it }
                }
                val links = rawResp.body()?.links.orEmpty()
                parsedServers = parser.parseLinks(links)
                if (parsedServers.isNotEmpty()) {
                    logBuffer.info("Sync", "Loaded ${parsedServers.size} servers from /raw links")
                }
            }
        }

        if (parsedServers.isEmpty()) {
            val base64Resp = api.getBase64Subscription(baseSubUrl)
            if (!base64Resp.isSuccessful && infoDto == null) {
                throw IOException("HTTP ${base64Resp.code()}: Unable to fetch PasarGuard subscription")
            }
            for (name in base64Resp.headers().names()) {
                base64Resp.headers()[name]?.let { collectedHeaders[name] = it }
            }
            headerUserInfo = headerUserInfo ?: parser.parseSubscriptionUserInfoHeader(
                base64Resp.headers()["subscription-userinfo"]
            )
            val rawBody = base64Resp.body()?.string().orEmpty()
            parsedServers = parser.parseSubscriptionPayload(rawBody)
            logBuffer.info("Sync", "Loaded ${parsedServers.size} servers from Base64 subscription")
        }

        if (requireServers && parsedServers.isEmpty()) {
            throw IOException("The new subscription does not contain usable server configurations yet")
        }
        if (infoDto == null && parsedServers.isEmpty() && headerUserInfo == null) {
            throw IOException("Subscription returned no metadata or proxy links")
        }

        val headersMeta: SubscriptionHeadersMeta = headerParser.parseMetadata(collectedHeaders)
        headersMeta.updateIntervalHours?.let { suggestedHours ->
            if (settings.autoRefreshIntervalHours > 0) {
                SubscriptionSyncWorker.schedule(context, suggestedHours.toLong())
            }
        }

        val entity = SubscriptionEntity(
            singletonId = 1,
            username = infoDto?.username?.ifBlank { credentials.token.take(12) }
                ?: headersMeta.profileTitle
                ?: credentials.token.take(12),
            status = infoDto?.status ?: "active",
            usedTrafficBytes = infoDto?.usedTraffic
                ?: ((headerUserInfo?.upload ?: 0L) + (headerUserInfo?.download ?: 0L)),
            lifetimeUsedTrafficBytes = infoDto?.lifetimeUsedTraffic
                ?: infoDto?.usedTraffic
                ?: ((headerUserInfo?.upload ?: 0L) + (headerUserInfo?.download ?: 0L)),
            dataLimitBytes = infoDto?.dataLimit ?: headerUserInfo?.total,
            resetStrategy = infoDto?.dataLimitResetStrategy ?: "no_reset",
            expireEpochSeconds = infoDto?.expire ?: headerUserInfo?.expire,
            onHoldDurationSeconds = infoDto?.onHoldExpireDuration,
            hwidLimit = infoDto?.hwidLimit,
            subscriptionUrl = credentials.fullSubscriptionUrl,
            subUpdatedAt = infoDto?.subUpdatedAt,
            lastSyncedEpochMs = nowMs,
            profileTitle = headersMeta.profileTitle,
            supportUrl = headersMeta.supportUrl,
            profileWebPageUrl = headersMeta.profileWebPageUrl,
            announce = headersMeta.announce,
            suggestedUpdateIntervalHours = headersMeta.updateIntervalHours
        )
        val usagePoints = attempt {
            val response = api.getSubscriptionUsage("$baseSubUrl/usage")
            if (!response.isSuccessful) null else response.body()?.stats?.values?.flatten().orEmpty().map {
                UsagePointEntity(periodStart = it.periodStart, bytes = it.totalTraffic)
            }
        }.getOrNull()
        val info = entity.toDomain()
        currentCoroutineContext().ensureActive()
        // Once persistence starts, finish the local commit and credential write together.
        withContext(NonCancellable) {
            var changes: Pair<Collection<ServerEntity>, List<ServerEntity>>? = null
            database.withTransaction {
                subscriptionDao.upsert(entity)

                // Preserve Manual-imported servers + existing favorites & latency metrics
                if (parsedServers.isNotEmpty()) {
                    val existingById = serverDao.getAll().associateBy { it.id }
                    val merged = parsedServers.mapIndexed { index, srv ->
                        val prev = existingById[srv.id]
                        ServerEntity(
                            id = srv.id,
                            name = srv.name,
                            protocol = srv.protocol.name,
                            address = srv.address,
                            port = srv.port,
                            countryCode = srv.countryCode,
                            flagEmoji = srv.flagEmoji,
                            rawUri = srv.rawUri,
                            rawXrayConfigJson = srv.rawXrayConfigJson,
                            pingMs = prev?.pingMs,
                            minPingMs = prev?.minPingMs,
                            maxPingMs = prev?.maxPingMs,
                            jitterMs = prev?.jitterMs ?: 0,
                            packetLossPct = prev?.packetLossPct ?: 0,
                            stabilityScore = prev?.stabilityScore ?: 0,
                            isFavorite = prev?.isFavorite ?: false,
                            groupName = groupLabel,
                            sortOrder = index
                        )
                    }
                    serverDao.clearNonManual()
                    serverDao.insertAll(merged)
                    changes = existingById.values to merged
                }

                if (usagePoints != null || saveCredentials) {
                    usageDao.clearAll()
                    usageDao.insertAll(usagePoints.orEmpty())
                }
                updateProfile(info)
            }
            if (saveCredentials) {
                alerts.reset()
                tokenStore.saveCredentials(credentials)
            } else {
                changes?.let { (previous, current) -> alerts.synced(previous, current) }
            }
        }
        info
    }

    private fun SubscriptionEntity.toDomain() = SubscriptionInfo(
        username = username,
        status = SubscriptionStatus.fromRaw(status),
        usedTrafficBytes = usedTrafficBytes,
        lifetimeUsedTrafficBytes = lifetimeUsedTrafficBytes,
        dataLimitBytes = dataLimitBytes,
        resetStrategy = resetStrategy,
        expireEpochSeconds = expireEpochSeconds,
        onHoldDurationSeconds = onHoldDurationSeconds,
        hwidLimit = hwidLimit,
        subscriptionUrl = subscriptionUrl,
        subUpdatedAt = subUpdatedAt,
        lastSyncedEpochMs = lastSyncedEpochMs,
        profileTitle = profileTitle,
        supportUrl = supportUrl,
        profileWebPageUrl = profileWebPageUrl,
        announce = announce,
        suggestedUpdateIntervalHours = suggestedUpdateIntervalHours
    )

    private fun SubscriptionProfileEntity.toDomain() = SubscriptionProfile(
        id = id,
        name = name,
        subscriptionUrl = subscriptionUrl,
        colorHex = colorHex,
        isActive = isActive,
        supportUrl = supportUrl,
        webPageUrl = webPageUrl,
        announce = announce,
        updateIntervalHours = updateIntervalHours,
        lastSyncedEpochMs = lastSyncedEpochMs
    )
}
