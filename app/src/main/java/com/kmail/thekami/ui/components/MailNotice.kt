package com.kmail.thekami.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R

/** Inline feedback that stays readable across light, dark and AMOLED palettes. */
@Composable
internal fun MailNotice(
    text: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val stackAction = action != null && (LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.2f)
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = if (action == null && onDismiss == null) 14.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(AppIcons.Info, null, Modifier.size(20.dp), tint = colors.error)
            Column(Modifier.weight(1f).padding(top = 12.dp, bottom = if (stackAction) 0.dp else 12.dp)) {
                Text(text, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
                if (stackAction) action?.invoke()
            }
            if (!stackAction) action?.invoke()
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, stringResource(R.string.notice_dismiss), Modifier.size(18.dp))
                }
            }
        }
    }
}
