package com.kmail.thekami.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons

/** The title of the composer. For a reply or forward it is a button that switches between Reply, Reply all and Forward. */
@Composable
internal fun ModeTitle(mode: String, enabled: Boolean, onSwitch: (String) -> Unit) {
    val titleRes = when (mode) {
        "reply" -> R.string.compose_reply
        "replyall" -> R.string.compose_mode_reply_all
        "forward" -> R.string.compose_forward
        "draft" -> R.string.compose_draft
        else -> R.string.compose_new
    }
    val switchable = mode == "reply" || mode == "replyall" || mode == "forward"
    if (!switchable) {
        Text(stringResource(titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled) { open = true }
                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(titleRes), modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(AppIcons.ChevronDown, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(20.dp))
        }
        DropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = scheme.surfaceContainerHigh,
        ) {
            listOf(
                Triple("reply", R.string.compose_reply, AppIcons.Reply),
                Triple("replyall", R.string.compose_mode_reply_all, AppIcons.ReplyAll),
                Triple("forward", R.string.compose_forward, AppIcons.Forward),
            ).forEach { (value, label, icon) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    trailingIcon = {
                        if (value == mode) Icon(AppIcons.Check, contentDescription = null, tint = scheme.primary)
                    },
                    onClick = { open = false; onSwitch(value) },
                )
            }
        }
    }
}
