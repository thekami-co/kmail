package com.kmail.thekami.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import kotlinx.coroutines.delay

/** Copies without any automatic action, and hides the value from clipboard previews on Android 13+. */
private fun copySensitive(context: Context, label: String, code: String) {
    val clip = ClipData.newPlainText(label, code)
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

/** Inbox row: compact, and its own tap target so it never opens or marks the message read. */
@Composable
internal fun VerificationCodeChip(code: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val label = stringResource(R.string.mail_copy_code_value, code)
    AssistChip(
        modifier = modifier,
        onClick = { copySensitive(context, label, code) },
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        leadingIcon = {
            Icon(
                AppIcons.Copy,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
        shape = RoundedCornerShape(10.dp),
    )
}

/** Reader card between the subject and the sender, with one box per digit. */
@Composable
internal fun VerificationCodeCard(code: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.mail_verification_code)
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.mail_verification_code),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            // Digits always read and lay out left to right, even in a right-to-left locale.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = 6.dp
                    val boxWidth = minOf(52.dp, (maxWidth - gap * (code.length - 1)) / code.length)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        code.forEach { digit ->
                            Box(
                                Modifier
                                    .width(boxWidth)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(scheme.surfaceContainerLowest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    digit.toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                    // One accessibility node per digit, so TalkBack reads them in turn.
                                    modifier = Modifier.clearAndSetSemantics {
                                        contentDescription = digit.toString()
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.mail_verification_found),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (!copied) {
                        copySensitive(context, label, code)
                        copied = true
                    }
                },
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(
                    if (copied) AppIcons.Check else AppIcons.Copy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (copied) R.string.mail_code_copied else R.string.mail_copy_code))
            }
        }
    }
}
