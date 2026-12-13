package com.kmail.thekami.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kmail.thekami.R
import com.kmail.thekami.mail.VerificationCode
import kotlinx.coroutines.delay

@Composable
internal fun VerificationCodeChip(subject: String, text: String, receivedAt: Long, modifier: Modifier = Modifier) {
    val code = remember(subject, text, receivedAt) {
        if (VerificationCode.ageRemaining(receivedAt, System.currentTimeMillis()) > 0) {
            VerificationCode.find(subject, text)
        } else null
    } ?: return
    val available by produceState(true, code, receivedAt) {
        val remaining = VerificationCode.ageRemaining(receivedAt, System.currentTimeMillis())
        value = remaining > 0
        delay(remaining)
        value = false
    }
    if (!available) return
    val context = LocalContext.current
    val label = stringResource(R.string.mail_copy_code)
    AssistChip(
        modifier = modifier,
        label = { Text(label) },
        onClick = {
            if (VerificationCode.ageRemaining(receivedAt, System.currentTimeMillis()) > 0) {
                val clip = ClipData.newPlainText(label, code)
                // The string key works on earlier SDKs and suppresses sensitive previews on Android 13+.
                clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
            }
        },
    )
}
