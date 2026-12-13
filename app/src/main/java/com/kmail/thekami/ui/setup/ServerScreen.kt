package com.kmail.thekami.ui.setup

import com.kmail.thekami.ui.components.AppIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.domain.model.ConnectionSecurity
import com.kmail.thekami.domain.model.ServerFormError
import com.kmail.thekami.ui.components.AuthLayout
import com.kmail.thekami.ui.components.AuthPrimaryButton
import com.kmail.thekami.ui.components.AuthTextField
import com.kmail.thekami.ui.components.NoteBanner

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerScreen(
    title: String,
    hint: String?,
    state: ServerUiState,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onSecurityChange: (ConnectionSecurity) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    continueLabel: String,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuthLayout(
        title = title,
        modifier = modifier,
        onBack = onBack,
        bottomBar = { AuthPrimaryButton(text = continueLabel, onClick = onContinue) },
    ) {
        if (hint != null) NoteBanner(hint)

            AuthTextField(
                value = state.form.host,
                onValueChange = onHostChange,
                label = stringResource(R.string.server_host_label),
                icon = AppIcons.Server,
                errorText = if (ServerFormError.HOST_INVALID in state.errors) {
                    stringResource(R.string.server_host_error)
                } else {
                    null
                },
                keyboardType = KeyboardType.Uri,
            )
            AuthTextField(
                value = state.form.port,
                onValueChange = onPortChange,
                label = stringResource(R.string.server_port_label),
                errorText = if (ServerFormError.PORT_INVALID in state.errors) {
                    stringResource(R.string.server_port_error)
                } else {
                    null
                },
                keyboardType = KeyboardType.Number,
            )

        Text(
            text = stringResource(R.string.server_security_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecurityChip(
                selected = state.form.security == ConnectionSecurity.SSL_TLS,
                label = stringResource(R.string.server_security_tls),
                onClick = { onSecurityChange(ConnectionSecurity.SSL_TLS) },
            )
            SecurityChip(
                selected = state.form.security == ConnectionSecurity.STARTTLS,
                label = stringResource(R.string.server_security_starttls),
                onClick = { onSecurityChange(ConnectionSecurity.STARTTLS) },
            )
        }

        AuthTextField(
            value = state.form.username,
            onValueChange = onUsernameChange,
            label = stringResource(R.string.server_username_label),
            icon = AppIcons.Account,
            errorText = if (ServerFormError.USERNAME_EMPTY in state.errors) {
                stringResource(R.string.server_username_error)
            } else {
                null
            },
            keyboardType = KeyboardType.Email,
        )

        PasswordField(
            value = state.password,
            onValueChange = onPasswordChange,
            isError = state.passwordError,
            imeAction = ImeAction.Done,
            onDone = onContinue,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SecurityChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
    )
}
