package com.kmail.thekami.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.yield
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.kmail.thekami.ui.components.MailNotice
import com.kmail.thekami.ui.components.ErrorState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.kmail.thekami.ui.components.KmailPullIndicator
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmail.thekami.R
import com.kmail.thekami.ui.theme.rememberReducedMotion
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.ui.components.AppIcons
import com.kmail.thekami.ui.setup.messageRes
import kotlinx.coroutines.launch

/** What the list area is showing. Changes between these cross-fade. */
private enum class ListKind { Loading, Empty, Failed, Messages }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onAddAccount: () -> Unit,
    onOpenMessage: (MessageItem) -> Unit,
    onCompose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenContacts: () -> Unit,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val searchText by vm.searchText.collectAsStateWithLifecycle()
    val pendingStars by vm.starChanges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember(context) { InboxPrefs.get(context) }
    val showPhotos by prefs.showPhotos.collectAsStateWithLifecycle()
    val rightAction by prefs.swipeRight.collectAsStateWithLifecycle()
    val leftAction by prefs.swipeLeft.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var showMove by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    // The list drops in from just under the search pill when searching starts.
    val fall = remember { Animatable(1f) }
    val fallPx = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(searching, reducedMotion) {
        if (searching && !reducedMotion) {
            fall.snapTo(0f)
            fall.animateTo(1f, tween(280, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
        } else fall.snapTo(1f)
    }
    val selecting = state.selectedIds.isNotEmpty()
    // Scrolling the list down hides the top row, scrolling up brings it back.
    val barMaxPx = with(LocalDensity.current) { 64.dp.toPx() }
    val barState = rememberSaveable(barMaxPx, saver = CollapsingBarState.saver(barMaxPx)) {
        CollapsingBarState(barMaxPx)
    }
    barState.enabled = !searching && !selecting
    barState.reducedMotion = reducedMotion
    LaunchedEffect(searching, selecting) { if (searching || selecting) barState.show() }
    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = searching && !selecting) { searching = false; vm.onQuery("") }
    if (showMove) {
        MoveDialog(state, onPick = { vm.moveSelected(it); showMove = false }, onDismiss = { showMove = false })
    }

    val listKey = Triple(state.selection, state.options, state.query)
    var previousList by remember { mutableStateOf(listKey) }
    LaunchedEffect(listKey) {
        if (listKey != previousList) listState.requestScrollToItem(0)
        previousList = listKey
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.selection, state.messages.size, searching, state.noMoreOlder, state.hasMoreCached, state.refreshing) {
        if (nearEnd && !state.noMoreOlder && state.messages.isNotEmpty() &&
            (state.hasMoreCached || (!searching && !state.refreshing && state.error == null))
        ) {
            vm.loadMore()
        }
    }
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    val undoLabel = stringResource(R.string.home_undo)
    LaunchedEffect(Unit) {
        vm.undoEvents.collect { event ->
            val text = context.getString(
                if (event.kind == UndoKind.ARCHIVE) R.string.home_archived else R.string.home_deleted,
                event.count,
            )
            // Each move gets its own snackbar at once. Waiting for the old one to close would show Undo after the window ended.
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                val result = snackbar.showSnackbar(text, actionLabel = undoLabel, duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) vm.undo(event.token)
            }
        }
    }

    // Archive or delete done inside the reader shows up here, with the same Undo.
    LaunchedEffect(Unit) {
        yield() // let the snackbar collector above start first
        vm.takeReaderMoves()
    }

    val mailboxName = mailboxName(state)
    val listKind = when {
        state.loadingMailbox || (state.messages.isEmpty() && state.refreshing) -> ListKind.Loading
        state.messages.isEmpty() && (state.error != null || state.accountErrors.isNotEmpty()) -> ListKind.Failed
        state.messages.isEmpty() -> ListKind.Empty
        else -> ListKind.Messages
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        modifier = modifier,
        gesturesEnabled = !selecting,
        drawerContent = {
            HomeDrawer(
                state = state,
                onSelect = {
                    vm.select(it)
                    scope.launch { drawerState.close() }
                },
                onDrafts = { scope.launch { drawerState.close() }; onOpenDrafts() },
                onContacts = { scope.launch { drawerState.close() }; onOpenContacts() },
                onSettings = { scope.launch { drawerState.close() }; onOpenSettings() },
                onAddAccount = { scope.launch { drawerState.close() }; onAddAccount() },
            )
        },
    ) {
        Scaffold(
            modifier = Modifier.nestedScroll(barState.connection),
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = !selecting && !searching,
                    enter = if (reducedMotion) EnterTransition.None else scaleIn(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else scaleOut(tween(150)) + fadeOut(tween(150)),
                ) {
                    ExtendedFloatingActionButton(
                        onClick = onCompose,
                        expanded = fabExpanded,
                        icon = { Icon(AppIcons.Pencil, contentDescription = null) },
                        text = { Text(stringResource(R.string.home_compose)) },
                    )
                }
            },
            topBar = {
                Crossfade(targetState = selecting, animationSpec = tween(if (reducedMotion) 0 else 180), label = "top-bar") { isSelecting ->
                    if (isSelecting) {
                        SelectionBar(
                            count = state.selectedIds.size,
                            onCancel = vm::clearSelection,
                            onArchive = vm::archive,
                            onDelete = vm::delete,
                            onMarkRead = vm::markRead,
                            onStar = vm::setStarred,
                            onSelectAll = vm::selectAll,
                            onMove = { showMove = true },
                        )
                    } else {
                        Column(Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        )) {
                            CollapsingBar(barState) {
                            HomeTopBar(
                                state = state,
                                searchText = searchText,
                                searching = searching,
                                placeholder = stringResource(R.string.home_search_in, mailboxName),
                                onQuery = vm::onQuery,
                                onMenu = { scope.launch { drawerState.open() } },
                                onSearchOpen = { searching = true },
                                onSearchClose = { searching = false; vm.onQuery("") },
                                onSelect = vm::select,
                                onAddAccount = onAddAccount,
                                onOpenSettings = onOpenSettings,
                            )
                            }
                            FilterChips(state.options.filter, vm::setFilter, state.options, vm::setSort)
                        }
                    }
                }
            },
        ) { padding ->
            val pullState = rememberPullToRefreshState()
            Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
                if (listKind == ListKind.Messages && state.notice == null && !state.refreshing &&
                    (state.error != null || state.accountErrors.isNotEmpty())
                ) {
                    SyncNotice(state) { vm.refresh(manual = true) }
                }
                state.notice?.let { notice ->
                    actionNoticeText(notice)?.let { text ->
                        MailNotice(text, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), onDismiss = vm::dismissNotice)
                    }
                }
                if (state.query.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.home_search_scope),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (!state.noMoreOlder && state.selection != MailboxSelection.Starred) {
                            TextButton(onClick = vm::loadMore, enabled = !state.refreshing) {
                                Text(stringResource(R.string.home_load_older), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                PullToRefreshBox(
                    isRefreshing = state.manualRefresh,
                    state = pullState,
                    indicator = { KmailPullIndicator(pullState, state.manualRefresh) },
                    onRefresh = { vm.refresh(manual = true) },
                    modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        translationY = -(1f - fall.value) * fallPx
                        alpha = 0.35f + 0.65f * fall.value
                    },
                ) {
                    Crossfade(targetState = listKind, animationSpec = tween(if (reducedMotion || searching) 0 else 180), label = "list-kind") { kind ->
                        when (kind) {
                            ListKind.Loading -> SkeletonList()
                            ListKind.Failed -> ErrorState(
                                title = stringResource(R.string.home_initial_error_title),
                                message = syncDetails(state),
                                retryLabel = stringResource(R.string.connecting_retry),
                                onRetry = { vm.refresh(manual = true) },
                            )
                            ListKind.Empty -> EmptyMailbox(state, onLoadOlder = vm::loadMore)
                            ListKind.Messages -> {
                                var day by remember { mutableStateOf(java.time.LocalDate.now()) }
                                LaunchedEffect(Unit) {
                                    while (true) {
                                        val now = java.time.ZonedDateTime.now()
                                        day = now.toLocalDate()
                                        val midnight = day.plusDays(1).atStartOfDay(now.zone)
                                        kotlinx.coroutines.delay(java.time.Duration.between(now, midnight).toMillis().coerceAtLeast(1L))
                                    }
                                }
                                val entries = remember(state.messages, state.options.sort, day) {
                                    buildEntries(state.messages, state.options.sort, System.currentTimeMillis())
                                }
                                LazyColumn(
                                    Modifier.fillMaxSize(),
                                    state = listState,
                                    contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                                ) {
                                    items(
                                        entries,
                                        key = { if (it is ListEntry.Header) "h-${it.bucket.name}" else (it as ListEntry.Row).item.id },
                                        contentType = { it is ListEntry.Header },
                                    ) { entry ->
                                        val motion = if (reducedMotion) Modifier else Modifier.animateItem(
                                            fadeInSpec = tween(240),
                                            placementSpec = spring(
                                                stiffness = Spring.StiffnessMediumLow,
                                                visibilityThreshold = IntOffset.VisibilityThreshold,
                                            ),
                                            fadeOutSpec = tween(160),
                                        )
                                        when (entry) {
                                            is ListEntry.Header -> BucketHeader(entry.bucket, motion)
                                            is ListEntry.Row -> {
                                                val item = pendingStars[entry.item.id]?.let { entry.item.copy(isStarred = it) } ?: entry.item
                                                SwipeableMessageRow(
                                                    modifier = motion,
                                                    item = item,
                                                    accountLabel = if (state.sidebar.size > 1 && state.selection !is MailboxSelection.Folder)
                                                        state.sidebar.firstOrNull { it.account.id == item.accountId }?.account?.emailAddress else null,
                                                    selected = item.id in state.selectedIds,
                                                    selecting = selecting,
                                                    showPhotos = showPhotos,
                                                    rightAction = rightAction,
                                                    leftAction = leftAction,
                                                    onClick = { if (selecting) vm.toggleSelect(item.id) else onOpenMessage(item) },
                                                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); vm.toggleSelect(item.id) },
                                                    onToggleStar = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.toggleStar(item.id, !item.isStarred) },
                                                    onArchive = { vm.archiveOne(item.id) },
                                                    onDelete = { vm.deleteOne(item.id) },
                                                    onToggleRead = { vm.toggleRead(item.id, !item.isRead) },
                                                    reducedMotion = reducedMotion,
                                                )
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
    }
}

@Composable
private fun mailboxName(state: HomeUiState): String = when (val sel = state.selection) {
    MailboxSelection.Unified -> stringResource(R.string.home_all_inboxes)
    MailboxSelection.Starred -> stringResource(R.string.sidebar_starred)
    MailboxSelection.Unread -> stringResource(R.string.sidebar_unread)
    is MailboxSelection.Folder ->
        state.sidebar.flatMap { it.folders }.firstOrNull { it.id == sel.id }?.let { folderLabel(it) }
            ?: stringResource(R.string.role_inbox)
}

@Composable
private fun SearchPill(
    query: String,
    placeholder: String,
    options: ListOptions,
    onQuery: (String) -> Unit,
    onMenu: () -> Unit,
    onSort: (SortOrder) -> Unit,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onAddAccount: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu) {
                Icon(AppIcons.Menu, contentDescription = stringResource(R.string.home_open_menu))
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(AppIcons.Close, contentDescription = stringResource(R.string.home_clear_search))
                }
            } else {
                Icon(AppIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(AppIcons.More, contentDescription = stringResource(R.string.home_more_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        SortOrder.entries.forEach { sort ->
                            val label = when (sort) {
                                SortOrder.NEWEST -> R.string.sort_newest
                                SortOrder.OLDEST -> R.string.sort_oldest
                                SortOrder.UNREAD_FIRST -> R.string.sort_unread_first
                                SortOrder.READ_FIRST -> R.string.sort_read_first
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(label)) },
                                trailingIcon = { if (options.sort == sort) Icon(AppIcons.Check, contentDescription = null) },
                                onClick = { onSort(sort); menuOpen = false },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_refresh)) },
                            onClick = { menuOpen = false; onRefresh() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_select_all)) },
                            onClick = { menuOpen = false; onSelectAll() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_add_account)) },
                            onClick = { menuOpen = false; onAddAccount() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(
    active: ListFilter,
    onFilter: (ListFilter) -> Unit,
    options: ListOptions,
    onSort: (SortOrder) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            Triple(ListFilter.UNREAD, R.string.sidebar_unread, AppIcons.MarkUnread),
            Triple(ListFilter.STARRED, R.string.sidebar_starred, AppIcons.StarOutline),
            Triple(ListFilter.ATTACHMENTS, R.string.chip_attachments, AppIcons.Attachment),
        ).forEach { (filter, label, icon) ->
            val selected = active == filter
            FilterChip(
                selected = selected,
                onClick = { onFilter(if (selected) ListFilter.ALL else filter) },
                label = { Text(stringResource(label), style = MaterialTheme.typography.labelLarge) },
                leadingIcon = {
                    AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            if (reduced) EnterTransition.None togetherWith ExitTransition.None
                            else fadeIn(tween(140)) togetherWith fadeOut(tween(100))
                        },
                        label = "chip-icon",
                    ) { isSelected ->
                        Icon(
                            if (isSelected) AppIcons.Check else icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                shape = RoundedCornerShape(50),
                border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = scheme.surfaceContainerHigh,
                    selectedContainerColor = scheme.secondaryContainer,
                ),
            )
        }
        SortChip(options, onSort)
    }
}

