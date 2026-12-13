package com.kmail.thekami.mail

import jakarta.mail.Address
import jakarta.mail.Message
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.internet.ContentType
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.internet.MimePart
import jakarta.mail.internet.MimePartDataSource
import jakarta.mail.internet.MimeUtility
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.Properties
import org.jsoup.Jsoup

data class Mailbox(val name: String?, val address: String) {
    fun display() = if (name != null) "$name <$address>" else address
}

class ParsedAttachment(val fileName: String, val mimeType: String, val bytes: ByteArray) {
    val sizeBytes: Long get() = bytes.size.toLong()
}

class InlineImage(val mimeType: String, val bytes: ByteArray)

data class ParsedMessage(
    val subject: String,
    val from: Mailbox?,
    val to: List<Mailbox>,
    val cc: List<Mailbox>,
    val replyTo: List<Mailbox>,
    val dateMillis: Long?,
    val messageId: String?,
    val inReplyTo: String?,
    val references: List<String>,
    val htmlBody: String?,
    val textBody: String?,
    val inlineImages: Map<String, InlineImage>,
    val attachments: List<ParsedAttachment>,
    val unsubscribe: String? = null,
    val incompleteContent: Boolean = false,
) {
    /** Short single-line preview for the message list. */
    fun previewText(): String {
        val source = textBody ?: htmlBody?.let { Jsoup.parse(it).text() } ?: ""
        return source.replace(Regex("\\s+"), " ").trim().take(160)
    }
}

private data class BodyCandidate(
    val content: String,
    val html: Boolean,
    val inAlternative: Boolean,
)

/**
 * Parses raw RFC 822 bytes. It never calls Part.getContent(), which needs the activation
 * mailcap registry; it reads decoded streams and picks the charset itself.
 */
object MimeParser {
    private const val MAX_DEPTH = 12
    private const val MAX_PARTS = 200
    private const val MAX_CONTENT_BYTES = 8L * 1024 * 1024

    private class Collector(val contentLimit: Int) {
        val bodies = mutableListOf<BodyCandidate>()
        val attachments = mutableListOf<ParsedAttachment>()
        val inline = LinkedHashMap<String, InlineImage>()
        var parts = 0
        var contentBytes = 0
        var incomplete = false
    }

    fun parse(raw: ByteArray): ParsedMessage = parse(raw, MAX_CONTENT_BYTES.toInt())

    internal fun parse(raw: ByteArray, decodedByteLimit: Int): ParsedMessage {
        val message = MimeMessage(Session.getInstance(Properties()), ByteArrayInputStream(raw))
        val collector = Collector(decodedByteLimit)
        walk(message, collector, 0)
        return ParsedMessage(
            subject = runCatching { message.subject }.getOrNull().orEmpty(),
            from = addresses { message.from }.firstOrNull(),
            to = addresses { message.getRecipients(Message.RecipientType.TO) },
            cc = addresses { message.getRecipients(Message.RecipientType.CC) },
            replyTo = addresses { message.replyTo },
            dateMillis = runCatching { message.sentDate?.time }.getOrNull(),
            messageId = runCatching { message.messageID }.getOrNull(),
            inReplyTo = runCatching { message.getHeader("In-Reply-To", null) }.getOrNull()
                ?.trim()?.ifEmpty { null },
            references = runCatching { message.getHeader("References", null) }.getOrNull().orEmpty()
                .split(Regex("\\s+")).filter { it.isNotBlank() },
            htmlBody = collector.selectHtml(),
            textBody = collector.selectText(),
            inlineImages = collector.inline,
            attachments = collector.attachments,
            unsubscribe = ListUnsubscribe.pick(runCatching { message.getHeader("List-Unsubscribe", null) }.getOrNull()),
            incompleteContent = collector.incomplete,
        )
    }

    private fun addresses(block: () -> Array<Address>?): List<Mailbox> =
        runCatching { block() }.getOrNull().orEmpty().mapNotNull { a ->
            val ia = a as? InternetAddress ?: return@mapNotNull null
            val address = ia.address?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Mailbox(ia.personal?.takeIf { it.isNotBlank() }, address)
        }

    private fun Collector.selectHtml(): String? = bodies
        .asSequence()
        .filter { it.html && it.isUsableHtml() }
        .sortedWith(compareByDescending<BodyCandidate> { it.inAlternative })
        .map { it.content }
        .firstOrNull()

    private fun Collector.selectText(): String? = bodies
        .asSequence()
        .filter { !it.html && it.content.isNotBlank() }
        .sortedWith(compareByDescending<BodyCandidate> { it.inAlternative })
        .map { it.content }
        .firstOrNull()

