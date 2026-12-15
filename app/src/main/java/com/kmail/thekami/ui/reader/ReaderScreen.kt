package com.kmail.thekami.ui.reader

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.kmail.thekami.ui.components.LinkOpener
import com.kmail.thekami.ui.components.VerificationCodeCard
import com.kmail.thekami.ui.components.AppIcons
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.zIndex
import com.kmail.thekami.R
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.mail.Mailbox
import com.kmail.thekami.mail.ParsedAttachment
import com.kmail.thekami.ui.components.ErrorState
import com.kmail.thekami.ui.home.InboxPrefs
import com.kmail.thekami.ui.home.SenderPhotos
import com.kmail.thekami.ui.home.actionNoticeText
import com.kmail.thekami.ui.home.folderIcon
import com.kmail.thekami.ui.home.folderLabel
import com.kmail.thekami.ui.setup.messageRes
import com.kmail.thekami.ui.theme.rememberReducedMotion
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    onCompose: (String, Long) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    initialPreview: ReaderPreview? = null,
    vm: ReaderViewModel = hiltViewModel(),
) {
    val pages by vm.pages.collectAsStateWithLifecycle()
    val surface = modifier.background(MaterialTheme.colorScheme.surface)
    ReaderPager(pages, rememberReducedMotion(), vm::settle, surface) { page ->
        if (page === pages.current) {
            val preview = initialPreview?.takeIf { it.messageId == page.messageId }
            ReaderPageContent(page, visible, preview, onBack, onCompose)
        } else {
            val state by page.state.collectAsStateWithLifecycle()
            ReaderPagePreview(state.subject, state.previewSnippet)
        }
    }
}

