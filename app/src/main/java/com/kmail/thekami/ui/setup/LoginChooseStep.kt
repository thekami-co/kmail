package com.kmail.thekami.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.components.HOW_TO_USE_URL
import com.kmail.thekami.ui.components.PRIVACY_URL
import com.kmail.thekami.ui.components.openLinkAction
import kotlinx.coroutines.delay

private val ButtonShape = RoundedCornerShape(16.dp)
private val LinkColor = Color.White.copy(alpha = 0.85f)

/**
 * First login step, drawn over a full-screen photo (res/drawable-nodpi/login_bg.jpg).
 * "Help!" (opens the how-to guide) on the left, the "i" button (opens the help dialog) on the
 * right, nothing in the middle, and the sign-in buttons pinned to the bottom. A dark gradient
 * keeps the white text readable in both light and dark mode. This step draws behind the system
 * bars, so it applies the safe-drawing padding itself.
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
    // Spinner on the Google button. Resets by itself if the screen is still here after 3 seconds.
    var googleBusy by remember { mutableStateOf(false) }
    LaunchedEffect(googleBusy) {
        if (googleBusy) {
            delay(3000)
            googleBusy = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.login_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f),
                    0.35f to Color.Black.copy(alpha = 0.10f),
                    0.6f to Color.Black.copy(alpha = 0.25f),
                    1f to Color.Black.copy(alpha = 0.80f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlainLink(stringResource(R.string.login_help_link)) { openLink(HOW_TO_USE_URL) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onHelp) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = stringResource(R.string.credentials_help_description),
                        tint = Color.White,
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
                            Reveal(shown, 0) {
                                GoogleButton(busy = googleBusy) {
                                    if (!googleBusy) {
                                        googleBusy = true
                                        onGoogle()
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Reveal(shown, 1) {
                                FilledTonalButton(
                                    onClick = onOther,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                    shape = ButtonShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = Color.White.copy(alpha = 0.18f),
                                        contentColor = Color.White,
                                    ),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                ) {
                                    Icon(AppIcons.Mail, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.size(10.dp))
                                    Text(stringResource(R.string.login_smtp_imap), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                            Reveal(shown, 2) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    PlainLink(stringResource(R.string.login_other_ways), onOtherWays)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PlainLink(stringResource(R.string.legal_privacy_policy)) { openLink(PRIVACY_URL) }
                                        Text("·", color = LinkColor)
                                        PlainLink(stringResource(R.string.legal_how_to_use)) { openLink(HOW_TO_USE_URL) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Plain text that opens something. No ripple on touch, but it keeps a 48dp touch area and button role. */
@Composable
private fun PlainLink(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = LinkColor)
    }
}

/** White button with the Google "G". Colors are fixed on purpose, so it looks the same in dark mode. */
@Composable
private fun GoogleButton(busy: Boolean, onClick: () -> Unit) {
    val ink = Color(0xFF1F1F1F)
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = ink),
        border = BorderStroke(1.dp, Color(0xFF747775)),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ink)
        } else {
            Icon(GoogleG, contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.size(10.dp))
        Text(stringResource(R.string.login_continue_google), style = MaterialTheme.typography.titleSmall)
    }
}
