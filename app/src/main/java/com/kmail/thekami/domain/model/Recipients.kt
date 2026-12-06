package com.kmail.thekami.domain.model

/** Parses the text of a To, Cc or Bcc field. Display names may precede an address in angle brackets. */
object Recipients {
    data class Result(val valid: List<String>, val invalid: List<String>)

    fun parse(text: String): Result {
        val valid = LinkedHashSet<String>()
        val invalid = mutableListOf<String>()
        TOKEN.findAll(text)
            .map { it.value.trim() }
            .map { token -> token.substringAfter('<', token).substringBeforeLast('>').trim() }
            .filter { it.isNotEmpty() }
            .forEach { token ->
                val email = normalizeEmail(token)
                if (email != null) valid.add(email) else invalid.add(token)
            }
        return Result(valid.toList(), invalid)
    }

    private val TOKEN = Regex("[^,;<>]*<[^<>]+>|[^,;\\s]+")
}
