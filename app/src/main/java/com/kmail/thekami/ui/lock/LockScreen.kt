package com.kmail.thekami.ui.lock

import com.kmail.thekami.ui.components.AppIcons
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmail.thekami.R
import com.kmail.thekami.data.security.PinVerify
import com.kmail.thekami.ui.components.AuthPrimaryButton
import com.kmail.thekami.ui.components.KmailWordmark
import com.kmail.thekami.ui.components.authFieldColors
import kotlinx.coroutines.launch

/** Covers the whole app and swallows touches. The app underneath keeps its state. */
@Composable
fun LockScreen(
    biometricAvailable: Boolean,
    onVerify: suspend (String) -> PinVerify,
    onBiometric: () -> Unit,
    recovery: RecoveryActions? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var pin by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PinVerify?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler { (context as? Activity)?.moveTaskToBack(true) }
    LaunchedEffect(biometricAvailable) { if (biometricAvailable) onBiometric() }

    val submit = {
        if (!busy && result !is PinVerify.Locked && pin.length >= 4) {
            scope.launch {
                busy = true
                val r = onVerify(pin)
                result = r
                if (r !is PinVerify.Ok) pin = ""
                busy = false
            }
        }
        Unit
    }
    LaunchedEffect(result is PinVerify.Locked) {
        val wait = (result as? PinVerify.Locked)?.seconds ?: return@LaunchedEffect
        val until = android.os.SystemClock.elapsedRealtime() + wait * 1000L
        while (result is PinVerify.Locked) {
            kotlinx.coroutines.delay(1000)
            val left = (until - android.os.SystemClock.elapsedRealtime() + 999L) / 1000L
            result = if (left > 0) PinVerify.Locked(left) else null
        }
    }
    val error = when (val r = result) {
        PinVerify.Wrong -> stringResource(R.string.lock_wrong)
        is PinVerify.Locked -> stringResource(R.string.lock_wait, r.seconds.toInt())
        else -> null
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        color = scheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KmailWordmark(
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Icon(
                    AppIcons.Lock,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(R.string.lock_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(12.dp))
                TextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.lock_pin_label)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        textAlign = TextAlign.Center,
                        letterSpacing = 8.sp,
                    ),
                    isError = error != null,
                    supportingText = { if (error != null) Text(error) },
                    visualTransformation = PasswordVisualTransformation(),
                    colors = authFieldColors(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                AuthPrimaryButton(
                    text = stringResource(R.string.lock_unlock),
                    onClick = { submit() },
                    enabled = pin.length >= 4 && !busy && result !is PinVerify.Locked,
                )
                if (biometricAvailable) {
                    TextButton(onClick = onBiometric) {
                        Icon(AppIcons.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.lock_biometric))
                    }
                }
                if (recovery != null) {
                    TextButton(onClick = { showRecovery = true }) {
                        Text(stringResource(R.string.lock_forgot))
                    }
                }
            }
        }
    }

    if (showRecovery && recovery != null) {
        RecoveryFlow(recovery) { showRecovery = false }
    }
}