/** A quiet date label above each group of messages. */
@Composable
private fun BucketHeader(bucket: DateBucket, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(
            when (bucket) {
                DateBucket.TODAY -> R.string.bucket_today
                DateBucket.YESTERDAY -> R.string.bucket_yesterday
                DateBucket.LAST_7_DAYS -> R.string.bucket_week
                DateBucket.EARLIER -> R.string.bucket_earlier
            },
        ),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 24.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun syncDetails(state: HomeUiState): String {
    val messages = mutableListOf<String>()
    state.error?.let { messages += stringResource(it.messageRes()) }
    for (issue in state.accountErrors) {
        messages += stringResource(R.string.home_sync_error_account, issue.emailAddress, stringResource(issue.error.messageRes()))
    }
    return if (messages.isEmpty()) stringResource(R.string.home_initial_error_text) else messages.joinToString("\n\n")
}

@Composable
private fun SyncNotice(state: HomeUiState, onRetry: () -> Unit) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var dismissed by rememberSaveable { mutableStateOf(false) }
    if (dismissed) return
    MailNotice(
        text = stringResource(R.string.home_sync_failed_short),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        onDismiss = { dismissed = true },
    ) {
        TextButton(onClick = { showDetails = true }) { Text(stringResource(R.string.reader_details_show)) }
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            icon = { Icon(AppIcons.Sync, contentDescription = null) },
            title = { Text(stringResource(R.string.home_initial_error_title)) },
            text = { Text(syncDetails(state), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { showDetails = false; onRetry() }) { Text(stringResource(R.string.connecting_retry)) }
            },
            dismissButton = {
                TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.credentials_help_close)) }
            },
        )
    }
}

