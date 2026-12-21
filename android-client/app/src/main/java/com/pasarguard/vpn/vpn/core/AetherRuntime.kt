package com.pasarguard.vpn.vpn.core

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AetherProbe {
    data object NotChecked : AetherProbe
    data object Checking : AetherProbe
    data object UnsupportedDevice : AetherProbe
    data object MissingBinary : AetherProbe
    data object Failed : AetherProbe
    data class Ready(val version: String) : AetherProbe
}

/** Checks the embedded executable without starting a tunnel or registering an identity. */
@Singleton
class AetherRuntime @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun probe(): AetherProbe = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext AetherProbe.UnsupportedDevice
        val binary = File(context.applicationInfo.nativeLibraryDir, "libdonino_aether.so")
        if (!binary.canExecute()) return@withContext AetherProbe.MissingBinary

        val process = try {
            ProcessBuilder(binary.absolutePath, "--version").redirectErrorStream(true).start()
        } catch (_: IOException) {
            return@withContext AetherProbe.Failed
        } catch (_: SecurityException) {
            return@withContext AetherProbe.Failed
        }

        try {
            process.outputStream.close()
            if (!process.waitFor(4, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return@withContext AetherProbe.Failed
            }
            val version = process.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(128)
                val count = reader.read(buffer)
                if (count < 1) null else VERSION.matchEntire(String(buffer, 0, count).trim())
                    ?.groupValues?.get(1)
            }
            if (version == null) AetherProbe.Failed else AetherProbe.Ready(version)
        } catch (_: IOException) {
            AetherProbe.Failed
        } finally {
            if (process.isAlive) process.destroyForcibly()
            process.inputStream.close()
            process.errorStream.close()
        }
    }

    private companion object {
        val VERSION = Regex("""aether (\d+\.\d+\.\d+(?:[-+][\w.-]+)?)""")
    }
}
