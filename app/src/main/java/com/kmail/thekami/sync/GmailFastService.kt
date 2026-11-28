package com.kmail.thekami.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kmail.thekami.MainActivity
import com.kmail.thekami.R
import com.kmail.thekami.data.repo.AccountRepository
import com.kmail.thekami.domain.model.AccountProvider
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Checks Gmail accounts about every minute and notifies about new mail, so things like sign-in codes
 * arrive fast. Accounts on your own domain (IMAP) are not touched: they keep the normal background sync.
 * Gmail has no push without a server, so this is frequent checking, not true push.
 */
class GmailFastService : Service() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun backgroundSync(): BackgroundSync
        fun accounts(): AccountRepository
        fun prefs(): SyncPrefs
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (job?.isActive != true) job = scope.launch { loop() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun loop() {
        val entry = EntryPointAccessors.fromApplication(applicationContext, Entry::class.java)
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val settings = entry.prefs().state.value
            val gmail = entry.accounts().observeAccounts().first().filter { it.provider == AccountProvider.GMAIL }
            if (!settings.fastGmail || !settings.notifications || gmail.isEmpty()) {
                stopSelf()
                return
            }
            val ok = runCatching { entry.backgroundSync().run(gmail, settings.notifications) }.getOrDefault(false)
            // After failures wait longer (1, 2, 4, 8 minutes) so a bad connection does not drain the battery.
            failures = if (ok) 0 else (failures + 1).coerceAtMost(3)
            delay(CHECK_MS shl failures)
        }
    }

    private fun goForeground() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                getString(R.string.fast_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.fast_notification_title))
            .setContentText(getString(R.string.fast_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL = "fast_gmail"
        const val NOTIFICATION_ID = 4101
        const val CHECK_MS = 60_000L
    }
}

/** False in the Google Play build, where the service is not part of the app. */
fun fastGmailSupported(context: Context): Boolean = runCatching {
    context.packageManager.getServiceInfo(ComponentName(context, GmailFastService::class.java), 0)
    true
}.getOrDefault(false)

/**
 * Put once in the main content. While the app is on screen it starts the service when a Gmail account
 * exists and the switch is on, and stops it when not. Android only lets a foreground service start
 * while the app is visible, so after a restart of the phone it starts when Kmail is opened.
 */
@Composable
fun FastGmailHost() {
    val context = LocalContext.current.applicationContext
    if (!fastGmailSupported(context)) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val entry = EntryPointAccessors.fromApplication(context, GmailFastService.Entry::class.java)
            combine(entry.accounts().observeAccounts(), entry.prefs().state) { accounts, settings ->
                settings.fastGmail && settings.notifications && accounts.any { it.provider == AccountProvider.GMAIL }
            }.distinctUntilChanged().collect { wanted ->
                val intent = Intent(context, GmailFastService::class.java)
                if (wanted) runCatching { ContextCompat.startForegroundService(context, intent) } else context.stopService(intent)
            }
        }
    }
}
