package com.kmail.thekami.mail

import org.jsoup.Jsoup

/** Conservative, local-only detection. Require a nearby verification phrase and one distinct code. */
internal object VerificationCode {
    private val clue = Regex(
        "\\b(?:verification|confirmation|security|sign[- ]in|log[- ]?in)\\s+code\\b" +
            "|\\bone[- ]time\\s+(?:code|passcode|password)\\b|\\botp\\b" +
            "|bestätigungscode|sicherheitscode|anmeldecode|einmalcode" +
            "|যাচাইকরণ কোড|যাচাই কোড|ভেরিফিকেশন কোড|এককালীন কোড" +
            "|सत्यापन कोड|सुरक्षा कोड|लॉगिन कोड|एक बार इस्तेमाल होने वाला कोड" +
            "|確認コード|認証コード|ワンタイム(?:コード|パスワード)" +
            "|인증\\s*코드|확인\\s*코드|보안\\s*코드|일회용\\s*(?:코드|비밀번호)",
        RegexOption.IGNORE_CASE,
    )
    private val number = Regex("(?<![\\p{L}\\p{N}])\\p{Nd}{4,8}(?![\\p{L}\\p{N}])")
    private val separatedDigits = Regex("\\p{Nd}+[ ./‑–()\\-]+\\p{Nd}+")
    private val gap = Regex(
        "[\\s:：=,–—-]*(?:is(?: your)?|ist|है|হল|は|은|는)?[\\s:：=,–—-]*",
        RegexOption.IGNORE_CASE,
    )

    fun find(message: ParsedMessage): String? {
        val plain = message.textBody?.lineSequence()?.filterNot { it.trimStart().startsWith('>') }?.joinToString("\n")
        val html = message.htmlBody?.let {
            val body = Jsoup.parse(it).body()
            body.select(
                "blockquote, .gmail_quote, .protonmail_quote, .yahoo_quoted, " +
                    "[hidden], [aria-hidden=true], script, style, template",
            ).remove()
            body.text()
        }
        return listOfNotNull(plain, html).asSequence()
            .flatMap { candidates(message.subject, it) }.distinct().take(2).toList().singleOrNull()
    }

    private fun candidates(subject: String, text: String): Sequence<String> {
        // MIME parsing already bounds decoded body size. Do not truncate the body to a preview.
        val prefix = subject + "\n"
        val sample = prefix + text
        return number.findAll(sample).mapNotNull { match ->
            val start = match.range.first
            val end = match.range.last + 1
            if (start < prefix.length) return@mapNotNull null
            val code = buildString {
                for (char in match.value) append(('0'.code + (char.digitToIntOrNull() ?: return@mapNotNull null)).toChar())
            }
            if (code.length == 4 && code.toInt() in 1900..2099) return@mapNotNull null
            val areaStart = (start - 40).coerceAtLeast(0)
            val left = sample.substring(areaStart, start)
            val right = sample.substring(end, (end + 32).coerceAtMost(sample.length))
            if (sample.getOrNull(start - 1) == '+' || separatedDigits.findAll(left + match.value + right)
                    .any { (start - areaStart) in it.range || (end - areaStart - 1) in it.range }
            ) return@mapNotNull null
            val before = clue.findAll(left).lastOrNull()?.let { left.substring(it.range.last + 1) }
            val after = clue.find(right)?.let { right.substring(0, it.range.first) }
            if (listOfNotNull(before, after).none { it.length <= 20 && gap.matches(it) }) return@mapNotNull null
            code
        }
    }
}
