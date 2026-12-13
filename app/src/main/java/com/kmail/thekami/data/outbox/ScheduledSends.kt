package com.kmail.thekami.data.outbox

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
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
import kotlinx.coroutines.NonCancellable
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
    class Item(val id: String, val accountId: String, val from: String, val recipients: List<String>, val atMillis: Long)

    private val prefs = context.getSharedPreferences("kmail_scheduled", Context.MODE_PRIVATE)
    private val dir get() = File(context.filesDir, "scheduled").also { it.mkdirs() }

    suspend fun schedule(
        accountId: String,
        from: String,
        recipients: List<String>,
        raw: ByteArray,
        atMillis: Long,
    ): String? = withContext(Dispatchers.IO + NonCancellable) {
        val id = UUID.randomUUID().toString().replace("-", "")
        try {
            FileOutputStream(File(dir, "$id.eml")).use {
                it.write(raw)
                it.fd.sync()
            }
            val json = JSONObject()
                .put("account", accountId)
                .put("from", from)
                .put("to", JSONArray(recipients))
                .put("at", atMillis)
            check(prefs.edit().putString(id, json.toString()).commit())
            val request = OneTimeWorkRequestBuilder<ScheduledSendWorker>()
                .setInitialDelay((atMillis - System.currentTimeMillis()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("id" to id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            // Enqueue is asynchronous. Do not let the composer delete the draft before it succeeds.
            WorkManager.getInstance(context)
                .enqueueUniqueWork("scheduled-$id", ExistingWorkPolicy.KEEP, request)
                .result.get()
            id
        } catch (_: Exception) {
            runCatching { remove(id) }
            null
        }
    }

    fun load(id: String): Item? = runCatching {
        val json = JSONObject(prefs.getString(id, null) ?: return null)
        val to = json.getJSONArray("to")
        Item(id, json.getString("account"), json.getString("from"), List(to.length()) { to.getString(it) }, json.getLong("at"))
    }.getOrNull()

    fun raw(id: String): ByteArray? = File(dir, "$id.eml").takeIf { it.exists() }?.readBytes()

    fun remove(id: String) {
        prefs.edit().remove(id).apply()
        File(dir, "$id.eml").delete()
    }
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
        val item = store.load(id) ?: return Result.success()
        val raw = store.raw(id)
        val provider = entry.providers().forAccount(item.accountId)
        if (raw == null || provider == null) {
            store.remove(id)
            notifyFailed()
            return Result.failure()
        }
        return when (provider.send(raw, item.from, item.recipients)) {
            is MailResult.Success -> {
                entry.folders().listByAccount(item.accountId).firstOrNull { it.role == FolderRole.SENT }?.let { f ->
                    provider.appendMessage(RemoteFolder(f.remoteName, f.displayName, f.role), raw, isRead = true)
                }
                store.remove(id)
                Result.success()
            }
            is MailResult.Failure -> if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                store.remove(id)
                notifyFailed()
                Result.failure()
            }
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
            .setContentTitle(context.getString(R.string.scheduled_failed_title))
            .setContentText(context.getString(R.string.scheduled_failed_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(4102, notification) }
    }

    private companion object {
        const val CHANNEL = "scheduled"
        const val MAX_ATTEMPTS = 6
    }
}