@Composable
private fun ReaderPagePreview(subject: String, snippet: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp)) {
        Text(
            subject.ifBlank { stringResource(R.string.home_no_subject) },
            style = MaterialTheme.typography.titleLarge,
        )
        if (snippet.isNotBlank()) {
            Text(
                snippet,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderPageContent(
    page: ReaderPage,
    visible: Boolean,
    initialPreview: ReaderPreview?,
    onBack: () -> Unit,
    onCompose: (String, Long) -> Unit,
) {
    val liveState by page.state.collectAsStateWithLifecycle()
    var lastVisibleState by remember { mutableStateOf(liveState) }
    if (visible) SideEffect { lastVisibleState = liveState }
    // Keep the last layout during the exit animation without keeping its WebViews alive.
    val state = if (visible) liveState else lastVisibleState
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var pendingLink by remember { mutableStateOf<String?>(null) }
    var pendingAttachment by remember { mutableStateOf<ParsedAttachment?>(null) }
    // The top bar slides away while reading down and comes back when scrolling up.
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val attachment = pendingAttachment
        pendingAttachment = null
        if (uri != null && attachment != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(attachment.bytes) }
                            ?: error("no stream")
                    }.isSuccess
                }
                Toast.makeText(context, if (ok) R.string.reader_saved else R.string.reader_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(visible, state.finished) { if (visible && state.finished) onBack() }
    val openedBody = state.bodies[state.openedId]
    val bodyScroll = rememberScrollState()
    var replyBarVisible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(bodyScroll) {
        var previous = bodyScroll.value
        snapshotFlow { bodyScroll.value to bodyScroll.maxValue }.collect { (current, end) ->
            if (current >= end) replyBarVisible = true
            else if (current > previous) replyBarVisible = false
            else if (current < previous) replyBarVisible = true
            previous = current
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    if (state.thread.size > 1) {
                        Text(
                            pluralStringResource(R.plurals.reader_thread_count, state.thread.size, state.thread.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_navigate_up))
                    }
                },
                actions = {
                    if (state.thread.isNotEmpty()) {
                        IconButton(onClick = page::archive) {
                            Icon(AppIcons.Archive, contentDescription = stringResource(R.string.home_archive))
                        }
                        IconButton(onClick = page::delete) {
                            Icon(AppIcons.Trash, contentDescription = stringResource(R.string.home_delete))
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(AppIcons.More, contentDescription = stringResource(R.string.reader_more))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reader_mark_unread)) },
                                    leadingIcon = { Icon(AppIcons.MarkUnread, contentDescription = null) },
                                    onClick = { menuOpen = false; page.markUnread() },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_to)) },
                                    leadingIcon = { Icon(AppIcons.Folder, contentDescription = null) },
                                    onClick = { menuOpen = false; showMove = true },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (state.darkView) R.string.reader_original_colors else R.string.reader_dark_view,
                                            ),
                                        )
                                    },
                                    onClick = { menuOpen = false; page.setDarkView(!state.darkView) },
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            val error = state.error
            when {
                state.missing -> Text(
                    stringResource(R.string.reader_missing),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                error != null && openedBody == null -> ErrorState(
                    title = stringResource(R.string.reader_error_title),
                    message = stringResource(error.messageRes()),
                    retryLabel = stringResource(R.string.connecting_retry),
                    onRetry = page::load,
                )
                state.thread.isEmpty() -> when {
                    state.subject.isNotBlank() || state.previewSnippet.isNotBlank() ->
                        ReaderPagePreview(state.subject, state.previewSnippet)
                    initialPreview != null -> ReaderPagePreview(initialPreview.subject, initialPreview.snippet)
                    else -> ReaderSkeleton()
                }
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(bodyScroll).padding(bottom = 112.dp),
                ) {
                    state.notice?.let { notice ->
                        actionNoticeText(notice)?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }

                    // Subject and where the message lives
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.Top) {
                        Text(
                            text = state.subject.ifBlank { stringResource(R.string.home_no_subject) },
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f).padding(top = 10.dp),
                        )
                        StarButton(starred = state.starred, onClick = page::toggleStar)
                    }
                    state.bodies[state.openedId]?.verificationCode?.let { code ->
                        VerificationCodeCard(
                            code,
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                        )
                    }
                    state.openedFolder?.let { folder ->
                        Row(
                            Modifier.padding(start = 16.dp, top = 0.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                folderIcon(folder.role),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                folderLabel(folder),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Hairline()

                    state.thread.forEachIndexed { index, item ->
                        key(item.id) {
                            ThreadEntry(
                                item = item,
                                expanded = item.id in state.expanded,
                                body = state.bodies[item.id],
                                showWebView = visible,
                                loading = item.id in state.loadingBodies,
                                failed = state.failedBodies[item.id],
                                dark = state.darkView,
                                ownEmail = state.ownEmail,
                                onToggle = { page.toggle(item.id) },
                                onCompose = { mode -> onCompose(mode, item.id) },
                                onShowPictures = { page.setAllowRemote(item.id, true) },
                                onSave = { attachment ->
                                    pendingAttachment = attachment
                                    saveLauncher.launch(attachment.fileName)
                                },
                                onLink = { pendingLink = it },
                                onRetry = { page.retryBody(item.id) },
                            )
                        }
                        if (index < state.thread.lastIndex) Hairline()
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            val recipients = (openedBody?.message?.to?.size ?: 0) + (openedBody?.message?.cc?.size ?: 0)
            if (openedBody != null && replyBarVisible) Box(
                Modifier.align(Alignment.BottomCenter).zIndex(1f).imePadding().padding(bottom = 16.dp),
            ) {
                ReplyBar(
                    showReplyAll = recipients > 1,
                    onReply = { onCompose("reply", page.messageId) },
                    onReplyAll = { onCompose("replyall", page.messageId) },
                    onForward = { onCompose("forward", page.messageId) },
                )
            }
        }
    }

    if (visible && showMove) {
        AlertDialog(
            onDismissRequest = { showMove = false },
            title = { Text(stringResource(R.string.move_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    state.folders.forEach { f ->
                        TextButton(onClick = { showMove = false; page.moveTo(f) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(folderIcon(f.role), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(folderLabel(f), modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMove = false }) { Text(stringResource(R.string.reader_link_cancel)) } },
        )
    }

    pendingLink?.takeIf { visible }?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text(stringResource(R.string.reader_link_title)) },
            text = { Text(url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingLink = null
                        if (!LinkOpener.open(context, url)) {
                            Toast.makeText(context, R.string.reader_link_failed, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(stringResource(R.string.reader_link_open)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingLink = null }) { Text(stringResource(R.string.reader_link_cancel)) }
            },
        )
    }
}

@Composable
private fun Hairline() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun StarButton(starred: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        AnimatedContent(
            targetState = starred,
            transitionSpec = {
                (
                    scaleIn(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        initialScale = 0.3f,
                    ) + fadeIn(tween(120))
                    ) togetherWith (scaleOut(tween(100)) + fadeOut(tween(100)))
            },
            label = "star",
        ) { on ->
            Icon(
                imageVector = if (on) AppIcons.Star else AppIcons.StarOutline,
                contentDescription = stringResource(R.string.home_toggle_star),
                tint = if (on) Color(0xFFF4B400) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun shortDate(millis: Long): String {
    if (millis <= 0) return ""
    val context = LocalContext.current
    return if (DateUtils.isToday(millis)) {
        DateFormat.getTimeFormat(context).format(Date(millis))
    } else {
        DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

@Composable
private fun toLine(to: List<Mailbox>, ownEmail: String): String {
    if (to.isEmpty()) return stringResource(R.string.reader_no_recipients)
    val me = stringResource(R.string.reader_me)
    val names = to.map { if (ownEmail.isNotBlank() && it.address.equals(ownEmail, true)) me else (it.name ?: it.address) }
    return stringResource(R.string.reader_to_line, names.joinToString(", "))
}

/** The sender's picture when they have one (same as in the inbox), otherwise their first letter on a soft tint. */
@Composable
private fun ReaderAvatar(email: String, name: String, size: Dp) {
    val context = LocalContext.current
    val prefs = remember { InboxPrefs.get(context) }
    val showPhotos by prefs.showPhotos.collectAsStateWithLifecycle()
    val address = email.takeIf { it.contains('@') }
    val photo by produceState<ImageBitmap?>(
        initialValue = if (showPhotos && address != null) SenderPhotos.cached(address) else null,
        address,
        showPhotos,
    ) {
        value = if (showPhotos && address != null) SenderPhotos.load(context, address) else null
    }
    val initial = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = photo, animationSpec = tween(220), label = "reader-avatar") { picture ->
            if (picture != null) {
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(initial, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

/** One message of the conversation. No card, no border: just a row that opens into the message. */
@Composable
private fun ThreadEntry(
    item: ThreadItem,
    expanded: Boolean,
    body: LoadedBody?,
    showWebView: Boolean,
    loading: Boolean,
    failed: MailError?,
    dark: Boolean,
    ownEmail: String,
    onToggle: () -> Unit,
    onCompose: (String) -> Unit,
    onShowPictures: () -> Unit,
    onSave: (ParsedAttachment) -> Unit,
    onLink: (String) -> Unit,
    onRetry: () -> Unit,
) {
    var showDetails by rememberSaveable(item.id) { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var bodyHeightPx by remember { mutableIntStateOf(0) }
    val name = if (item.isOwn) stringResource(R.string.reader_me_cap) else item.senderName.ifBlank { stringResource(R.string.home_unknown_sender) }
    val readState = stringResource(if (item.isRead) R.string.home_read else R.string.home_unread)
    val message = body?.message
    val chevron by animateFloatAsState(
        targetValue = if (showDetails) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "details-chevron",
    )

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .semantics { stateDescription = readState }
                .padding(start = 16.dp, end = if (expanded) 4.dp else 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReaderAvatar(email = item.senderAddress, name = name, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!item.isRead && !expanded) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (!item.isRead && !expanded) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (expanded) {
                    Row(
                        Modifier.clickable { showDetails = !showDetails },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            message?.let { toLine(it.to, ownEmail) } ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            AppIcons.ChevronDown,
                            contentDescription = stringResource(if (showDetails) R.string.reader_details_hide else R.string.reader_details_show),
                            modifier = Modifier.size(18.dp).rotate(chevron),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (item.snippet.isNotBlank()) {
                    Text(
                        item.snippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    shortDate(item.receivedAtMillis),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (expanded) {
                    IconButton(onClick = { onCompose("reply") }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            AppIcons.Reply,
                            contentDescription = stringResource(R.string.compose_reply),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Box {
                        IconButton(onClick = { moreOpen = true }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                AppIcons.More,
                                contentDescription = stringResource(R.string.reader_more),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.compose_reply_all)) },
                                leadingIcon = { Icon(AppIcons.ReplyAll, contentDescription = null) },
                                onClick = { moreOpen = false; onCompose("replyall") },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.compose_forward)) },
                                leadingIcon = { Icon(AppIcons.Forward, contentDescription = null) },
                                onClick = { moreOpen = false; onCompose("forward") },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(240)),
            exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (message != null) {
                    AnimatedVisibility(
                        visible = showDetails,
                        enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
                    ) {
                        Column(
                            Modifier.padding(start = 68.dp, end = 16.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DetailLine(stringResource(R.string.reader_label_from), message.from?.display())
                            DetailLine(stringResource(R.string.reader_label_to), message.to.joinToString(", ") { it.display() }.ifEmpty { null })
                            DetailLine(stringResource(R.string.reader_label_cc), message.cc.joinToString(", ") { it.display() }.ifEmpty { null })
                            DetailLine(
                                stringResource(R.string.reader_label_date),
                                message.dateMillis?.let {
                                    DateUtils.formatDateTime(
                                        LocalContext.current, it,
                                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
                                    )
                                },
                            )
                            DetailLine(stringResource(R.string.reader_label_id), message.messageId)
                        }
                    }
                }
                message?.unsubscribe?.let { link ->
                    TextButton(onClick = { onLink(link) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.reader_unsubscribe))
                    }
                }
                if (body != null && body.blockedRemote > 0 && !body.allowRemote) {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = onShowPictures).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(AppIcons.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.reader_show_pictures),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (message?.incompleteContent == true) {
                    Text(
                        stringResource(R.string.mail_content_incomplete),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (message != null && message.attachments.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        message.attachments.forEach { AttachmentCard(it) { onSave(it) } }
                    }
                }
                when {
                    body != null && showWebView -> EmailWebView(
                        html = body.html,
                        allowRemote = body.allowRemote,
                        dark = dark,
                        onLink = onLink,
                        modifier = Modifier.fillMaxWidth()
                            .onSizeChanged { bodyHeightPx = it.height }
                            .heightIn(min = 80.dp).padding(bottom = 6.dp),
                    )
                    body != null -> {
                        // Retain the scroll extent while the native view is being detached.
                        val height = with(LocalDensity.current) { bodyHeightPx.toDp() }.coerceAtLeast(80.dp)
                        Spacer(Modifier.fillMaxWidth().height(height))
                    }
                    failed != null -> Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.reader_body_failed), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.connecting_retry)) }
                    }
                    loading && item.snippet.isNotBlank() -> Text(
                        item.snippet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    loading -> BodySkeleton()
                }
            }
        }
    }
}

@Composable
private fun AttachmentCard(attachment: ParsedAttachment, onClick: () -> Unit) {
    val context = LocalContext.current
    val icon = when (AttachmentKinds.of(attachment.fileName, attachment.mimeType)) {
        AttachmentKind.IMAGE -> AppIcons.Image
        AttachmentKind.PDF -> AppIcons.FilePdf
        AttachmentKind.DOCUMENT -> AppIcons.Document
        AttachmentKind.ARCHIVE -> AppIcons.FolderZip
        AttachmentKind.OTHER -> AppIcons.File
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(
                    attachment.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                Text(
                    Formatter.formatShortFileSize(context, attachment.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                AppIcons.Download,
                contentDescription = stringResource(R.string.reader_save_attachment, attachment.fileName),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
@Composable
private fun DetailLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row {
        Text(
            label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

/** Reply is the main action, forward and reply all are quieter. */
@Composable
private fun ReplyBar(
    showReplyAll: Boolean,
    onReply: () -> Unit,
    onReplyAll: () -> Unit,
    onForward: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CircleShape,
        tonalElevation = 2.dp,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.shadow(2.dp, CircleShape, ambientColor = Color.Transparent, spotColor = Color.Transparent),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onReply, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(AppIcons.Reply, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.compose_reply), maxLines = 1)
            }
            if (showReplyAll) IconButton(onClick = onReplyAll, modifier = Modifier.size(48.dp)) {
                Icon(AppIcons.ReplyAll, contentDescription = stringResource(R.string.compose_reply_all), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onForward, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(AppIcons.Forward, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.compose_forward), maxLines = 1)
            }
        }
    }
}

/** A soft moving highlight, the same as the inbox placeholders. */
@Composable
private fun skeletonBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "reader-skeleton")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shift",
    )
    val ink = MaterialTheme.colorScheme.onSurface
    val x = -500f + shift * 2400f
    return Brush.linearGradient(
        colors = listOf(ink.copy(alpha = 0.06f), ink.copy(alpha = 0.13f), ink.copy(alpha = 0.06f)),
        start = Offset(x, 0f),
        end = Offset(x + 500f, 0f),
    )
}

@Composable
private fun BodySkeleton() {
    val brush = skeletonBrush()
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) { i ->
            Box(Modifier.height(12.dp).fillMaxWidth(if (i == 3) 0.5f else 1f).clip(RoundedCornerShape(6.dp)).background(brush))
        }
    }
}

/** Shown while the thread is being found: the same shape as the real page. */
@Composable
private fun ReaderSkeleton() {
    val brush = skeletonBrush()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.height(26.dp).fillMaxWidth(0.7f).clip(RoundedCornerShape(8.dp)).background(brush))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(brush))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.height(12.dp).width(140.dp).clip(RoundedCornerShape(6.dp)).background(brush))
                Box(Modifier.height(10.dp).width(90.dp).clip(RoundedCornerShape(5.dp)).background(brush))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(5) { i ->
                Box(Modifier.height(12.dp).fillMaxWidth(if (i == 4) 0.55f else 1f).clip(RoundedCornerShape(6.dp)).background(brush))
            }
        }
    }
}

/**
 * The email page is sized by its content and scrolls together with the rest of the screen.
 * JavaScript is off and files are not reachable.
 */
@Composable
private fun EmailWebView(
    html: String,
    allowRemote: Boolean,
    dark: Boolean,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnLink by rememberUpdatedState(onLink)
    var rendererGone by remember { mutableStateOf(false) }
    if (rendererGone) {
        ErrorState(
            title = stringResource(R.string.reader_error_title),
            message = stringResource(R.string.reader_renderer_gone),
            retryLabel = stringResource(R.string.connecting_retry),
            onRetry = { rendererGone = false },
            modifier = modifier,
        )
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                settings.safeBrowsingEnabled = true
                // Overview mode plus wide viewport scales a desktop-wide layout down to the
                // screen instead of cropping it, while still allowing pinch zoom.
                settings.setSupportZoom(true)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.textZoom = 100
                isNestedScrollingEnabled = true
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        AppDiagnostics.rendererGone(detail.didCrash())
                        // A dead renderer cannot be reused. Returning false terminates the whole app.
                        // Remove this AndroidView via recomposition, and recreate it only on retry.
                        rendererGone = true
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        if (url.host == EMAIL_BASE_HOST) return true
                        if (url.scheme?.lowercase() in setOf("http", "https", "mailto", "tel")) {
                            currentOnLink(url.toString())
                        }
                        return true
                    }
                }
            }
        },
        update = { view ->
            if (rendererGone) return@AndroidView
            view.setBackgroundColor(if (dark) android.graphics.Color.TRANSPARENT else android.graphics.Color.WHITE)
            view.settings.blockNetworkLoads = !allowRemote
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(EMAIL_BASE_URL, html, "text/html", "utf-8", null)
            }
        },
        onRelease = { view ->
            // Let AndroidView finish detaching its child before we destroy the WebView.
            webViewReleaseHandler.post { view.destroy() }
        },
    )
}

private val webViewReleaseHandler by lazy { Handler(Looper.getMainLooper()) }
private const val EMAIL_BASE_HOST = "email.invalid"
private const val EMAIL_BASE_URL = "https://email.invalid/"
