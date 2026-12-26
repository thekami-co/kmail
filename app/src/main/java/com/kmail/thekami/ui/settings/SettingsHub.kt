package com.kmail.thekami.ui.settings

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.support.SupportSection

data class SettingsEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String? = null,
    val external: Boolean = false,
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
fun SettingsHub(
    accountsCount: Int,
    themeSummary: String,
    signatureSummary: String,
    syncSummary: String,
    linksSummary: String,
    appIconSummary: String,
    lockSummary: String,
    versionName: String,
    onAccounts: () -> Unit,
    onSignature: () -> Unit,
    onInbox: () -> Unit,
    onLinks: () -> Unit,
    onSenders: () -> Unit,
    onAppearance: () -> Unit,
    onAppIcon: () -> Unit,
    onLanguage: () -> Unit,
    onSync: () -> Unit,
    onPrivacy: () -> Unit,
    onAbout: () -> Unit,
    onAdvanced: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Spacer(Modifier.height(8.dp))
        SettingsGroup(
            title = null,
            entries = listOf(
                SettingsEntry(
                    AppIcons.AccountCircle,
                    stringResource(R.string.settings_accounts),
                    pluralStringResource(R.plurals.settings_accounts_count, accountsCount, accountsCount),
                    onClick = onAccounts,
                ),
            ),
        )
        SettingsGroup(
            title = stringResource(R.string.settings_group_mail),
            entries = listOf(
                SettingsEntry(AppIcons.Inbox, stringResource(R.string.settings_inbox), stringResource(R.string.settings_summary_inbox), onClick = onInbox),
                SettingsEntry(AppIcons.Image, stringResource(R.string.settings_images), stringResource(R.string.settings_summary_images), onClick = onSenders),
                SettingsEntry(AppIcons.NoteEdit, stringResource(R.string.settings_signature_title), signatureSummary, onClick = onSignature),
                SettingsEntry(AppIcons.Sync, stringResource(R.string.settings_sync), syncSummary, onClick = onSync),
            ),
        )
        SettingsGroup(
            title = stringResource(R.string.settings_group_personalize),
            entries = buildList {
                add(SettingsEntry(AppIcons.Palette, stringResource(R.string.settings_appearance), themeSummary, onClick = onAppearance))
                add(SettingsEntry(AppIcons.Image, stringResource(R.string.settings_app_icon), appIconSummary, onClick = onAppIcon))
                add(SettingsEntry(AppIcons.OpenInNew, stringResource(R.string.settings_links), linksSummary, onClick = onLinks))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(SettingsEntry(AppIcons.Language, stringResource(R.string.settings_language), currentLanguageLabel(), onClick = onLanguage))
                }
            },
        )
        SettingsGroup(
            title = stringResource(R.string.settings_group_security),
            entries = listOf(SettingsEntry(AppIcons.Lock, stringResource(R.string.settings_privacy), lockSummary, onClick = onPrivacy)),
        )
        SupportSection()
        SettingsGroup(
            title = stringResource(R.string.settings_group_about),
            entries = listOf(
                SettingsEntry(AppIcons.Info, stringResource(R.string.settings_about), onClick = onAbout),
                SettingsEntry(AppIcons.Settings, stringResource(R.string.settings_advanced), onClick = onAdvanced),
            ),
        )
        HubFooter(versionName)
    }
}

@Composable
fun SettingsGroup(title: String?, entries: List<SettingsEntry>) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
                modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        Surface(shape = RoundedCornerShape(18.dp), color = scheme.surfaceContainer) {
            Column {
                entries.forEachIndexed { index, entry ->
                    SettingsRow(entry)
                    if (index < entries.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 72.dp), color = scheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(entry: SettingsEntry) {
    val scheme = MaterialTheme.colorScheme
    val rowHeight = if (entry.subtitle == null) 56.dp else 72.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = rowHeight).clickable(onClick = entry.onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(entry.icon, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entry.subtitle != null) {
                Text(entry.subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (entry.trailing != null) {
            entry.trailing.invoke()
        } else {
            Icon(if (entry.external) AppIcons.OpenInNew else AppIcons.ChevronRight, contentDescription = null,
                tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun HubFooter(versionName: String) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.settings_brand), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.settings_version, versionName), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
