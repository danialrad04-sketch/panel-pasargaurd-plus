package com.pasarguard.vpn.data.diagnostics

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.domain.model.AppUpdateInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal const val UPDATE_BYTES = "bytes"
internal const val UPDATE_TOTAL = "total"
internal const val UPDATE_VERSION = "release"
internal const val UPDATE_ERROR = "error"
internal const val UPDATE_TAG = "apk:"

private const val BYTE_LIMIT = 150L * 1024 * 1024
private const val UPDATE_WORK = "android-app-update"
private val SHA256 = Regex("[0-9a-f]{64}")
private val RANGE_PATTERN = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)")

internal data class ApkRange(val start: Long, val end: Long, val total: Long) {
    val length: Long get() = end - start + 1
}

internal fun readApkRange(value: String?): ApkRange? {
    val match = value?.let(RANGE_PATTERN::matchEntire) ?: return null
    val (start, end, total) = match.groupValues.drop(1).map { it.toLongOrNull() ?: return null }
    return ApkRange(start, end, total).takeIf { it.start <= it.end && it.end < it.total && it.total <= BYTE_LIMIT }
}

internal class InvalidUpdate(message: String) : IOException(message)

@Singleton
class UpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    // No billing or subscription interceptors and no HTTPS-to-HTTP redirects.
    private val client = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .build()
    private val prefs = context.getSharedPreferences("app-release", Context.MODE_PRIVATE)
    private val work by lazy { WorkManager.getInstance(context) }
    private val transferLock = Mutex()
    private val directory get() = File(context.filesDir, "app-updates")
    private val verified get() = File(directory, "verified")

    val isConfigured: Boolean get() = BuildConfig.BILLING_BASE_URL.isNotBlank()

    fun autoDownloadEnabled(): Boolean = prefs.getBoolean("download_automatically", false)

    fun setAutoDownload(enabled: Boolean) {
        prefs.edit().putBoolean("download_automatically", enabled).apply()
    }

    fun shouldCheckAutomatically(): Boolean {
        val elapsed = System.currentTimeMillis() - prefs.getLong("checked_at", 0)
        return isConfigured && (elapsed < 0 || elapsed >= 6 * 60 * 60 * 1000L)
    }

    fun canPrompt(info: AppUpdateInfo): Boolean {
        if (prefs.getInt("dismissed_build", 0) != info.latestVersionCode) return true
        val elapsed = System.currentTimeMillis() - prefs.getLong("dismissed_at", 0)
        return elapsed < 0 || elapsed >= 24 * 60 * 60 * 1000L
    }

    fun dismiss(info: AppUpdateInfo) {
        prefs.edit().putInt("dismissed_build", info.latestVersionCode)
            .putLong("dismissed_at", System.currentTimeMillis()).apply()
    }

    private fun secureUrl(url: String) = url.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }

    private fun valid(info: AppUpdateInfo): Boolean = info.latestVersionCode > BuildConfig.VERSION_CODE &&
        info.latestVersion.length in 1..48 && info.changelog.length <= 2000 &&
        info.downloadUrl.length <= 1000 && secureUrl(info.downloadUrl) != null &&
        info.sha256?.matches(SHA256) == true && (info.sizeBytes == null || info.sizeBytes in 1..BYTE_LIMIT)

    suspend fun checkForUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val origin = requireNotNull(secureUrl(BuildConfig.BILLING_BASE_URL))
        val bucket = prefs.getInt("rollout", -1).takeIf { it in 0..99 }
            ?: kotlin.random.Random.nextInt(100).also { prefs.edit().putInt("rollout", it).apply() }
        val endpoint = origin.newBuilder().addPathSegments("v1/app/config")
            .addQueryParameter("cohort", bucket.toString())
            .addQueryParameter("platform", "android")
            .addQueryParameter("package_name", context.packageName)
            .addQueryParameter("version_code", BuildConfig.VERSION_CODE.toString())
            .addQueryParameter("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
            .build()
        val request = Request.Builder().url(endpoint).header("Accept", "application/json").build()
        val info = client.newCall(request).execute().use { response ->
            check(response.request.url.isHttps && response.request.url.host == origin.host &&
                response.request.url.port == origin.port && response.isSuccessful)
            if (response.code == 204) return@use null
            val source = checkNotNull(response.body).source()
            check(!source.request(65537)) { "Update record is too large" }
            json.decodeFromString<AppUpdateInfo>(source.readUtf8())
        }
        ensureActive()
        if (info != null && !valid(info)) throw InvalidUpdate("Invalid APK release metadata")
        val edit = prefs.edit().putLong("checked_at", System.currentTimeMillis())
        if (info != null) {
            if (savedUpdate()?.sha256 != info.sha256) edit.remove("work_id")
            edit.putString("candidate", json.encodeToString(AppUpdateInfo.serializer(), info))
        } else {
            edit.remove("candidate").remove("work_id")
        }
        edit.apply()
        info
    }

    fun savedUpdate(): AppUpdateInfo? = prefs.getString("candidate", null)?.let { payload ->
        runCatching { json.decodeFromString<AppUpdateInfo>(payload) }.getOrNull()?.takeIf(::valid)
    }

    fun clearSavedUpdate() {
        prefs.edit().remove("candidate").remove("work_id").apply()
    }

    val downloadState get() = work.getWorkInfosForUniqueWorkFlow(UPDATE_WORK).map { rows ->
        val id = prefs.getString("work_id", null)
        rows.firstOrNull { it.id.toString() == id } ?: rows.firstOrNull { !it.state.isFinished }
    }

    fun enqueue(info: AppUpdateInfo) {
        require(valid(info))
        val payload = json.encodeToString(AppUpdateInfo.serializer(), info)
        val scheduled = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setInputData(workDataOf(UPDATE_VERSION to json.encodeToString(AppUpdateInfo.serializer(), info.copy(changelog = ""))))
            .addTag(UPDATE_TAG + info.sha256)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        prefs.edit().putString("candidate", payload).putString("work_id", scheduled.id.toString())
            .remove("dismissed_build").remove("dismissed_at").apply()
        work.enqueueUniqueWork(UPDATE_WORK, ExistingWorkPolicy.REPLACE, scheduled)
    }

    fun cancelDownload() {
        work.cancelUniqueWork(UPDATE_WORK)
    }

    private fun readyFile(info: AppUpdateInfo): File = File(verified, "${info.sha256}.apk")
    fun hasDownloaded(info: AppUpdateInfo): Boolean = valid(info) && readyFile(info).isFile

    internal suspend fun transfer(info: AppUpdateInfo, progress: suspend (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            transferLock.withLock {
                if (!valid(info)) throw InvalidUpdate("Invalid release metadata")
                val ready = readyFile(info)
                if (ready.isFile) {
                    try {
                        verify(ready, info)
                        return@withLock
                    } catch (error: InvalidUpdate) {
                        ready.delete()
                    }
                }
                check(directory.isDirectory || directory.mkdirs())
                check(verified.isDirectory || verified.mkdirs())
                directory.listFiles()?.filter { it.isFile && it.name.endsWith(".part") && it.name != "${info.sha256}.part" }
                    ?.forEach { it.delete() }
                val partial = File(directory, "${info.sha256}.part")
                try {
                    if (partial.length() > (info.sizeBytes ?: BYTE_LIMIT)) partial.delete()
                    if (!partial.isFile || partial.length() != info.sizeBytes) {
                        var ranges = 0
                        while (!fetch(info, partial, progress)) {
                            ensureActive()
                            if (++ranges >= 48) throw InvalidUpdate("APK server returned too many partial ranges")
                        }
                    }
                    verify(partial, info)
                    ensureActive()
                    if (!partial.renameTo(ready)) throw IOException("Could not stage verified APK")
                    verified.listFiles()?.filter { it.isFile && it != ready }?.forEach { it.delete() }
                } catch (error: InvalidUpdate) {
                    partial.delete()
                    throw error
                }
            }
        }

    private suspend fun fetch(info: AppUpdateInfo, partial: File, progress: suspend (Long, Long) -> Unit): Boolean {
        var offset = partial.length()
        val request = Request.Builder().url(checkNotNull(secureUrl(info.downloadUrl)))
            .header("Accept-Encoding", "identity")
            .apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()
        client.newCall(request).execute().use { response ->
            if (!response.request.url.isHttps) throw InvalidUpdate("APK URL requires HTTPS")
            if (response.code == 416 && offset != 0L) {
                if (response.header("Content-Range") == "bytes */$offset") return true
                partial.delete()
                throw IOException("Resume range unavailable")
            }
            if (response.code in 500..599 || response.code == 429) throw IOException("APK temporarily unavailable")
            if (response.code != 200 && response.code != 206) throw InvalidUpdate("APK download returned HTTP ${response.code}")
            if (response.header("Content-Encoding")?.lowercase() !in listOf(null, "identity")) {
                throw InvalidUpdate("Encoded APK content is unsupported")
            }
            val body = response.body ?: throw IOException("Missing APK data")
            val length = body.contentLength().takeIf { it >= 0 }
            val range = if (response.code == 206) readApkRange(response.header("Content-Range"))
                ?: throw InvalidUpdate("Invalid range") else null
            if (range == null) offset = 0
            else if (range.start != offset || (length != null && length != range.length)) {
                throw InvalidUpdate("Unexpected range")
            }
            val total = info.sizeBytes ?: range?.total ?: length
            if (total != null && (total !in 1..BYTE_LIMIT || range?.total?.let { it != total } == true ||
                (range == null && length != null && total != length))) throw InvalidUpdate("Unexpected APK length")
            val end = range?.let { it.end + 1 } ?: total
            RandomAccessFile(partial, "rw").use { output ->
                if (offset == 0L) output.setLength(0)
                output.seek(offset)
                var lastReported = offset
                progress(offset, total ?: -1)
                val buffer = ByteArray(64 * 1024)
                val input = body.byteStream()
                while (true) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (offset + count > BYTE_LIMIT || (end != null && offset + count > end))
                        throw InvalidUpdate("APK exceeded expected length")
                    output.write(buffer, 0, count)
                    offset += count
                    if (offset - lastReported >= 768 * 1024) {
                        progress(offset, total ?: -1)
                        lastReported = offset
                    }
                }
                if (end != null && offset < end) throw EOFException("Incomplete APK")
            }
            progress(offset, total ?: offset)
            return range == null || offset == range.total
        }
    }

    private suspend fun verify(file: File, info: AppUpdateInfo) {
        if (file.length() !in 1..BYTE_LIMIT || info.sizeBytes?.let { it != file.length() } == true)
            throw InvalidUpdate("Unexpected APK length")
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val count = input.read(bytes)
                if (count < 0) break
                digest.update(bytes, 0, count)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != info.sha256)
            throw InvalidUpdate("APK checksum mismatch")
        if (!sameApp(file, info.latestVersionCode)) throw InvalidUpdate("APK version or signing key mismatch")
    }

    @Suppress("DEPRECATION")
    private fun sameApp(file: File, expectedBuild: Int): Boolean {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val incoming = manager.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        val installed = manager.getPackageInfo(context.packageName, flags)
        val incomingBuild = PackageInfoCompat.getLongVersionCode(incoming)
        val signers = signatures(installed)
        return incoming.packageName == installed.packageName && incomingBuild == expectedBuild.toLong() &&
            incomingBuild > PackageInfoCompat.getLongVersionCode(installed) &&
            signers.isNotEmpty() && signatures(incoming) == signers
    }

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<Signature> =
        if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners.orEmpty().toSet()
        else info.signatures.orEmpty().toSet()

    suspend fun install(info: AppUpdateInfo): Boolean {
        val file = withContext(Dispatchers.IO) {
            transferLock.withLock {
                require(valid(info))
                readyFile(info).also {
                    try {
                        verify(it, info)
                    } catch (error: InvalidUpdate) {
                        it.delete()
                        throw error
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }
}
