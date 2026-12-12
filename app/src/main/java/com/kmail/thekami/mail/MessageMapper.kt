package com.kmail.thekami.mail

import com.kmail.thekami.domain.model.RemoteMessageHeader
import jakarta.mail.Flags
import jakarta.mail.Part
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.internet.MimePart
import jakarta.mail.internet.MimePartDataSource

internal object MessageMapper {
    /** Never throws on a malformed message: unreadable parts fall back to empty values. */
    fun toHeader(uid: Long, m: MimeMessage): RemoteMessageHeader {
        val from = runCatching { m.from?.firstOrNull() as? InternetAddress }.getOrNull()
        val flags = runCatching { m.flags }.getOrNull()
        val date = runCatching { m.receivedDate ?: m.sentDate }.getOrNull()
        return RemoteMessageHeader(
            uid = uid,
            messageIdHeader = runCatching { m.messageID }.getOrNull(),
            inReplyToHeader = runCatching { m.getHeader("In-Reply-To", null) }.getOrNull(),
            referencesHeader = runCatching { m.getHeader("References", null) }.getOrNull(),
            subject = runCatching { m.subject }.getOrNull().orEmpty(),
            fromName = from?.personal?.takeIf { it.isNotBlank() },
            fromAddress = from?.address.orEmpty(),
            snippet = "",
            receivedAtMillis = date?.time ?: 0L,
            isRead = flags?.contains(Flags.Flag.SEEN) == true,
            isStarred = flags?.contains(Flags.Flag.FLAGGED) == true,
            hasAttachments = hasAttachments(m),
            sizeBytes = runCatching { m.size.toLong() }.getOrDefault(0L).coerceAtLeast(0L),
        )
    }

    private fun hasAttachments(message: MimeMessage): Boolean =
        runCatching { hasAttachments(message, depth = 0, parts = intArrayOf(0)) }.getOrDefault(false)

    private fun hasAttachments(part: MimePart, depth: Int, parts: IntArray): Boolean {
        if (depth > MAX_MIME_DEPTH || ++parts[0] > MAX_MIME_PARTS) return false
        if (part.isMimeType("multipart/mixed")) return true
        if (part.isMimeType("multipart/*")) {
            val multipart = MimeMultipart(MimePartDataSource(part))
            return (0 until multipart.count).any { index ->
                hasAttachments(multipart.getBodyPart(index) as MimePart, depth + 1, parts)
            }
        }
        val disposition = runCatching { part.disposition }.getOrNull()
        val fileName = runCatching { part.fileName }.getOrNull()
        return disposition.equals(Part.ATTACHMENT, ignoreCase = true) || !fileName.isNullOrBlank()
    }

    private const val MAX_MIME_DEPTH = 12
    private const val MAX_MIME_PARTS = 200
}
