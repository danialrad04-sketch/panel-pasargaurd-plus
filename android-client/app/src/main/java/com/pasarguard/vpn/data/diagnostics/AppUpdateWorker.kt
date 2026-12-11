package com.pasarguard.vpn.data.diagnostics

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pasarguard.vpn.domain.model.AppUpdateInfo
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import java.io.IOException

@HiltWorker
class AppUpdateWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val checker: UpdateChecker,
    private val json: Json
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        return try {
            val payload = requireNotNull(inputData.getString(UPDATE_VERSION))
            checker.transfer(json.decodeFromString<AppUpdateInfo>(payload)) { received, total ->
                setProgress(workDataOf(UPDATE_BYTES to received, UPDATE_TOTAL to total))
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: InvalidUpdate) {
            Result.failure(workDataOf(UPDATE_ERROR to "invalid"))
        } catch (_: IOException) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (runAttemptCount < 2) Result.retry() else Result.failure(workDataOf(UPDATE_ERROR to "network"))
        } catch (_: Exception) {
            Result.failure(workDataOf(UPDATE_ERROR to "failure"))
        }
    }
}
