package com.kmail.thekami.mail

import java.util.Base64
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist

data class SanitizedHtml(val html: String, val blockedRemoteCount: Int)

/**
 * Email HTML is untrusted. Scripts, forms, frames, event handlers and unsafe URLs are removed,
 * remote content is blocked unless allowed, and a Content-Security-Policy is added as a second layer.
 * Quoted earlier messages are folded behind a small "..." button.
 */
object HtmlSanitizer {
    private val safelist: Safelist = Safelist.relaxed()
        .addTags(
            "style", "font", "center", "hr", "section", "article", "header", "footer", "main", "nav",
            "figure", "figcaption", "abbr", "address", "big", "tt", "s", "del", "ins", "mark", "wbr",
        )
        .addAttributes(
            ":all", "style", "class", "dir", "lang", "align", "valign", "width", "height", "bgcolor",
            "border", "cellpadding", "cellspacing", "colspan", "rowspan", "color", "face", "size", "title", "background",
        )
        .removeProtocols("a", "href", "ftp")
        .addProtocols("a", "href", "mailto", "tel")
        .addProtocols("img", "src", "cid", "data")
        .addEnforcedAttribute("a", "rel", "noopener noreferrer")


    /**
     * In the dark view the page is inverted, so the base text is black (it becomes white) and the
     * page background is transparent: the card behind the email shows through.
     */
    private fun baseCss(dark: Boolean): String =
        "body{margin:0;padding:12px 16px 16px;overflow-wrap:anywhere;word-wrap:break-word;" +
            "font-family:system-ui,Roboto,sans-serif;font-size:16px;line-height:1.5;" +
            (if (dark) "color:#000;background:transparent}" else "color:#202124;background:#fff}") +
            ".kemoji{font-family:\"Noto Color Emoji\",\"Apple Color Emoji\",\"Segoe UI Emoji\",sans-serif}" +
             "img{max-width:100% !important;height:auto}" +
             "table{max-width:100%;box-sizing:border-box}" +
             "td,th{max-width:100%;box-sizing:border-box;overflow-wrap:anywhere;word-break:break-word}" +
            "blockquote{margin:8px 0;padding-left:12px;border-left:3px solid #c4c7c5;color:#5f6368}" +
            "details.kmail-quote{margin:8px 0}" +
            "details.kmail-quote>summary{display:inline-block;list-style:none;cursor:pointer;padding:0 10px;" +
            "border-radius:12px;background:#e8eaed;color:#5f6368;font-size:13px;line-height:20px}" +
            "details.kmail-quote>summary::-webkit-details-marker{display:none}"

    /** Inverts the page and then inverts pictures back, the usual way to get a dark email without scripts. */
    private const val DARK_CSS =
        "html{filter:invert(1) hue-rotate(180deg)}" +
            ".kemoji,img,picture,video,svg,[style*=\"background-image\"]{filter:invert(1) hue-rotate(180deg)}"

    private val IMPORT = Regex("@import[^;]*;?", RegexOption.IGNORE_CASE)
    private val EXPRESSION = Regex("expression\\s*\\(", RegexOption.IGNORE_CASE)
    private val BINDING = Regex("(-moz-binding|behavior)\\s*:[^;}]*", RegexOption.IGNORE_CASE)
    private val FIXED = Regex("position\\s*:\\s*fixed", RegexOption.IGNORE_CASE)
    private val URL_FN = Regex("url\\(\\s*(['\"]?)([^)'\"]*)\\1\\s*\\)", RegexOption.IGNORE_CASE)
    private val URL_IN_TEXT = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val SAFE_IMAGE_TYPES = setOf("image/png", "image/jpeg", "image/jpg", "image/gif", "image/webp", "image/bmp")
    private const val QUOTE_SELECTOR = "blockquote, div.protonmail_quote, div.yahoo_quoted"
    private const val MOBILE_WIDE_THRESHOLD_PX = 480

