package com.kmail.thekami.mail

/** Conservative, local-only detection. Require a nearby verification phrase and one distinct code. */
internal object VerificationCode {
    const val WINDOW_MS = 15 * 60_000L

    private val clue = Regex(
        "verification code|security code|sign[- ]in code|login code|one[- ]time (?:code|passcode|password)|\\botp\\b" +
            "|bestätigungscode|sicherheitscode|anmeldecode|einmalcode" +
            "|যাচাইকরণ কোড|যাচাই কোড|ভেরিফিকেশন কোড|এককালীন কোড" +
            "|सत्यापन कोड|सुरक्षा कोड|लॉगिन कोड|एक बार इस्तेमाल होने वाला कोड" +
            "|確認コード|認証コード|ワンタイム(?:コード|パスワード)" +
            "|인증\\s*코드|확인\\s*코드|보안\\s*코드|일회용\\s*(?:코드|비밀번호)",
        RegexOption.IGNORE_CASE,
    )
    private val number = Regex("(?<![\\p{L}\\p{N}])\\p{Nd}{4,8}(?![\\p{L}\\p{N}])")
    private val separatedDigits = Regex("\\p{Nd}+[ ./‑–()\\-]+\\p{Nd}+")
    private val unrelated = Regex(
        "order|invoice|phone|tracking|bestell|rechnung|telefon|অর্ডার|ফোন|ऑर्डर|फ़ोन|注文|電話|주문|전화",
        RegexOption.IGNORE_CASE,
    )

    fun find(subject: String, text: String): String? {
        val sample = subject.take(300) + "\n" + text.take(1600)
        val codes = number.findAll(sample).mapNotNull { match ->
            val start = match.range.first
            val end = match.range.last + 1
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
            if (listOfNotNull(before, after).none { gap ->
                    gap.length <= 20 && gap.none(Char::isDigit) && !unrelated.containsMatchIn(gap)
                }
            ) return@mapNotNull null
            code
        }.distinct().take(2).toList()
        return codes.singleOrNull()
    }

    fun ageRemaining(receivedAt: Long, now: Long): Long =
        if (receivedAt in (now - WINDOW_MS + 1)..now) WINDOW_MS - (now - receivedAt) else 0
}
