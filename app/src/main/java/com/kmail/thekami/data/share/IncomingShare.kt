package com.kmail.thekami.data.share

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.net.MailTo
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** True when another app handed Kmail something to send: shared text or files, or a mailto: link. */
fun isShareIntent(intent: Intent): Boolean = when (intent.action) {
    Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_SENDTO -> true
    Intent.ACTION_VIEW -> intent.data?.scheme == "mailto"
    else -> false
}

/**
 * A message that is waiting to be written: shared from another app, a mailto: link, or a person picked in
 * Contacts. The composer takes it as soon as it opens.
 */
@Singleton
class IncomingShare @Inject constructor() {
    class Request(
        val to: List<String> = emptyList(),
        val cc: List<String> = emptyList(),
        val subject: String = "",
        val text: String = "",
        val uris: List<Uri> = emptyList(),
    )

    private val _pending = MutableStateFlow<Request?>(null)
    val pending: StateFlow<Request?> = _pending.asStateFlow()

    /** True while a composer opened by another app is wanted: closing it returns to that app. */
    @Volatile
    var finishOnClose: Boolean = false

    fun offer(request: Request) {
        finishOnClose = false
        _pending.value = request
    }

    fun offerFrom(intent: Intent?) {
        fromIntent(intent)?.let {
            finishOnClose = true
            _pending.value = it
        }
    }

    fun take(): Request? = _pending.value.also { _pending.value = null }

    private fun fromIntent(intent: Intent?): Request? {
        if (intent == null || !isShareIntent(intent)) return null
        val extraTo = intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList().orEmpty()
        val extraCc = intent.getStringArrayExtra(Intent.EXTRA_CC)?.toList().orEmpty()
        val extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val streams = if (intent.action == Intent.ACTION_SEND) {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }
            return Request(extraTo, extraCc, extraSubject, extraText, streams)
        }
        val data = intent.data ?: return Request(extraTo, extraCc, extraSubject, extraText)
        val mailTo = runCatching { MailTo.parse(data.toString()) }.getOrNull()
            ?: return Request(extraTo, extraCc, extraSubject, extraText)
        fun split(s: String?) = s.orEmpty().split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        return Request(
            to = split(mailTo.to).ifEmpty { extraTo },
            cc = split(mailTo.cc).ifEmpty { extraCc },
            subject = mailTo.subject ?: extraSubject,
            text = mailTo.body ?: extraText,
        )
    }
}