@Composable
private fun EmptyMailbox(state: HomeUiState, onLoadOlder: () -> Unit) {
    val filtering = state.query.isNotBlank() || state.options.filter != ListFilter.ALL
    val unread = state.selection is MailboxSelection.Unread && !filtering
    val reduced = rememberReducedMotion()
    var shown by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) { shown = true }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = if (reduced) EnterTransition.None else fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 12 },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (filtering) AppIcons.Search else AppIcons.Inbox,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(
                        when {
                            filtering -> R.string.empty_nomatch_title
                            unread -> R.string.empty_unread_title
                            else -> R.string.empty_caught_up_title
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(
                        when {
                            filtering -> R.string.empty_nomatch_text
                            unread -> R.string.empty_unread_text
                            else -> R.string.empty_caught_up_text
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (unread || (state.options.filter != ListFilter.ALL && state.query.isBlank() &&
                        state.selection != MailboxSelection.Starred && !state.noMoreOlder)) {
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onLoadOlder, enabled = !state.refreshing && !state.noMoreOlder) {
                        Text(stringResource(R.string.home_load_older))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    onCancel: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onMarkRead: (Boolean) -> Unit,
    onStar: (Boolean) -> Unit,
    onSelectAll: () -> Unit,
    onMove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.home_selected, count)) },
        navigationIcon = {
            IconButton(onClick = onCancel) {
                Icon(AppIcons.Close, contentDescription = stringResource(R.string.home_cancel_selection))
            }
        },
        actions = {
            IconButton(onClick = onArchive) {
                Icon(AppIcons.Archive, contentDescription = stringResource(R.string.home_archive))
            }
            IconButton(onClick = onDelete) {
                Icon(AppIcons.Trash, contentDescription = stringResource(R.string.home_delete))
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(AppIcons.More, contentDescription = stringResource(R.string.home_more_options))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.home_mark_read)) }, onClick = { menu = false; onMarkRead(true) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.home_mark_unread)) }, onClick = { menu = false; onMarkRead(false) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.home_star)) }, onClick = { menu = false; onStar(true) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.home_unstar)) }, onClick = { menu = false; onStar(false) })
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_to)) },
                        leadingIcon = { Icon(AppIcons.Folder, contentDescription = null) },
                        onClick = { menu = false; onMove() },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.home_select_all)) }, onClick = { menu = false; onSelectAll() })
                }
            }
        },
    )
}

@Composable
private fun MoveDialog(state: HomeUiState, onPick: (FolderEntity) -> Unit, onDismiss: () -> Unit) {
    val accounts = state.messages.filter { it.id in state.selectedIds }.map { it.accountId }.distinct()
    val folders = if (accounts.size == 1) {
        state.sidebar.firstOrNull { it.account.id == accounts[0] }?.folders.orEmpty()
    } else {
        emptyList()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_title)) },
        text = {
            if (folders.isEmpty()) {
                Text(stringResource(R.string.move_one_account))
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    folders.forEach { folder ->
                        TextButton(onClick = { onPick(folder) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(folderIcon(folder.role), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(12.dp))
                            Text(folderLabel(folder), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.reader_link_cancel)) } },
    )
}
