package com.kmail.thekami.ui.reader

import com.kmail.thekami.data.db.MessageEntity

/** Normalizes subjects only for the bounded fallback when RFC threading headers are unavailable. */
object ThreadSubject {
    private val PREFIX = Regex("^\\s*(re|fwd?|aw|wg|sv|vs|antw|rv|tr|enc)\\s*:\\s*", RegexOption.IGNORE_CASE)

    fun normalize(subject: String): String {
        var s = subject.trim()
        while (true) {
            val stripped = PREFIX.replace(s, "")
            if (stripped == s) break
            s = stripped
        }
        return s.replace(Regex("\\s+"), " ").trim().lowercase()
    }
}

data class ThreadItem(
    val id: Long,
    val senderName: String,
    val senderAddress: String,
    val isOwn: Boolean,
    val receivedAtMillis: Long,
    val snippet: String,
    val isRead: Boolean,
)

/** Small, in-memory preview from the inbox row that opened the reader. */
data class ReaderPreview(val messageId: Long, val subject: String, val snippet: String)

internal fun MessageEntity.toThreadItem(ownEmail: String = "") = ThreadItem(
    id = id,
    senderName = fromName?.takeIf(String::isNotBlank) ?: fromAddress,
    senderAddress = fromAddress,
    isOwn = ownEmail.isNotBlank() && fromAddress.equals(ownEmail, ignoreCase = true),
    receivedAtMillis = receivedAtMillis,
    snippet = snippet,
    isRead = isRead,
)

object ThreadBuilder {
    private const val MAX = 40
    const val LOOKBACK_MILLIS = 90L * 24 * 60 * 60 * 1000
    private val MESSAGE_ID = Regex("<?([^<>\\s]+@[^<>\\s]+)>?")

    /** The opened message is always in the result. Oldest first. */
    fun build(opened: MessageEntity, candidates: List<MessageEntity>, ownEmail: String): List<ThreadItem> {
        val messages = (candidates + opened).distinctBy { it.id }
        val byMessageId = messages.mapNotNull { message ->
            message.messageIdHeader?.let(::messageIds)?.firstOrNull()?.let { it to message }
        }.toMap()
        val linkedIds = messages.associate { message ->
            message.id to messageIds(listOfNotNull(message.inReplyToHeader, message.referencesHeader).joinToString(" "))
        }
        val component = mutableSetOf(opened.id)
        var changed: Boolean
        do {
            changed = false
            for (message in messages) {
                val parentIds = linkedIds[message.id].orEmpty()
                if (message.id in component) {
                    parentIds.mapNotNull { byMessageId[it]?.id }.forEach { parentId ->
                        if (component.add(parentId)) changed = true
                    }
                } else if (parentIds.any { id -> byMessageId[id]?.id?.let { it in component } == true }) {
                    component += message.id
                    changed = true
                }
            }
        } while (changed)
        val linked = messages.filter { it.id in component }
        val all = if (linked.size > 1) {
            linked
        } else {
            // Conservative legacy fallback for servers that omit threading headers: only a nearby
            // same-sender message with the same normalized subject can join.
            val core = ThreadSubject.normalize(opened.subject)
            val from = opened.fromAddress.trim().lowercase()
            val fallback = if (core.isEmpty() || from.isEmpty()) emptyList() else messages.filter {
                it.id != opened.id && ThreadSubject.normalize(it.subject) == core &&
                    it.fromAddress.trim().equals(from, ignoreCase = true) &&
                    kotlin.math.abs(it.receivedAtMillis - opened.receivedAtMillis) <= FALLBACK_WINDOW_MILLIS
            }
            (fallback + opened).distinctBy { it.id }
        }.sortedBy { it.receivedAtMillis }
        var bounded = all
        if (bounded.size > MAX) {
            val others = bounded.filter { it.id != opened.id }.takeLast(MAX - 1)
            bounded = (others + opened).sortedBy { it.receivedAtMillis }
        }
        return bounded.map { it.toThreadItem(ownEmail) }
    }

    private fun messageIds(value: String): Set<String> = MESSAGE_ID.findAll(value)
        .map { it.groupValues[1].lowercase() }
        .toSet()

    private const val FALLBACK_WINDOW_MILLIS = 48L * 60 * 60 * 1000
}
