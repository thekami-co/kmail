package com.kmail.thekami.data.outbox

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kmail.thekami.MainActivity
import com.kmail.thekami.R
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.RemoteFolder
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Messages written now and sent later. The finished message is kept on the phone and a background job
 * sends it at the chosen time. The phone must be on and online then, otherwise it is sent as soon as it is.
 */
@Singleton
class ScheduledSends @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    enum class Status { QUEUED, SENDING, FAILED, UNCERTAIN }

    data class Item(
        val id: String,
        val accountId: String,
        val from: String,
        val recipients: List<String>,
        val atMillis: Long,
        val status: Status = Status.QUEUED,
        val attempt: String? = null,
    )

    private val prefs = context.getSharedPreferences("kmail_scheduled", Context.MODE_PRIVATE)
    private val dir get() = File(context.filesDir, "scheduled").also { it.mkdirs() }
    private val mutex = Mutex()

    val recoverable = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map {
        withContext(Dispatchers.IO) {
            prefs.all.keys.mapNotNull(::load).filter { it.status.canRecover }.sortedByDescending { it.atMillis }
        }
    }

    suspend fun schedule(
        accountId: String,
        from: String,
        recipients: List<String>,
        raw: ByteArray,
        atMillis: Long,
    ): String? = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            val id = UUID.randomUUID().toString().replace("-", "")
            try {
                FileOutputStream(File(dir, "$id.eml")).use {
                    it.write(raw)
                    it.fd.sync()
                }
                enqueue(Item(id, accountId, from, recipients, atMillis), atMillis)
                id
            } catch (_: Exception) {
                runCatching { remove(id) }
                null
            }
        }
    }

    private fun enqueue(item: Item, whenMillis: Long) {
        val attempt = UUID.randomUUID().toString()
        val request = OneTimeWorkRequestBuilder<ScheduledSendWorker>()
            .setInitialDelay((whenMillis - System.currentTimeMillis()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to item.id, "attempt" to attempt))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // Never replace a running worker. Only the matching attempt may claim this message.
        WorkManager.getInstance(context)
            .enqueueUniqueWork("scheduled-${item.id}-$attempt", ExistingWorkPolicy.KEEP, request)
            .result.get()
        // The caller holds the same mutex the worker needs to claim this attempt. Publish the
        // new state after enqueue so an interrupted retry leaves the old copy recoverable.
        write(item.copy(status = Status.QUEUED, attempt = attempt))
    }

    suspend fun retry(id: String): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            val item = load(id)?.takeIf { it.status.canRecover } ?: return@withLock false
            if (!File(dir, "$id.eml").isFile) return@withLock false
            try {
                enqueue(item, System.currentTimeMillis())
                true
            } catch (_: Exception) {
                runCatching { write(item) }
                false
            }
        }
    }

    suspend fun discard(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (load(id)?.status?.canRecover != true) return@withLock false
            runCatching { remove(id) }.isSuccess
        }
    }

    suspend fun export(id: String, uri: android.net.Uri): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (load(id)?.status?.canRecover != true) return@withLock false
            runCatching {
                File(dir, "$id.eml").inputStream().use { input ->
                    val output = context.contentResolver.openOutputStream(uri, "wt") ?: return@withLock false
                    output.use { input.copyTo(it) }
                }
            }.isSuccess
        }
    }

    internal suspend fun claim(id: String, attempt: String?, restartedLegacy: Boolean): Item? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val item = load(id) ?: return@withLock null
            when (claimStatus(item.status, item.attempt == attempt, restartedLegacy)) {
                Status.SENDING -> item.copy(status = Status.SENDING).also(::write)
                Status.UNCERTAIN -> item.copy(status = Status.UNCERTAIN).also(::write)
                else -> null
            }
        }
    }

    internal suspend fun complete(item: Item, failure: Status?) = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            if (load(item.id)?.let { it.attempt == item.attempt && it.status == Status.SENDING } == true) {
                if (failure == null) remove(item.id) else write(item.copy(status = failure))
            }
        }
    }

    private fun write(item: Item) {
        val json = JSONObject()
            .put("account", item.accountId)
            .put("from", item.from)
            .put("to", JSONArray(item.recipients))
            .put("at", item.atMillis)
            .put("status", item.status.name)
            .put("attempt", item.attempt)
        check(prefs.edit().putString(item.id, json.toString()).commit())
    }

    private fun load(id: String): Item? = runCatching {
        if (!id.matches(Regex("[a-f0-9]{32}"))) return null
        val json = JSONObject(prefs.getString(id, null) ?: return null)
        val to = json.getJSONArray("to")
        Item(
            id, json.getString("account"), json.getString("from"), List(to.length()) { to.getString(it) },
            json.getLong("at"), Status.valueOf(json.optString("status", Status.QUEUED.name)),
            json.optString("attempt").ifEmpty { null },
        )
    }.getOrNull()

    internal suspend fun raw(item: Item): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { File(dir, "${item.id}.eml").readBytes() }.getOrNull()
    }

    private fun remove(id: String) {
        check(prefs.edit().remove(id).commit())
        File(dir, "$id.eml").delete()
    }
}

