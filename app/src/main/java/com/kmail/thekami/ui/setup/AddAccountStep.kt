package com.kmail.thekami.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import kotlinx.coroutines.delay

private val CardShape = RoundedCornerShape(20.dp)

/**
 * Login step for someone who already has an account and is adding another one. It looks calmer than
 * the first-launch screen: no photo, a back arrow, and every way to add an account is a visible row.
 */
@Composable
internal fun AddAccountStep(
    shown: Boolean,
    onClose: () -> Unit,
    onHelp: () -> Unit,
    onGoogle: () -> Unit,
    onOther: () -> Unit,
    onScanQr: () -> Unit,
    onImportFile: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // Spinner on the Google row. Resets by itself if the screen is still here after 3 seconds.
    var googleBusy by remember { mutableStateOf(false) }
    LaunchedEffect(googleBusy) {
        if (googleBusy) {
            delay(3000)
            googleBusy = false
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(AppIcons.Back, contentDescription = stringResource(R.string.login_back))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onHelp) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = stringResource(R.string.credentials_help_description),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                Reveal(shown, 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.add_account_title),
                            style = MaterialTheme.typography.headlineLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(R.string.add_account_subtitle),
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                Reveal(shown, 1) {
                    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OptionCard(
                            leading = {
                                if (googleBusy) {
                                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(GoogleG, contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(24.dp))
                                }
                            },
                            title = stringResource(R.string.provider_google_title),
                            subtitle = stringResource(R.string.provider_google_sub),
                            onClick = {
                                if (!googleBusy) {
                                    googleBusy = true
                                    onGoogle()
                                }
                            },
                        )
                        OptionCard(
                            leading = {
                                Icon(AppIcons.At, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                            },
                            title = stringResource(R.string.provider_other_title),
                            subtitle = stringResource(R.string.provider_other_sub),
                            onClick = onOther,
                        )
                    }
                }
                Reveal(shown, 2) {
                    Column(Modifier.padding(top = 28.dp)) {
                        Text(
                            text = stringResource(R.string.add_account_more),
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                        )
                        MoreRow(AppIcons.QrScan, stringResource(R.string.credentials_scan_qr), onScanQr)
                        MoreRow(AppIcons.FolderOpen, stringResource(R.string.credentials_import_file), onImportFile)
                    }
                }
                Reveal(shown, 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Lock, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = stringResource(R.string.login_privacy_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionCard(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(scheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(44.dp).background(scheme.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) { leading() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}

@Composable
private fun MoreRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}
