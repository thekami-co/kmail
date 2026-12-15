package com.kmail.thekami.data.db

import java.text.Normalizer
import java.util.Locale

internal fun normalizeMailboxSearch(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT).replace('ς', 'σ').replace("ß", "ss"), Normalizer.Form.NFC)

internal fun mailboxSearchHeaders(subject: String, fromAddress: String, fromName: String?): String =
    normalizeMailboxSearch(listOfNotNull(subject, fromAddress, fromName).joinToString("\n"))