internal val ScheduledSends.Status.canRecover: Boolean
    get() = this == ScheduledSends.Status.FAILED || this == ScheduledSends.Status.UNCERTAIN

internal fun scheduledFailureStatus(error: MailError): ScheduledSends.Status =
    if (error is MailError.DeliveryUncertain) ScheduledSends.Status.UNCERTAIN else ScheduledSends.Status.FAILED

/** A worker that died after claiming delivery cannot know whether SMTP accepted the message. */
internal fun claimStatus(
    status: ScheduledSends.Status,
    isCurrentAttempt: Boolean,
    restartedLegacy: Boolean,
): ScheduledSends.Status? = when {
    !isCurrentAttempt || status.canRecover -> null
    status == ScheduledSends.Status.SENDING || restartedLegacy -> ScheduledSends.Status.UNCERTAIN
    else -> ScheduledSends.Status.SENDING
}

class ScheduledSendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun scheduled(): ScheduledSends
        fun providers(): ProviderSource
        fun folders(): FolderDao
    }

    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val entry = EntryPointAccessors.fromApplication(applicationContext, Entry::class.java)
        val store = entry.scheduled()
        val attempt = inputData.getString("attempt")
        val item = store.claim(id, attempt, restartedLegacy = attempt == null && runAttemptCount > 0)
            ?: return Result.success()
        if (item.status == ScheduledSends.Status.UNCERTAIN) {
            notifyFailed()
            return Result.failure()
        }
        var beganDelivery = false
        try {
            val raw = store.raw(item)
            val provider = entry.providers().forAccount(item.accountId)
            if (raw == null || provider == null) {
                store.complete(item, ScheduledSends.Status.FAILED)
                notifyFailed()
                return Result.failure()
            }
            beganDelivery = true
            val result = provider.send(raw, item.from, item.recipients)
            if (result is MailResult.Failure) {
                store.complete(item, scheduledFailureStatus(result.error))
                notifyFailed()
                return Result.failure()
            }
            // SMTP succeeded. Saving a copy to Sent must never cause a resend.
            store.complete(item, null)
            try {
                entry.folders().listByAccount(item.accountId).firstOrNull { it.role == FolderRole.SENT }?.let { f ->
                    provider.appendMessage(RemoteFolder(f.remoteName, f.displayName, f.role), raw, isRead = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The message was already sent.
            }
            return Result.success()
        } catch (cancelled: CancellationException) {
            store.complete(item, if (beganDelivery) ScheduledSends.Status.UNCERTAIN else ScheduledSends.Status.FAILED)
            throw cancelled
        } catch (_: Exception) {
            runCatching {
                store.complete(item, if (beganDelivery) ScheduledSends.Status.UNCERTAIN else ScheduledSends.Status.FAILED)
            }
            notifyFailed()
            return Result.failure()
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyFailed() {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.scheduled_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.outbox_recovery_title))
            .setContentText(context.getString(R.string.outbox_notification))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(4102, notification) }
    }

    private companion object {
        const val CHANNEL = "scheduled"
    }
}
