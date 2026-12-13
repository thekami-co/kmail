package com.kmail.thekami.mail

/** IMAP assigns strictly ascending UIDs in sequence-number order within one UIDVALIDITY. */
internal inline fun firstSequenceAfterUid(count: Int, afterUid: Long, uidAt: (Int) -> Long): Int? {
    var low = 1L
    var high = count.toLong() + 1 // exclusive sentinel, never read from the server
    while (low < high) {
        val middle = low + (high - low) / 2
        if (uidAt(middle.toInt()) <= afterUid) low = middle + 1 else high = middle
    }
    return low.takeIf { it <= count }?.toInt()
}
