package com.kmail.thekami.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.kmail.thekami.data.prefs.LinkMode
import com.kmail.thekami.data.prefs.LinkPrefs

/** Opens a link the way the user chose in Settings. Never throws. Returns false if nothing handled it. */
object LinkOpener {
    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")
    private val BLOCKED_SCHEMES = setOf("javascript", "intent")

    fun open(context: Context, url: String): Boolean {
        val target = normalizedLink(url) ?: return false
        val uri = runCatching { Uri.parse(target) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val web = scheme == "http" || scheme == "https"
        if (web && LinkPrefs.get(context).mode.value == LinkMode.IN_APP && openInApp(context, uri)) return true
        return openExternal(context, uri)
    }

    /** Returns a trimmed link with an allowed explicit scheme, or null for unsafe/malformed input. */
    internal fun normalizedLink(url: String): String? {
        val trimmed = url.trim()
        val scheme = SCHEME.find(trimmed)?.groupValues?.get(1)?.lowercase() ?: return null
        return trimmed.takeIf { scheme !in BLOCKED_SCHEMES }
    }

    private fun openInApp(context: Context, uri: Uri): Boolean = try {
        val tab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()
        if (context !is Activity) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(context, uri)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun openExternal(context: Context, uri: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
