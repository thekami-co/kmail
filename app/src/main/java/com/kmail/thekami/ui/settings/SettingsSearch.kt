package com.kmail.thekami.ui.settings

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import kotlin.math.hypot

private val Smooth = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** One thing you can find. [page] is the name of the settings page it lives on. */
private class SettingsHit(
    val title: String,
    val parent: String?,
    val icon: ImageVector,
    val page: String,
    val isPage: Boolean = false,
)

@Composable
private fun settingsIndex(): List<SettingsHit> {
    val accounts = stringResource(R.string.settings_accounts)
    val signature = stringResource(R.string.settings_signature_title)
    val appearance = stringResource(R.string.settings_appearance)
    val language = stringResource(R.string.settings_language)
    val sync = stringResource(R.string.settings_sync)
    val privacy = stringResource(R.string.settings_privacy)
    val inbox = stringResource(R.string.settings_inbox)
    val links = stringResource(R.string.settings_links)
    val about = stringResource(R.string.settings_about)
    val images = stringResource(R.string.settings_images)
    return buildList {
        fun page(title: String, icon: ImageVector, key: String) = add(SettingsHit(title, null, icon, key, true))
        fun item(title: String, parent: String, icon: ImageVector, key: String) =
            add(SettingsHit(title, parent, icon, key))

        page(accounts, AppIcons.AccountCircle, "Accounts")
        item(stringResource(R.string.home_add_account), accounts, AppIcons.AddAccount, "Accounts")
        item(stringResource(R.string.transfer_title), accounts, AppIcons.QrCode, "Accounts")

        page(inbox, AppIcons.Inbox, "Inbox")
        item(stringResource(R.string.inbox_photos), inbox, AppIcons.Image, "Inbox")
        item(stringResource(R.string.inbox_swipe_right), inbox, AppIcons.Archive, "Inbox")
        item(stringResource(R.string.inbox_swipe_left), inbox, AppIcons.Trash, "Inbox")

        page(images, AppIcons.Image, "Senders")
        item(stringResource(R.string.senders_mode_title), images, AppIcons.Image, "Senders")
        item(stringResource(R.string.senders_approved), images, AppIcons.At, "Senders")

        page(signature, AppIcons.NoteEdit, "Signature")
        item(stringResource(R.string.settings_signature_enabled), signature, AppIcons.NoteEdit, "Signature")
        item(stringResource(R.string.settings_signature_default), signature, AppIcons.NoteEdit, "Signature")

        page(sync, AppIcons.Sync, "Sync")
        item(stringResource(R.string.settings_bg_sync), sync, AppIcons.Sync, "Sync")
        item(stringResource(R.string.settings_interval), sync, AppIcons.Sync, "Sync")
        item(stringResource(R.string.settings_notifications), sync, AppIcons.Mail, "Sync")
        item(stringResource(R.string.settings_hide_content), sync, AppIcons.EyeOff, "Sync")

        page(appearance, AppIcons.Palette, "Appearance")
        item(stringResource(R.string.appearance_theme), appearance, AppIcons.Palette, "Appearance")
        item(stringResource(R.string.appearance_amoled), appearance, AppIcons.Palette, "Appearance")
        item(stringResource(R.string.appearance_color), appearance, AppIcons.Palette, "Appearance")
        page(stringResource(R.string.settings_app_icon), AppIcons.Image, "AppIcon")

        page(links, AppIcons.OpenInNew, "Links")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            page(language, AppIcons.Language, "Language")
        }

        page(privacy, AppIcons.Lock, "Privacy")
        item(stringResource(R.string.settings_app_lock), privacy, AppIcons.Lock, "Privacy")
        item(stringResource(R.string.settings_biometric), privacy, AppIcons.Fingerprint, "Privacy")
        item(stringResource(R.string.settings_recovery), privacy, AppIcons.Lock, "Privacy")
        item(stringResource(R.string.settings_auto_lock), privacy, AppIcons.Lock, "Privacy")

        page(about, AppIcons.Info, "About")
        val advanced = stringResource(R.string.settings_advanced)
        page(advanced, AppIcons.Settings, "Advanced")
        item(stringResource(R.string.settings_developer_mode), advanced, AppIcons.Settings, "Advanced")
        item(stringResource(R.string.settings_privacy_policy), about, AppIcons.Info, "About")
        item(stringResource(R.string.legal_how_to_use), about, AppIcons.Info, "About")
    }
}

/** The search pill. It grows out from the right, where the search icon was. */
@Composable
internal fun SettingsSearchBar(open: Boolean, reducedMotion: Boolean, query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val reveal = remember { Animatable(0f) }
    val closingContent = remember { derivedStateOf { reveal.value > 0f } }
    LaunchedEffect(open, reducedMotion) {
        if (!open) focusManager.clearFocus()
        val destination = if (open) 1f else 0f
        if (reducedMotion) reveal.snapTo(destination) else reveal.animateTo(destination, tween(275, easing = Smooth))
        if (open) focus.requestFocus()
    }
    if (open || closingContent.value) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .drawWithCache {
                    val inset = 20.dp.toPx()
                    val center = Offset(if (layoutDirection == LayoutDirection.Ltr) size.width - inset else inset, size.height / 2)
                    val maxRadius = hypot(size.width, size.height)
                    val path = Path()
                    onDrawWithContent {
                        val progress = reveal.value
                        if (progress >= 1f) drawContent()
                        else if (progress > 0f) {
                            path.reset()
                            path.addOval(Rect(center, maxRadius * progress))
                            clipPath(path) { this@onDrawWithContent.drawContent() }
                        }
                    }
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = open, onClick = { focusManager.clearFocus(); onClose() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_navigate_up))
                }
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    enabled = open,
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text(stringResource(R.string.settings_search)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                if (open && query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(AppIcons.Close, contentDescription = stringResource(R.string.settings_search_clear))
                    }
                }
            }
        }
    }
}

/** The results fade below the pill without moving or being clipped by the reveal. */
@Composable
internal fun SettingsSearchResults(query: String, padding: PaddingValues, reducedMotion: Boolean, onOpen: (String) -> Unit) {
    val all = settingsIndex()
    val q = query.trim()
    val hits = if (q.isEmpty()) {
        all.filter { it.isPage }
    } else {
        all.filter { it.title.contains(q, ignoreCase = true) || it.parent?.contains(q, ignoreCase = true) == true }
            .sortedBy { if (it.title.startsWith(q, ignoreCase = true)) 0 else 1 }
    }
    val focusManager = LocalFocusManager.current
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
    AnimatedVisibility(
        visibleState = appear,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(durationMillis = 140, delayMillis = 135)),
    ) {
        if (hits.isEmpty()) {
            Box(content, contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.settings_search_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(content, contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    SettingsGroup(
                        title = null,
                        entries = hits.map { hit ->
                            SettingsEntry(
                                icon = hit.icon,
                                title = hit.title,
                                subtitle = hit.parent,
                                onClick = { focusManager.clearFocus(); onOpen(hit.page) },
                            )
                        },
                    )
                }
            }
        }
    }
}
