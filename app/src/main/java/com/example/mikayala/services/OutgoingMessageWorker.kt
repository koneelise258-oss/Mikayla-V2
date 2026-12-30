package com.example.mikayala.services

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.mikayala.data.SupabaseService
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.util.NotificationHelper
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class OutgoingMessageWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    companion object {
        private const val KEY_ID = "messageId"
        private const val KEY_COUPLE = "coupleId"
        private const val KEY_READ_IDS = "readIds"
        private const val KEY_NOTIF = "notifId"
        private const val MAX_ATTEMPTS = 15

        fun enqueue(
            context: Context,
            messageId: String,
            coupleId: String = "",
            readIds: List<String> = emptyList(),
            notifId: Int = 0
        ) {
            val request = OneTimeWorkRequestBuilder<OutgoingMessageWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_ID to messageId,
                        KEY_COUPLE to coupleId,
                        KEY_READ_IDS to readIds.toTypedArray(),
                        KEY_NOTIF to notifId
                    )
                )
                .apply {
                    // Avant Android 12, un travail « expedited » exige getForegroundInfo() : inutile ici
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    }
                }
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork("send_$messageId", ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID).orEmpty()
        if (id.isBlank()) return Result.success()
        val notifId = inputData.getInt(KEY_NOTIF, 0)
        val repo = MikayalaRepository.getInstance(applicationContext)
        val ok = try {
            repo.deliverQueuedMessage(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

        if (ok) {
            val coupleId = inputData.getString(KEY_COUPLE).orEmpty()
            val readIds = inputData.getStringArray(KEY_READ_IDS)?.toList().orEmpty()
            if (coupleId.isNotBlank() && readIds.isNotEmpty() && repo.userSettings.value.readReceiptsEnabled) {
                try {
                    SupabaseService.getInstance().markMessagesReadIds(coupleId, readIds)
                } catch (_: Exception) {
                }
            }
            // Ne pas retirer la notification si un nouveau message est arrivé entre-temps
            if (notifId != 0 && NotificationHelper.pendingChatLines(applicationContext).isEmpty()) {
                NotificationManagerCompat.from(applicationContext).cancel(notifId)
            }
            return Result.success()
        }
        if (runAttemptCount + 1 >= MAX_ATTEMPTS) {
            if (notifId != 0) {
                NotificationHelper.showReplyStatus(
                    applicationContext,
                    notifId,
                    "Réponse non envoyée",
                    "Ouvre Mikayla pour la renvoyer."
                )
            }
            return Result.failure() // le message reste « pending » : l'application le renverra
        }
        return Result.retry()
    }
}
