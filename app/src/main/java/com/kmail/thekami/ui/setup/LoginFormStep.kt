package com.kmail.thekami.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.domain.model.ProviderPresets
import com.kmail.thekami.domain.model.SuggestionNote
import com.kmail.thekami.domain.model.normalizeEmail
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.LegalLinks
import com.kmail.thekami.ui.components.NoteBanner

/**
 * Step 1 of 3 for a custom email account (IMAP/SMTP): email and password. The server screens come
 * next and are filled in from the email address. A hint appears while typing if the provider is
 * known to need an app password, so people learn it before the connection fails.
 */
@Composable
internal fun LoginFormStep(
    state: CredentialsUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Only the notes that matter before connecting. The "we guessed" note stays on the server screen.
    val gmailUnsupported = state.email.trim().substringAfterLast('@', "").lowercase() in setOf("gmail.com", "googlemail.com")
    val hint = remember(state.email) {
        val note = normalizeEmail(state.email)?.let { ProviderPresets.suggest(it)?.note }
        if (note == SuggestionNote.APP_PASSWORD_REQUIRED || note == SuggestionNote.OAUTH_MAY_BE_REQUIRED) {
            note?.hintRes()
        } else {
            null
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onHelp = onHelp, onBack = onBack)
        // The links live inside the scrolling area: they must not ride up with the keyboard.
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                StepIndicator(current = 1, total = 3)
                Text(
                    text = stringResource(R.string.credentials_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 20.dp).semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.credentials_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (gmailUnsupported) {
                    NoteBanner(stringResource(R.string.gmail_not_supported), Modifier.padding(top = 16.dp))
                } else if (hint != null) {
                    NoteBanner(stringResource(hint), Modifier.padding(top = 16.dp))
                }
                LoginField(
                    value = state.email,
                    onValueChange = onEmailChange,
                    label = stringResource(R.string.credentials_email_label),
                    placeholder = "name@example.com",
                    icon = AppIcons.Mail,
                    errorText = if (state.emailError) stringResource(R.string.credentials_email_error) else null,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    modifier = Modifier.padding(top = 24.dp).focusRequester(focus),
                )
                LoginField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = stringResource(R.string.login_password_label),
                    placeholder = null,
                    icon = AppIcons.Lock,
                    errorText = if (state.passwordError) stringResource(R.string.login_password_error) else null,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    onDone = onContinue,
                    isPassword = true,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Button(
                    onClick = onContinue,
                    modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 56.dp),
                    shape = FieldShape,
                ) {
                    Text(stringResource(R.string.credentials_continue), style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = stringResource(R.string.form_auto_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                Spacer(Modifier.height(32.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LegalLinks() }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** Three thin bars and "Step 1 of 3". The bars are decoration, so screen readers get only the text. */
@Composable
private fun StepIndicator(current: Int, total: Int) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(total) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (index < current) scheme.primary else scheme.outlineVariant),
                )
            }
        }
        Text(
            text = stringResource(R.string.setup_step_format, current, total),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}
