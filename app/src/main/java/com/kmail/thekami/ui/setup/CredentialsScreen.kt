package com.kmail.thekami.ui.setup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.HOW_TO_USE_URL
import com.kmail.thekami.ui.components.KmailWordmark
import com.kmail.thekami.ui.components.LegalLinks
import com.kmail.thekami.ui.components.openLinkAction

internal val FieldShape = RoundedCornerShape(16.dp)

@Composable
fun CredentialsScreen(
    state: CredentialsUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onContinue: () -> Unit,
    onScanQr: () -> Unit,
    onImportFile: () -> Unit,
    addingAccount: Boolean = false,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showOtherWays by rememberSaveable { mutableStateOf(false) }
    // false = choose an account-add method, true = enter email and password.
    var showForm by rememberSaveable { mutableStateOf(false) }
    val openLink = openLinkAction()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Entrance animation: skipped when system animations are off, and not replayed on rotation.
    val context = LocalContext.current
    val animate = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var shown by rememberSaveable { mutableStateOf(!animate) }
    LaunchedEffect(Unit) { shown = true }

    val goBack = {
        focusManager.clearFocus()
        keyboard?.hide()
        showForm = false
    }
    BackHandler(enabled = showForm) { goBack() }
    BackHandler(enabled = addingAccount && !showForm) { onClose() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AnimatedContent(
            targetState = showForm,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val offset = if (targetState) 1 else -1
                (
                    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 6 * offset } +
                        fadeIn(tween(300))
                    ) togetherWith (
                    slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 6 * offset } +
                        fadeOut(tween(150))
                    )
            },
            label = "loginStep",
        ) { form ->
            if (!form) {
                if (addingAccount) AddAccountStep(shown = shown, onClose = onClose, onHelp = { showHelp = true }, onOther = { showForm = true }, onScanQr = onScanQr, onImportFile = onImportFile) else LoginChooseStep(
                    shown = shown,
                    onHelp = { showHelp = true },
                    onOther = { showForm = true },
                    onOtherWays = { showOtherWays = true },
                )
            } else {
                LoginFormStep(
                    state = state,
                    onEmailChange = onEmailChange,
                    onPasswordChange = onPasswordChange,
                    onContinue = onContinue,
                    onBack = goBack,
                    onHelp = { showHelp = true },
                )
            }
        }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text(stringResource(R.string.credentials_help_title)) },
            text = { Text(stringResource(R.string.credentials_help_body)) },
            confirmButton = {
                TextButton(onClick = { showHelp = false }) {
                    Text(stringResource(R.string.credentials_help_close))
                }
            },
            dismissButton = {
                TextButton(onClick = { openLink(HOW_TO_USE_URL) }) {
                    Text(stringResource(R.string.legal_how_to_use))
                }
            },
        )
    }

    if (showOtherWays) {
        OtherWaysDialog(
            onDismiss = { showOtherWays = false },
            onScanQr = {
                showOtherWays = false
                onScanQr()
            },
            onImportFile = {
                showOtherWays = false
                onImportFile()
            },
        )
    }
}

@Composable
internal fun TopBar(onHelp: () -> Unit, onBack: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_navigate_up))
            }
        } else {
            Box(Modifier.padding(start = 12.dp)) { KmailWordmark() }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onHelp) {
            Icon(
                imageVector = AppIcons.Info,
                contentDescription = stringResource(R.string.credentials_help_description),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Fades in and slides up a little, one step after the previous section. */
@Composable
internal fun Reveal(visible: Boolean, index: Int, content: @Composable () -> Unit) {
    val delay = index * 70
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxWidth(),
        enter = fadeIn(tween(420, delay, FastOutSlowInEasing)) +
            slideInVertically(tween(420, delay, FastOutSlowInEasing)) { it / 10 },
    ) {
        content()
    }
}

@Composable
internal fun LoginField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String?,
    icon: ImageVector,
    errorText: String?,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    onDone: () -> Unit = {},
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics {
            contentType = if (isPassword) ContentType.Password else ContentType.Username + ContentType.EmailAddress
        },
        label = { Text(label) },
        placeholder = if (placeholder != null) {
            { Text(placeholder) }
        } else {
            null
        },
        singleLine = true,
        isError = errorText != null,
        shape = FieldShape,
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (visible) R.string.login_hide_password else R.string.login_show_password,
                        ),
                    )
                }
            }
        } else {
            null
        },
        supportingText = if (errorText != null) {
            { Text(errorText) }
        } else {
            null
        },
        visualTransformation = if (isPassword && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun OtherWaysDialog(
    onDismiss: () -> Unit,
    onScanQr: () -> Unit,
    onImportFile: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.login_other_ways)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.login_other_ways_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                WayRow(AppIcons.QrScan, stringResource(R.string.credentials_scan_qr), onScanQr)
                WayRow(AppIcons.FolderOpen, stringResource(R.string.credentials_import_file), onImportFile)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.credentials_help_close))
            }
        },
    )
}

@Composable
private fun WayRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
