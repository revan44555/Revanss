package com.revanss.app

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.revanss.app.analysis.ApkArchiveInspector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Resumable APK inspection job. Runs the bounded read-only inspector off the
 * main thread, reports inspection steps as WorkManager progress and publishes
 * the full report through [ApkScanResultHolder] on success. A new scan request
 * replaces this work, which cancels the previous job.
 */
class ApkScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uriString = inputData.getString(KEY_URI) ?: return Result.failure()
        val uri = Uri.parse(uriString)
        return try {
            val report = withContext(Dispatchers.IO) {
                applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                    ApkArchiveInspector().inspectWithProgress(
                        input,
                        cancellationCheck = { ensureActive() },
                        progressCheck = { step ->
                            runBlocking {
                                setProgressAsync(
                                    Data.Builder().putString(KEY_STEP, step.name).build()
                                )
                            }
                        }
                    )
                } ?: error("The selected APK could not be opened.")
            }
            ApkScanResultHolder.publish(id, report)
            Result.success(
                Data.Builder().putBoolean(KEY_LIKELY_APK, report.isLikelyApk).build()
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(
                Data.Builder().putString(KEY_ERROR, error.message ?: "APK inspection failed.").build()
            )
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "apk-scan"
        const val KEY_URI = "uri"
        const val KEY_STEP = "step"
        const val KEY_LIKELY_APK = "likelyApk"
        const val KEY_ERROR = "error"
    }
}
