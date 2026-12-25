package com.kmail.thekami.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.kmail.thekami.ui.theme.rememberReducedMotion
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R

/**
 * The message being replied to. It stays out of the way behind a small "•••" button, and is added
 * to the sent message under your text and signature.
 */
@Composable
internal fun QuoteBlock(quote: String, onRemove: () -> Unit) {
    if (quote.isBlank()) return
    val reduced = rememberReducedMotion()
    var open by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val parts = remember(quote) { ComposeBody.quoteParts(quote) }
    val toggleLabel = stringResource(R.string.compose_quote_toggle)

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        Surface(
            onClick = { open = !open },
            shape = RoundedCornerShape(12.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.semantics { contentDescription = toggleLabel },
        ) {
            Text(
                "\u2022\u2022\u2022",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = if (reduced) EnterTransition.None else expandVertically(tween(240)) + fadeIn(tween(240)),
            exit = if (reduced) ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(160)),
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                Text(parts.first, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Row(Modifier.padding(top = 8.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.outlineVariant))
                    Text(
                        parts.second,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                TextButton(onClick = onRemove) { Text(stringResource(R.string.compose_quote_remove)) }
            }
        }
    }
}
