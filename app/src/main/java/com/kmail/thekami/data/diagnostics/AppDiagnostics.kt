package com.kmail.thekami.data.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.kmail.thekami.domain.mail.MailError
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Accepts only named events and failure categories. Never pass server text or raw Logcat here. */
internal object AppDiagnostics {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _changes = MutableStateFlow(0L)
    val changes = _changes.asStateFlow()
    @Volatile private var store: LocalLogStore? = null

    @Synchronized
    fun start(context: Context) {
        if (store != null) return
        val local = LocalLogStore(File(context.noBackupFilesDir, "diagnostics.txt"))
        store = local
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous != null) {
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    record(local, System.currentTimeMillis(), LogLevel.ERROR,
                        "Uncaught crash: ${DiagnosticText.crashSummary(error)}", sync = true)
                } catch (_: Throwable) {
                    // Diagnostics must not prevent Android's default crash handling, even under OOM.
                } finally {
                    previous.uncaughtException(thread, error)
                }
            }
        }
        val application = context.applicationContext
        io.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { importExits(application, local) }
            }
            record(local, System.currentTimeMillis(), LogLevel.INFO, "Kmail started")
        }
    }

    fun syncFailed(error: MailError) = enqueue(LogLevel.WARN, "Sync failed: ${category(error)}")
    fun mailFailed(error: MailError) = enqueue(LogLevel.WARN, "Mail operation failed: ${category(error)}")
    fun readerFailed(error: Exception) = enqueue(LogLevel.WARN, "Reader operation failed: ${error.javaClass.name}")
    fun rendererGone(crashed: Boolean) = enqueue(
        if (crashed) LogLevel.ERROR else LogLevel.WARN,
        if (crashed) "WebView renderer crashed" else "WebView renderer was killed",
    )

    private fun category(error: MailError): String = when (error) {
        is MailError.Network -> "network"
        is MailError.Timeout -> "timeout"
        is MailError.Authentication -> "authentication"
        is MailError.Tls -> "TLS"
        is MailError.Protocol -> "protocol"
        is MailError.Unsupported -> "unsupported"
        is MailError.Indeterminate -> "indeterminate"
        is MailError.DeliveryUncertain -> "delivery uncertain"
        is MailError.Unknown -> "unknown"
    }

    private fun enqueue(level: LogLevel, text: String) {
        val local = store ?: return
        val time = System.currentTimeMillis()
        io.launch { record(local, time, level, text) }
    }

    fun read(): List<DiagnosticEntry> = store?.read()?.sortedByDescending { it.time }.orEmpty()

    fun clear(context: Context) {
        store?.clear()
        File(context.cacheDir, "diagnostics-export/kmail-diagnostics.txt").delete()
        _changes.update { it + 1 }
    }

    private fun record(local: LocalLogStore, time: Long, level: LogLevel, text: String, sync: Boolean = false): Boolean {
        val saved = runCatching { local.append(time, level, text, sync) }.isSuccess
        if (saved && !sync) _changes.update { it + 1 }
        return saved
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun importExits(context: Context, local: LocalLogStore) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val prefs = context.getSharedPreferences("diagnostic_exit_history", Context.MODE_PRIVATE)
        val previous = prefs.getLong("last_imported", 0)
        var newest = previous
        val exits = am.getHistoricalProcessExitReasons(null, 0, 32).sortedBy { it.timestamp }
        for (exit in exits) {
            if (exit.timestamp <= previous) continue
            val reason = when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH -> "crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                ApplicationExitInfo.REASON_ANR -> "ANR"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
                else -> null
            }
            // Descriptions, trace streams, and process names can contain private data.
            if (reason != null && !record(local, exit.timestamp,
                    if (exit.reason == ApplicationExitInfo.REASON_LOW_MEMORY) LogLevel.WARN else LogLevel.ERROR,
                    "Android process exit: $reason (status ${exit.status})")) break
            newest = exit.timestamp
        }
        if (newest > previous) prefs.edit().putLong("last_imported", newest).apply()
    }
}

class DiagnosticsFileProvider : FileProvider()
