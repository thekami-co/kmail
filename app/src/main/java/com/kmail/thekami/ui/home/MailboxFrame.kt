package com.kmail.thekami.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kmail.thekami.ui.components.readablePane

@Composable
internal fun MailboxFrame(
    modifier: Modifier,
    drawerState: DrawerState,
    gesturesEnabled: Boolean,
    drawer: @Composable (Boolean) -> Unit,
    content: @Composable (Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Leave room for the sender, timestamp and actions after the 300 dp sidebar.
        val pinned = maxWidth >= (if (LocalDensity.current.fontScale > 1.3f) 960.dp else 840.dp) && maxHeight >= 480.dp
        if (pinned) {
            LaunchedEffect(drawerState) { if (drawerState.isOpen) drawerState.snapTo(DrawerValue.Closed) }
            Row(Modifier.fillMaxSize()) {
                drawer(true)
                VerticalDivider()
                Box(Modifier.weight(1f).readablePane(960.dp)) { content(true) }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = gesturesEnabled,
                drawerContent = { drawer(false) },
            ) { content(false) }
        }
    }
}