    private fun BodyCandidate.isUsableHtml(): Boolean {
        val body = runCatching { Jsoup.parse(content).body() }.getOrNull() ?: return false
        return body.text().isNotBlank() || body.select("img,table").isNotEmpty()
    }

    private fun walk(part: MimePart, c: Collector, depth: Int, inAlternative: Boolean = false) {
        if (depth > MAX_DEPTH || ++c.parts > MAX_PARTS) {
            c.incomplete = true
            return
        }
        if (part.isMimeType("multipart/*")) {
            val multipart = MimeMultipart(MimePartDataSource(part))
            val childInAlternative = inAlternative || part.isMimeType("multipart/alternative")
            for (i in 0 until multipart.count) {
                // One broken part must not hide the rest of the message.
                runCatching {
                    walk(multipart.getBodyPart(i) as MimePart, c, depth + 1, childInAlternative)
                }.onFailure { c.incomplete = true }
            }
            return
        }
        val disposition = runCatching { part.disposition }.getOrNull()?.lowercase(Locale.ROOT)
        val fileName = runCatching { part.fileName }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { MimeUtility.decodeText(it) }.getOrDefault(it) }
        val type = baseType(part)
        val isAttachment = disposition == Part.ATTACHMENT || fileName != null
        when {
            !isAttachment && type == "text/html" -> {
                readText(part, c)?.let {
                    c.bodies += BodyCandidate(it, html = true, inAlternative = inAlternative)
                }
            }
            !isAttachment && type == "text/plain" -> {
                readText(part, c)?.let {
                    c.bodies += BodyCandidate(it, html = false, inAlternative = inAlternative)
                }
            }
            else -> {
                val cid = (part as? MimeBodyPart)?.contentID?.trim()
                    ?.removePrefix("<")?.removeSuffix(">")?.takeIf { it.isNotEmpty() }
                readBytes(part.inputStream, c)?.let { bytes ->
                    if (cid != null && type.startsWith("image/")) c.inline[cid] = InlineImage(type, bytes)
                    if (cid == null || disposition == Part.ATTACHMENT) {
                        c.attachments += ParsedAttachment(fileName ?: defaultName(type), type, bytes)
                    }
                }
            }
        }
    }

    private fun baseType(part: MimePart): String =
        runCatching { ContentType(part.contentType).baseType.lowercase(Locale.ROOT) }
            .getOrDefault("application/octet-stream")

    private fun readText(part: MimePart, c: Collector): String? {
        val bytes = readBytes(part.inputStream, c) ?: return null
        val name = runCatching { ContentType(part.contentType).getParameter("charset") }.getOrNull()
        val charset = name?.let { runCatching { Charset.forName(MimeUtility.javaCharset(it)) }.getOrNull() }
            ?: Charsets.UTF_8
        return String(bytes, charset)
    }

    private fun readBytes(input: InputStream, c: Collector): ByteArray? = input.use { stream ->
        val remaining = c.contentLimit - c.contentBytes
        val output = ByteArrayOutputStream(minOf(remaining, BUFFER_SIZE))
        val buffer = ByteArray(BUFFER_SIZE)
        var left = remaining
        while (left > 0) {
            val count = stream.read(buffer, 0, minOf(left, buffer.size))
            if (count == -1) return@use output.toByteArray()
            output.write(buffer, 0, count)
            c.contentBytes += count
            left -= count
        }
        // Probe for EOF, not just the budget boundary: an exact fit is a complete part.
        if (stream.read() == -1) output.toByteArray() else {
            c.incomplete = true
            null
        }
    }

    private const val BUFFER_SIZE = 8 * 1024

    private fun defaultName(type: String) = when (type) {
        "text/calendar" -> "invite.ics"
        "message/rfc822" -> "message.eml"
        "application/pdf" -> "document.pdf"
        "image/png" -> "image.png"
        "image/jpeg" -> "image.jpg"
        "text/plain" -> "text.txt"
        else -> "attachment"
    }
}

/** Picks the address from a List-Unsubscribe header. Only web and mailto links are accepted. */
object ListUnsubscribe {
    private val ANGLE = Regex("<([^>]+)>")

    fun pick(header: String?): String? {
        val links = ANGLE.findAll(header.orEmpty()).map { it.groupValues[1].trim() }.toList()
        return links.firstOrNull { it.startsWith("https://", ignoreCase = true) }
            ?: links.firstOrNull { it.startsWith("http://", ignoreCase = true) }
            ?: links.firstOrNull { it.startsWith("mailto:", ignoreCase = true) }
    }
}
