package com.kmail.thekami.ui.compose

import com.kmail.thekami.data.prefs.SignatureHtml

object ComposeBody {
    /** Empty lines for the cursor, then the signature, then the quoted text. (Kept for old callers.) */
    fun initial(signature: String, quote: String): String = buildString {
        append("\n\n")
        if (signature.isNotBlank()) append("-- \n").append(signature.trim())
        if (quote.isNotBlank()) {
            if (signature.isNotBlank()) append("\n\n")
            append(quote)
        }
    }

    /** What the editor starts with: empty, or room for text above a quote that is written in. The signature is not in here. */
    fun start(quote: String): String = if (quote.isBlank()) "" else "\n\n" + quote

    /** Your text and the quote as one piece, the way a draft is stored. */
    fun withQuote(body: String, quote: String): String =
        if (quote.isBlank()) body else body.trimEnd() + "\n\n" + quote

    /** The plain text that is sent: your text, the signature after the "-- " line, then the quoted message. */
    fun plain(body: String, signature: String, quote: String = ""): String {
        val head = if (signature.isBlank()) body else body.trimEnd() + "\n\n-- \n" + signature.trim()
        return if (quote.isBlank()) head else head.trimEnd() + "\n\n" + quote
    }

    /** The HTML twin of the message: the typed text, the formatted signature, then the quote as a block. */
    fun html(body: String, signatureHtml: String, quote: String = ""): String {
        val text = lines(body.trimEnd())
        val head = if (text.isBlank()) "" else "<div>$text</div><br>"
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"></head>" +
            "<body>$head$signatureHtml${quoteHtml(quote)}</body></html>"
    }

    /** The "On ... wrote:" line, and the quoted text without its "> " marks. */
    fun quoteParts(quote: String): Pair<String, String> {
        val all = quote.replace("\r\n", "\n").lines()
        val header = all.firstOrNull().orEmpty()
        val rest = all.drop(1).joinToString("\n") { it.removePrefix(">").removePrefix(" ") }
        return header to rest.trim()
    }

    private fun lines(s: String) = SignatureHtml.escape(s).replace("\r\n", "\n").replace("\n", "<br>")

    private fun quoteHtml(quote: String): String {
        if (quote.isBlank()) return ""
        val (header, rest) = quoteParts(quote)
        return "<br><div style=\"color:#5f6368\">${lines(header)}</div>" +
            "<blockquote style=\"margin:6px 0 0 0;padding-left:12px;border-left:2px solid #c4c7c5;color:#5f6368\">" +
            "${lines(rest)}</blockquote>"
    }
}
