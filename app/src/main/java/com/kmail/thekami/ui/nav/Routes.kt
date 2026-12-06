package com.kmail.thekami.ui.nav

object Routes {
    const val HOME = "home"
    const val CREDENTIALS = "credentials"
    const val SCAN = "scan"
    const val GOOGLE = "google"
    const val INCOMING = "incoming"
    const val OUTGOING = "outgoing"
    const val CONNECTING = "connecting"
    const val CONNECTED = "connected"
    const val SETTINGS = "settings"
    const val DRAFTS = "drafts"
    const val CONTACTS = "contacts"
    const val CONTACT_PROFILE = "contacts/{contactId}"
    const val READER = "reader/{messageId}"
    const val COMPOSE = "compose/{mode}/{messageId}?draft={draft}"

    fun reader(messageId: Long) = "reader/$messageId"
    fun contactProfile(contactId: Long) = "contacts/$contactId"

    /** [mode] is one of: new, reply, replyall, forward, draft. [messageId] is -1 unless replying or forwarding. */
    fun compose(mode: String, messageId: Long, draftId: String? = null) =
        "compose/$mode/$messageId" + (draftId?.let { "?draft=$it" } ?: "")
}
