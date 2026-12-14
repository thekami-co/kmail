package com.kmail.thekami.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.data.prefs.AppIcon
import com.kmail.thekami.ui.components.AppIconArtwork

@Composable
internal fun AppIconPage(selected: AppIcon, onSelect: (AppIcon) -> Boolean) {
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.selectableGroup()) {
                AppIcon.entries.forEachIndexed { index, icon ->
                    val checked = icon == selected
                    if (index != 0) HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                            .selectable(selected = checked, role = Role.RadioButton) {
                                failed = if (checked && !failed) false else !onSelect(icon)
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AppIconArtwork(icon, Modifier.size(48.dp))
                        Text(stringResource(icon.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        RadioButton(selected = checked, onClick = null)
                    }
                }
            }
        }
        if (failed) {
            Text(
                stringResource(R.string.app_icon_change_error),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
