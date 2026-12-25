package com.kmail.thekami.ui.home

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.graphics.Bitmap
import com.kmail.thekami.ui.components.decodeAvatar
import com.kmail.thekami.ui.components.readAvatar
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Sender profile pictures from Gravatar. Only an MD5 hash of the address leaves the device.
 * Pictures are kept in memory and in the cache folder. Senders with no picture are remembered for
 * a week so the list never asks again on every scroll.
 */
object SenderPhotos {
    private const val MISS_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_BYTES = 300_000

    private val memory = object : LruCache<String, Bitmap>(((Runtime.getRuntime().maxMemory() / 1024) / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val missing = LruCache<String, Long>(1024)
    private const val CONTACT_BYTES = 2 * 1024 * 1024
    private val gate = Semaphore(4)

    private sealed interface Fetched {
        class Bytes(val data: ByteArray, val decoded: Bitmap? = null) : Fetched
        data object NoPhoto : Fetched
        data object Failed : Fetched
    }

    /** The picture if it is already in memory, so rows that scroll back in show it with no flicker. */
    fun cached(email: String): ImageBitmap? = memory.get(keyOf(email))?.asImageBitmap()

    suspend fun load(context: Context, email: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = keyOf(email)
        memory.get(key)?.let { return@withContext it.asImageBitmap() }
        if ((missing.get(key) ?: 0L) > System.currentTimeMillis()) return@withContext null

        val dir = File(context.applicationContext.cacheDir, "sender-photos-v2").apply { mkdirs() }
        val photoFile = File(dir, "$key.img")
        val noneFile = File(dir, "$key.none")

        if (photoFile.exists()) {
            val bitmap = runCatching {
                photoFile.inputStream().use { it.readAvatar(CONTACT_BYTES) }?.let { decodeAvatar(it) }
            }.getOrNull()
            if (bitmap != null) {
                memory.put(key, bitmap)
                return@withContext bitmap.asImageBitmap()
            }
            photoFile.delete()
        }
        contactPhoto(context, email)?.let { data ->
            decodeAvatar(data)?.let { bitmap ->
                runCatching { photoFile.writeBytes(data) }
                memory.put(key, bitmap)
                return@withContext bitmap.asImageBitmap()
            }
        }
        if (noneFile.exists() && System.currentTimeMillis() - noneFile.lastModified() < MISS_TTL_MS) {
            missing.put(key, noneFile.lastModified() + MISS_TTL_MS)
            return@withContext null
        }

        when (val result = gate.withPermit { fetch(key, email) }) {
            is Fetched.Bytes -> {
                val bitmap = result.decoded ?: decodeAvatar(result.data)
                if (bitmap == null) {
                    missing.put(key, System.currentTimeMillis() + 60_000L)
                    null
                } else {
                    runCatching { photoFile.writeBytes(result.data) }
                    memory.put(key, bitmap)
                    bitmap.asImageBitmap()
                }
            }
            Fetched.NoPhoto -> {
                runCatching { noneFile.writeText("") }
                missing.put(key, System.currentTimeMillis() + MISS_TTL_MS)
                null
            }
            Fetched.Failed -> {
                // A transient network failure shouldn't hide this sender for the entire session.
                missing.put(key, System.currentTimeMillis() + 60_000L)
                null
            }
        }
    }

    private fun fetch(key: String, email: String): Fetched = try {
        val connection = URL("https://www.gravatar.com/avatar/$key?s=128&d=404").openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        try {
            when (connection.responseCode) {
                200 -> {
                    val data = connection.inputStream.use { it.readAvatar(MAX_BYTES) }
                    if (data != null) Fetched.Bytes(data) else Fetched.Failed
                }
                404 -> fetchDomain(email)
                else -> Fetched.Failed
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        Fetched.Failed
    }

    /** The photo saved for this address in the phone's contacts, if the contacts permission is granted. */
    private fun contactPhoto(context: Context, email: String): ByteArray? {
        val app = context.applicationContext
        if (app.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        return runCatching {
            val lookup = Uri.withAppendedPath(
                ContactsContract.CommonDataKinds.Email.CONTENT_LOOKUP_URI,
                Uri.encode(email.trim()),
            )
            app.contentResolver.query(
                lookup,
                arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, cursor.getLong(0))
                ContactsContract.Contacts.openContactPhotoInputStream(app.contentResolver, uri, false)
                    ?.use { it.readAvatar(CONTACT_BYTES) }
            }
        }.getOrNull()
    }

    private val FREE_MAIL = setOf(
        "yahoo.com", "outlook.com", "hotmail.com", "live.com", "msn.com",
        "icloud.com", "me.com", "proton.me", "protonmail.com", "aol.com", "yandex.com", "yandex.ru",
        "gmx.com", "mail.com", "zoho.com", "aster.cx", "tutanota.com", "tuta.com",
    )
    private val SECOND_LEVEL = setOf("co", "com", "org", "net", "gov", "edu", "ac")

    /** anthropic.com for mail.anthropic.com, and example.com.bd for x.example.com.bd. Null for free mail. */
    private fun brandDomain(email: String): String? {
        val host = email.substringAfterLast('@', "").trim().lowercase()
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val keep = if (parts.size >= 3 && parts.last().length == 2 && parts[parts.size - 2] in SECOND_LEVEL) 3 else 2
        val domain = parts.takeLast(keep).joinToString(".")
        return if (domain in FREE_MAIL) null else domain
    }

    /** No Gravatar: use the logo of the sender's company site. Only the domain is sent. */
    private fun fetchDomain(email: String): Fetched {
        val domain = brandDomain(email) ?: return Fetched.NoPhoto
        return try {
            val connection = URL("https://www.google.com/s2/favicons?domain=$domain&sz=128").openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            try {
                when (connection.responseCode) {
                    200 -> {
                        val data = connection.inputStream.use { it.readAvatar(MAX_BYTES) } ?: return Fetched.Failed
                        val bitmap = decodeAvatar(data)
                        if (bitmap != null && bitmap.width >= 32) Fetched.Bytes(data, bitmap) else Fetched.NoPhoto
                    }
                    404 -> Fetched.NoPhoto
                    else -> Fetched.Failed
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            Fetched.Failed
        }
    }

    private fun keyOf(email: String): String =
        MessageDigest.getInstance("MD5")
            .digest(email.trim().lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }
}