    /** Real emoji only. A joiner counts only between two emoji, so natural-language text is never touched. */
    private const val EMOJI_BASE =
        "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B50}\\x{2B55}\\x{231A}\\x{231B}\\x{23E9}-\\x{23F3}\\x{23F8}-\\x{23FA}]"
    private val EMOJI = Regex("(?:$EMOJI_BASE[\\x{FE0F}\\x{20E3}]?(?:\\x{200D}$EMOJI_BASE\\x{FE0F}?)*)+")

    fun render(message: ParsedMessage, allowRemote: Boolean, darkView: Boolean = false): SanitizedHtml {
        val html = message.htmlBody ?: textToHtml(message.textBody.orEmpty())
        return sanitize(html, message.inlineImages, allowRemote, darkView)
    }

    fun sanitize(
        html: String,
        inlineImages: Map<String, InlineImage>,
        allowRemote: Boolean,
        darkView: Boolean = false,
    ): SanitizedHtml {
        val dirty = Jsoup.parse(html)
        val preservesAuthorDarkMode = darkView && hasAuthorDarkMode(dirty)
        markWideElements(dirty)
        // The cleaner keeps only the body, so move head styles in first (keeping their order).
        dirty.head().select("style").reversed().forEach { dirty.body().prependChild(it) }
        // Protocol-relative URLs cannot be resolved without a base URI and the cleaner would drop them.
        dirty.select("img[src^=//]").forEach { it.attr("src", "https:" + it.attr("src").trim()) }
        val doc = Cleaner(safelist).clean(dirty)
        doc.outputSettings().prettyPrint(false)
        var blocked = 0

        doc.select("style").forEach { el ->
            val css = el.data()
            el.empty()
            el.appendChild(DataNode(cleanCss(css, allowRemote, inlineImages) { blocked++ }))
        }
        doc.select("[style]").forEach { el ->
            el.attr("style", cleanCss(el.attr("style"), allowRemote, inlineImages) { blocked++ })
        }
        doc.select("img").forEach { img ->
            val src = img.attr("src").trim().let { s ->
                (if (s.startsWith("//")) "https:$s" else s).also { if (it != s) img.attr("src", it) }
            }
            val lower = src.lowercase(Locale.ROOT)
            when {
                lower.startsWith("cid:") -> {
                    val image = findInline(inlineImages, src.substring(4))
                    if (image != null && image.mimeType.lowercase(Locale.ROOT) in SAFE_IMAGE_TYPES) {
                        img.attr("src", "data:${image.mimeType};base64," + Base64.getEncoder().encodeToString(image.bytes))
                    } else {
                        img.removeAttr("src")
                    }
                }
                lower.startsWith("data:image/") -> {
                    val type = lower.substringAfter("data:").substringBefore(";").substringBefore(",")
                    if (type !in SAFE_IMAGE_TYPES) img.removeAttr("src")
                }
                lower.startsWith("http://") || lower.startsWith("https://") -> {
                    if (!allowRemote) {
                        blocked++
                        img.removeAttr("src")
                    } else if (lower.startsWith("http://")) {
                        // The app does not allow plain http, so ask for the https version of the same picture.
                        img.attr("src", "https://" + src.substring(7))
                    }
                }
                else -> img.removeAttr("src")
            }
        }

        doc.select("[background]").forEach { el ->
            val source = el.attr("background").trim()
            val value = source.lowercase(Locale.ROOT)
            if (value.startsWith("cid:")) {
                inlineDataUrl(inlineImages, source.substring(4))?.let { el.attr("background", it) }
                    ?: el.removeAttr("background")
                return@forEach
            }
            val remote = value.startsWith("http://") || value.startsWith("https://")
            if (remote && allowRemote) return@forEach
            if (remote) blocked++
            el.removeAttr("background")
        }

        wrapEmoji(doc.body())
        collapseQuotes(doc.body())

        val csp = "default-src 'none'; img-src data:" + (if (allowRemote) " http: https:" else "") +
            "; style-src 'unsafe-inline'"
        doc.head().prepend("<meta http-equiv=\"Content-Security-Policy\" content=\"$csp\">")
        doc.head().prepend("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        // Defaults must come before sender-authored style blocks. Otherwise the fallback body
        // color/background below would silently overwrite the email's own branding.
        doc.head().prepend(
            "<style>${baseCss(darkView && !preservesAuthorDarkMode)}" +
                (if (darkView && !preservesAuthorDarkMode) DARK_CSS else "") +
                "</style>",
        )
        // This comes after sender CSS so only the explicitly marked, fixed-width mobile fallbacks
        // win on narrow screens. Ordinary tables and the desktop layout are left untouched.
        doc.body().appendElement("style").text(mobileLayoutCss() + fitCss())
        return SanitizedHtml(doc.outerHtml(), blocked)
    }

    private fun markWideElements(document: org.jsoup.nodes.Document) {
        document.select("table").forEach { table ->
            if ((declaredWidth(table) ?: 0) >= MOBILE_WIDE_THRESHOLD_PX) {
                table.addClass("kmail-wide")
            }
        }
        document.select("td, th").forEach { cell ->
            if ((declaredWidth(cell) ?: 0) >= MOBILE_WIDE_THRESHOLD_PX) {
                cell.addClass("kmail-wide-cell")
            }
        }
    }

    private fun declaredWidth(element: Element): Int? {
        val attribute = element.attr("width").trim().removeSuffix("px").toIntOrNull()
        if (attribute != null) return attribute
        return Regex("(?:^|[;\\s])width\\s*:\\s*(\\d+)(?:px)?", RegexOption.IGNORE_CASE)
            .find(element.attr("style"))
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /** Never crop a wide layout: shrink media and tables to the viewport instead. */
    private fun fitCss() =
        "html,body{max-width:100%!important;overflow-x:hidden}" +
            "div,section,article,main,header,footer,center,table,tbody,thead,tr,td,th,pre,blockquote" +
            "{max-width:100%!important}" +
            "img,video{max-width:100%!important;height:auto!important}" +
            "td,th,div,p{overflow-wrap:anywhere;word-break:break-word}"

    private fun mobileLayoutCss() =
        "@media screen and (max-width:600px){" +
            "table.kmail-wide{width:100% !important;max-width:100% !important;min-width:0 !important}" +
            "td.kmail-wide-cell,th.kmail-wide-cell{width:100% !important;max-width:100% !important;min-width:0 !important}" +
            "}"

    /** Do not override a template that already declares how its colors should behave in dark mode. */
    private fun hasAuthorDarkMode(document: org.jsoup.nodes.Document): Boolean =
        document.select("meta[name=color-scheme], meta[name=supported-color-schemes]").isNotEmpty() ||
            document.select("style").any {
                val css = it.data()
                css.contains("prefers-color-scheme", ignoreCase = true) ||
                    Regex("color-scheme\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(css)
            }

    /** Content IDs come with or without <>, in any case, and links may percent-encode them. */
    private fun findInline(images: Map<String, InlineImage>, raw: String): InlineImage? {
        fun norm(v: String) = v.trim().removePrefix("<").removeSuffix(">").trim().lowercase(Locale.ROOT)
        val wanted = norm(raw)
        val decoded = runCatching { norm(java.net.URLDecoder.decode(raw, "UTF-8")) }.getOrDefault(wanted)
        return images.entries.firstOrNull { val key = norm(it.key); key == wanted || key == decoded }?.value
    }

    /**
     * Puts each emoji in its own span. It always gets the color emoji font, and in the dark view the span
     * is turned back over so the emoji keep their real colors.
     */
    private fun wrapEmoji(body: Element) {
        val nodes = body.allElements.filter { it.tagName() != "style" }.flatMap { it.textNodes() }
        for (node in nodes) {
            val text = node.wholeText
            val matches = EMOJI.findAll(text).toList()
            if (matches.isEmpty()) continue
            var last = 0
            for (m in matches) {
                if (m.range.first > last) node.before(TextNode(text.substring(last, m.range.first)))
                node.before(Element("span").addClass("kemoji").appendChild(TextNode(m.value)))
                last = m.range.last + 1
            }
            if (last < text.length) node.before(TextNode(text.substring(last)))
            node.remove()
        }
    }

    /** Only the outermost quote is folded, and only if the message has other text besides the quote. */
    private fun collapseQuotes(body: Element) {
        val bodyTextLength = body.text().length
        for (quote in body.select(QUOTE_SELECTOR)) {
            if (quote.parents().any { it.tagName() == "details" || it.tagName() == "blockquote" }) continue
            if (bodyTextLength <= quote.text().length + 10) continue
            val details = Element("details").addClass("kmail-quote")
            details.appendElement("summary").text("\u2022\u2022\u2022")
            quote.before(details)
            details.appendChild(quote)
        }
    }

    internal fun cleanCss(
        css: String,
        allowRemote: Boolean,
        inlineImages: Map<String, InlineImage> = emptyMap(),
        onBlocked: () -> Unit,
    ): String {
        var s = IMPORT.replace(css, "")
        s = EXPRESSION.replace(s, "blocked(")
        s = BINDING.replace(s, "")
        s = FIXED.replace(s, "position:static")
        return URL_FN.replace(s) { m ->
            val url = m.groupValues[2].trim().lowercase(Locale.ROOT)
            val remote = url.startsWith("http://") || url.startsWith("https://")
            when {
                url.startsWith("cid:") -> inlineDataUrl(inlineImages, url.substring(4))?.let { "url($it)" } ?: "none"
                url.startsWith("data:image/") && !url.startsWith("data:image/svg") -> m.value
                allowRemote && remote -> m.value
                else -> {
                    if (remote) onBlocked()
                    "none"
                }
            }
        }
    }

    private fun inlineDataUrl(images: Map<String, InlineImage>, rawCid: String): String? {
        val image = findInline(images, rawCid) ?: return null
        val type = image.mimeType.lowercase(Locale.ROOT)
        if (type !in SAFE_IMAGE_TYPES) return null
        return "data:$type;base64," + Base64.getEncoder().encodeToString(image.bytes)
    }

    private fun escape(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Escapes [text] and turns web addresses into links. */
    private fun linkify(text: String): String {
        val out = StringBuilder()
        var last = 0
        for (m in URL_IN_TEXT.findAll(text)) {
            out.append(escape(text.substring(last, m.range.first)))
            var url = m.value
            var trailing = ""
            while (url.isNotEmpty() && url.last() in ".,;:!?)]}") {
                trailing = url.last() + trailing
                url = url.dropLast(1)
            }
            val safe = escape(url)
            out.append("<a href=\"").append(safe).append("\">").append(safe).append("</a>").append(escape(trailing))
            last = m.range.last + 1
        }
        out.append(escape(text.substring(last)))
        return out.toString()
    }

    /** Lines starting with ">" become a quote block, which the reader then folds like an HTML quote. */
    fun textToHtml(text: String): String {
        val out = StringBuilder("<div style=\"white-space:pre-wrap\">")
        val normal = StringBuilder()
        val quote = StringBuilder()
        fun flushNormal() {
            if (normal.isNotEmpty()) out.append(linkify(normal.toString()))
            normal.setLength(0)
        }
        fun flushQuote() {
            if (quote.isNotEmpty()) out.append("<blockquote>").append(linkify(quote.toString().trimEnd('\n'))).append("</blockquote>")
            quote.setLength(0)
        }
        val lines = text.replace("\r\n", "\n").split("\n")
        lines.forEachIndexed { index, line ->
            if (line.startsWith(">")) {
                flushNormal()
                quote.append(line.removePrefix(">").removePrefix(" ")).append('\n')
            } else {
                flushQuote()
                normal.append(line)
                if (index != lines.lastIndex) normal.append('\n')
            }
        }
        flushQuote()
        flushNormal()
        return out.append("</div>").toString()
    }
}
