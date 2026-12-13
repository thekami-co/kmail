package com.kmail.thekami.ui.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.kmail.thekami.R
import com.kmail.thekami.domain.model.ProviderPresets
import com.kmail.thekami.domain.model.SuggestionNote
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.AuthLayout
import com.kmail.thekami.ui.components.AuthPrimaryButton
import com.kmail.thekami.ui.components.NoteBanner
import com.kmail.thekami.ui.components.PRIVACY_URL
import com.kmail.thekami.ui.components.openLinkAction

@Composable
internal fun AccountEntryForm(
    state: CredentialsUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    onTransfer: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val openLink = openLinkAction()
    val domain = state.email.trim().substringAfterLast('@', "").lowercase()
    AuthLayout(
        title = stringResource(R.string.credentials_title),
        subtitle = stringResource(R.string.account_entry_description),
        onBack = onBack,
        modifier = modifier,
    ) {
        LoginField(
            value = state.email,
            onValueChange = onEmailChange,
            label = stringResource(R.string.credentials_email_label),
            placeholder = null,
            icon = AppIcons.Mail,
            errorText = if (state.emailError) stringResource(R.string.credentials_email_error) else null,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
        )
        LoginField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.credentials_password_label),
            placeholder = null,
            icon = AppIcons.Lock,
            errorText = if (state.passwordError) stringResource(R.string.credentials_password_error) else null,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            isPassword = true,
            onDone = onConnect,
        )
        when {
            state.gmailUnsupported || domain == "gmail.com" || domain == "googlemail.com" ->
                NoteBanner(stringResource(R.string.gmail_not_supported))
            ProviderPresets.preset(domain)?.note == SuggestionNote.APP_PASSWORD_REQUIRED ->
                NoteBanner(stringResource(R.string.note_app_password))
        }
        AuthPrimaryButton(stringResource(R.string.account_connect), onClick = onConnect)
        TextButton(onClick = onTransfer, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_transfer_from_device))
        }
        TextButton(onClick = { openLink(PRIVACY_URL) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.legal_privacy_policy))
        }
    }
}
