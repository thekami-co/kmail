package com.kmail.thekami.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.HOW_TO_USE_URL
import com.kmail.thekami.ui.components.LegalLinks
import com.kmail.thekami.ui.components.openLinkAction

private val ButtonShape = RoundedCornerShape(16.dp)

/**
 * First login step. "Help!" (opens the how-to guide) on the left, the "i" button (opens the help
 * dialog) on the right, nothing in the middle, and the two sign-in buttons pinned to the bottom.
 * The bottom part scrolls only when the screen is too small (landscape, large font).
 */
@Composable
internal fun LoginChooseStep(
    shown: Boolean,
    onHelp: () -> Unit,
    onGoogle: () -> Unit,
    onOther: () -> Unit,
    onOtherWays: () -> Unit,
) {
    val openLink = openLinkAction()
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { openLink(HOW_TO_USE_URL) }) {
                Text(stringResource(R.string.login_help_link), style = MaterialTheme.typography.labelLarge)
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

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val viewport = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewport)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                        Reveal(shown, 0) { GoogleButton(onGoogle) }
                        Spacer(Modifier.height(12.dp))
                        Reveal(shown, 1) {
                            FilledTonalButton(
                                onClick = onOther,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = ButtonShape,
                            ) {
                                Icon(Icons.Rounded.Mail, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.size(10.dp))
                                Text(stringResource(R.string.login_smtp_imap), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        Reveal(shown, 2) {
                            Column {
                                TextButton(
                                    onClick = onOtherWays,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.login_other_ways), style = MaterialTheme.typography.labelLarge)
                                }
                                LegalLinks()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** White button with the Google "G". Colors are fixed on purpose, so it looks the same in dark mode. */
@Composable
private fun GoogleButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color(0xFF1F1F1F),
        ),
        border = BorderStroke(1.dp, Color(0xFF747775)),
    ) {
        Icon(GoogleG, contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(10.dp))
        Text(stringResource(R.string.login_continue_google), style = MaterialTheme.typography.titleSmall)
    }
}
