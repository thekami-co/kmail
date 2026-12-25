package com.kmail.thekami.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Enforce the budget even when the provider doesn't advertise a length. */
internal fun InputStream.readAvatar(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size() + 1))
        if (count < 0) break
        if (count == 0 || count > limit - out.size()) return null
        out.write(buffer, 0, count)
    }
    return if (out.size() == 0) null else out.toByteArray()
}

internal fun decodeAvatar(bytes: ByteArray, maxSide: Int = 256): Bitmap? {
    require(maxSide > 0)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outHeight <= 0 || options.outWidth <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    val longest = maxOf(options.outWidth, options.outHeight)
    while (longest / options.inSampleSize > maxSide) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}
