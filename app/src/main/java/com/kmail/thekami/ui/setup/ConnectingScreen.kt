package com.kmail.thekami.ui.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import com.kmail.thekami.ui.components.KmailSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.ErrorState
import com.kmail.thekami.ui.components.StateLayout

@Composable
fun ConnectingScreen(
    state: ConnectState,
    onRetry: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onManual: (() -> Unit)? = null,
) {
    if (state is ConnectState.Failed) {
        val editSettings: (@Composable () -> Unit)? = if (onBack == null && onManual == null) null else {
            {
                if (onManual != null) TextButton(onClick = onManual) { Text(stringResource(R.string.account_manual_setup)) }
                if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.settings_navigate_up)) }
            }
        }
        ErrorState(
            title = stringResource(state.failure.titleRes()),
            message = stringResource(state.failure.messageRes()),
            retryLabel = stringResource(R.string.connecting_retry),
            onRetry = onRetry,
            modifier = modifier.safeDrawingPadding(),
            secondaryAction = editSettings,
        )
        return
    }
    // Index of the step that is running now. Steps before it are done.
    val current = when (state) {
        is ConnectState.Testing -> if (state.stage == ConnectStage.DISCOVERING) -1 else state.stage.ordinal
        is ConnectState.Connected -> 3
        else -> 0
    }
    StateLayout(modifier.safeDrawingPadding()) {
        Text(
            text = stringResource(R.string.connecting_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (current < 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KmailSpinner(size = 22.dp)
                    Text(stringResource(R.string.account_discovering))
                }
            }
            StageRow(R.string.incoming_title, index = 0, current = current)
            StageRow(R.string.outgoing_title, index = 1, current = current)
            StageRow(R.string.connecting_step_saving, index = 2, current = current)
        }
        if (onBack != null) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.reader_link_cancel)) }
        }
    }
}

@Composable
private fun StageRow(@StringRes label: Int, index: Int, current: Int) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            when {
                index < current -> Icon(AppIcons.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                index == current -> KmailSpinner(size = 18.dp)
                else -> Box(Modifier.size(10.dp).border(1.5.dp, scheme.outline, CircleShape))
            }
        }
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.bodyLarge,
            color = if (index <= current) scheme.onSurface else scheme.onSurfaceVariant,
        )
    }
}
