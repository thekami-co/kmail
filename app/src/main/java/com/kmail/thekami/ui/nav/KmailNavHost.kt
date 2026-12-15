package com.kmail.thekami.ui.nav

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kmail.thekami.R
import com.kmail.thekami.ui.theme.rememberReducedMotion
import com.kmail.thekami.data.transfer.TransferText
import com.kmail.thekami.ui.setup.ScanScreen
import com.kmail.thekami.ui.setup.TransferImportHost
import com.kmail.thekami.ui.setup.TransferImportViewModel
import com.kmail.thekami.ui.components.LoadingState
import com.kmail.thekami.ui.home.HomeScreen
import com.kmail.thekami.ui.drafts.DraftsScreen
import com.kmail.thekami.ui.settings.SettingsScreen
import com.kmail.thekami.data.share.isShareIntent
import com.kmail.thekami.ui.contacts.ContactsScreen
import com.kmail.thekami.ui.contacts.ContactProfileScreen
import com.kmail.thekami.ui.compose.ComposeScreen
import com.kmail.thekami.ui.reader.ReaderScreen
import com.kmail.thekami.ui.reader.ReaderPreview
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.kmail.thekami.ui.setup.ConnectFailure
import com.kmail.thekami.ui.setup.ConnectStage
import com.kmail.thekami.ui.setup.ConnectState
import com.kmail.thekami.ui.setup.ConnectedScreen
import com.kmail.thekami.ui.setup.ConnectingScreen
import com.kmail.thekami.ui.setup.CredentialsScreen
import com.kmail.thekami.ui.setup.ServerScreen
import com.kmail.thekami.ui.setup.ServerSide
import com.kmail.thekami.ui.setup.SetupViewModel
import com.kmail.thekami.ui.setup.hintRes

@Composable
fun KmailNavHost(
    navController: NavHostController = rememberNavController(),
) {
    val appStart: AppStartViewModel = hiltViewModel()
    // One ViewModel for the whole setup flow, owned at the NavHost level.
    val vm: SetupViewModel = hiltViewModel()
    val importVm: TransferImportViewModel = hiltViewModel()

    val start by appStart.startRoute.collectAsStateWithLifecycle()
    val startRoute = start ?: run {
        // The first screen is known within a blink, so show only the background, no spinner.
        Box(Modifier.fillMaxSize())
        return
    }

    val reduceMotion = rememberReducedMotion()
    // Shared from another app, a mailto: link or a picked contact: open the composer for it.
    val shareVm: ShareViewModel = hiltViewModel()
    val pendingShare by shareVm.pending.collectAsStateWithLifecycle()
    // The inbox already has this text; don't store mail content in route arguments or saved state.
    var pendingReaderPreview by remember { mutableStateOf<ReaderPreview?>(null) }
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    val restartSetup: () -> Unit = {
        if (!navController.popBackStack(Routes.CREDENTIALS, inclusive = false)) {
            navController.navigate(Routes.CREDENTIALS) { popUpTo(navController.graph.id) { inclusive = true } }
        }
    }
    LaunchedEffect(pendingShare, currentRoute) {
        if (pendingShare != null && currentRoute == Routes.HOME) {
            navController.navigate(Routes.compose("share", -1L))
        }
    }
    NavHost(
        navController = navController,
        startDestination = startRoute,
        enterTransition = KmailTransitions.enter(reduceMotion),
        exitTransition = KmailTransitions.exit(reduceMotion),
        popEnterTransition = KmailTransitions.popEnter(reduceMotion),
        popExitTransition = KmailTransitions.popExit(reduceMotion),
    ) {

        composable(Routes.CREDENTIALS) { entry ->
            val state by vm.credentials.collectAsStateWithLifecycle()
            val connection by vm.connectState.collectAsStateWithLifecycle()
            val hasAccounts by appStart.hasAccounts.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) importVm.loadFile(context.contentResolver, uri)
            }
            LaunchedEffect(connection) {
                if (connection is ConnectState.Connected && navController.currentBackStackEntry == entry) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            }
            if (connection == ConnectState.Idle) CredentialsScreen(
                state = state,
                onEmailChange = vm::onEmailChange,
                onPasswordChange = vm::onPasswordChange,
                onContinue = {
                    if (navController.currentBackStackEntry == entry) vm.connectAutomatically()
                },
                onScanQr = { navController.navigate(Routes.SCAN) },
                addingAccount = hasAccounts,
                onClose = {
                    vm.startNewAccount()
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(Routes.HOME) { popUpTo(navController.graph.id) { inclusive = true } }
                    }
                },
                onImportFile = { pickFile.launch(arrayOf("*/*")) },
            ) else {
                val saving = (connection as? ConnectState.Testing)?.stage == ConnectStage.SAVING
                val failure = (connection as? ConnectState.Failed)?.failure
                val leave: () -> Unit = {
                    val latest = vm.connectState.value
                    if (latest !is ConnectState.Connected && (latest as? ConnectState.Testing)?.stage != ConnectStage.SAVING) {
                        vm.cancelConnect()
                    }
                }
                BackHandler { leave() }
                ConnectingScreen(
                    state = connection,
                    onRetry = vm::connectAutomatically,
                    onBack = leave.takeIf { !saving && connection !is ConnectState.Connected },
                    onManual = if (failure is ConnectFailure.Incoming || failure is ConnectFailure.Outgoing) {
                        {
                            if (navController.currentBackStackEntry == entry) {
                                vm.cancelConnect()
                                navController.navigate(Routes.INCOMING) { launchSingleTop = true }
                            }
                        }
                    } else null,
                )
            }
            TransferImportHost(
                importVm = importVm,
                onOpenInbox = { navController.navigate(Routes.HOME) { popUpTo(navController.graph.id) { inclusive = true } } },
            )
        }


        composable(Routes.SCAN) {
            ScanScreen(
                onScanned = { text ->
                    val bytes = TransferText.decode(text)
                    val accepted = bytes != null && importVm.offer(bytes)
                    if (accepted) navController.popBackStack()
                    accepted
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.INCOMING) { entry ->
            if (!vm.hasSetupPassword()) {
                LaunchedEffect(entry) { if (navController.currentBackStackEntry == entry) restartSetup() }
                return@composable
            }
            val state by vm.incoming.collectAsStateWithLifecycle()
            val note by vm.note.collectAsStateWithLifecycle()
            val hintId = note?.hintRes()
            ServerScreen(
                title = stringResource(R.string.incoming_title),
                hint = hintId?.let { stringResource(it) },
                state = state,
                onHostChange = { vm.onServerHost(ServerSide.INCOMING, it) },
                onPortChange = { vm.onServerPort(ServerSide.INCOMING, it) },
                onSecurityChange = { vm.onServerSecurity(ServerSide.INCOMING, it) },
                onUsernameChange = { vm.onServerUsername(ServerSide.INCOMING, it) },
                onPasswordChange = { vm.onServerPassword(ServerSide.INCOMING, it) },
                continueLabel = stringResource(R.string.server_continue),
                onBack = { navController.popBackStack() },
                onContinue = {
                    if (navController.currentBackStackEntry == entry && vm.submitServer(ServerSide.INCOMING)) {
                        navController.navigate(Routes.OUTGOING) { launchSingleTop = true }
                    }
                },
            )
        }

        composable(Routes.OUTGOING) { entry ->
            if (!vm.hasSetupPassword()) {
                LaunchedEffect(entry) { if (navController.currentBackStackEntry == entry) restartSetup() }
                return@composable
            }
            val state by vm.outgoing.collectAsStateWithLifecycle()
            ServerScreen(
                title = stringResource(R.string.outgoing_title),
                hint = null,
                state = state,
                onHostChange = { vm.onServerHost(ServerSide.OUTGOING, it) },
                onPortChange = { vm.onServerPort(ServerSide.OUTGOING, it) },
                onSecurityChange = { vm.onServerSecurity(ServerSide.OUTGOING, it) },
                onUsernameChange = { vm.onServerUsername(ServerSide.OUTGOING, it) },
                onPasswordChange = { vm.onServerPassword(ServerSide.OUTGOING, it) },
                continueLabel = stringResource(R.string.server_connect),
                onBack = { navController.popBackStack() },
                onContinue = {
                    if (navController.currentBackStackEntry == entry && vm.submitServer(ServerSide.OUTGOING)) {
                        navController.navigate(Routes.CONNECTING) { launchSingleTop = true }
                    }
                },
            )
        }

        composable(Routes.CONNECTING) {
            val state by vm.connectState.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                if (state == ConnectState.Idle) {
                    if (vm.hasSetupPassword()) vm.connect() else restartSetup()
                }
            }
            LaunchedEffect(state) {
                if (state is ConnectState.Connected) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            }
            val saving = (state as? ConnectState.Testing)?.stage == ConnectStage.SAVING
            val goBack: () -> Unit = {
                val latest = vm.connectState.value
                if (latest !is ConnectState.Connected && (latest as? ConnectState.Testing)?.stage != ConnectStage.SAVING) {
                    vm.cancelConnect()
                    val failure = (latest as? ConnectState.Failed)?.failure
                    if (failure !is ConnectFailure.Incoming || !navController.popBackStack(Routes.INCOMING, false)) {
                        navController.popBackStack()
                    }
                }
            }
            BackHandler { goBack() }
            ConnectingScreen(state = state, onRetry = vm::connect, onBack = goBack.takeUnless { saving })
        }

        composable(Routes.CONNECTED) {
            val state by vm.connectState.collectAsStateWithLifecycle()
            val email = (state as? ConnectState.Connected)?.emailAddress.orEmpty()
            val openInbox = {
                navController.navigate(Routes.HOME) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
                Unit
            }
            LaunchedEffect(Unit) { if (state !is ConnectState.Connected) openInbox() }
            BackHandler { openInbox() }
            ConnectedScreen(
                emailAddress = email,
                onOpenInbox = { openInbox() },
                onAddAnother = {
                    vm.startNewAccount()
                    navController.navigate(Routes.CREDENTIALS) {
                        popUpTo(Routes.CONNECTED) { inclusive = true }
                    }
                },
            )
        }

        composable(
            Routes.READER,
            arguments = listOf(navArgument("messageId") { type = NavType.LongType }),
            deepLinks = listOf(navDeepLink { uriPattern = "kmail://message/{messageId}" }),
        ) { entry ->
            val preview = remember(entry) {
                pendingReaderPreview?.takeIf { it.messageId == entry.arguments?.getLong("messageId") }
            }
            LaunchedEffect(entry) {
                if (pendingReaderPreview === preview) pendingReaderPreview = null
            }
            val leaveReader: () -> Unit = {
                // An outgoing reader can still send an action completion during its exit animation.
                // Never let it pop the inbox (or another screen) after Back already popped the reader.
                if (navController.currentBackStackEntry == entry) {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(startRoute) {
                            popUpTo(entry.destination.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            }
            // Keep NavHost's normal predictive Back when there is already a destination to return to.
            BackHandler(enabled = currentEntry == entry && navController.previousBackStackEntry == null) {
                leaveReader()
            }
            ReaderScreen(
                onBack = leaveReader,
                onCompose = { mode, id -> navController.navigate(Routes.compose(mode, id)) },
                visible = currentEntry == entry,
                initialPreview = preview,
            )
        }

        composable(
            Routes.COMPOSE,
            arguments = listOf(
                navArgument("mode") { type = NavType.StringType },
                navArgument("messageId") { type = NavType.LongType },
                navArgument("draft") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) {
            val entry = it
            val shareActivity = LocalContext.current as? android.app.Activity
            // Only a composer that was opened by another app goes back to that app when it closes.
            val fromShare = remember { entry.arguments?.getString("mode") == "share" && shareVm.fromShare() }
            ComposeScreen(onClose = {
                navController.popBackStack()
                if (fromShare) {
                    shareVm.clearFromShare()
                    shareActivity?.finish()
                }
            })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onAddAccount = {
                    vm.startNewAccount()
                    navController.navigate(Routes.CREDENTIALS)
                },
                onNoAccounts = {
                    vm.startNewAccount()
                    navController.navigate(Routes.CREDENTIALS) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.DRAFTS) {
            DraftsScreen(
                onBack = { navController.popBackStack() },
                onOpen = { id -> navController.navigate(Routes.compose("draft", -1L, id)) },
            )
        }

        composable(Routes.CONTACTS) {
            ContactsScreen(
                onBack = { navController.popBackStack() },
                onOpenContact = { navController.navigate(Routes.contactProfile(it)) },
            )
        }

        composable(
            Routes.CONTACT_PROFILE,
            arguments = listOf(navArgument("contactId") { type = NavType.LongType }),
        ) {
            ContactProfileScreen(
                onBack = { navController.popBackStack() },
                onCompose = { address ->
                    shareVm.composeTo(address)
                    navController.navigate(Routes.compose("share", -1L))
                },
            )
        }

        composable(Routes.HOME) {
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                appStart.onNotificationPermissionResult(granted)
            }
            val homeContext = LocalContext.current
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(homeContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    appStart.takeNotificationPrompt()
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            HomeScreen(
                onOpenMessage = { item ->
                    pendingReaderPreview = ReaderPreview(item.id, item.subject, item.snippet)
                    navController.navigate(Routes.reader(item.id))
                },
                onCompose = { navController.navigate(Routes.compose("new", -1L)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenDrafts = { navController.navigate(Routes.DRAFTS) },
                onOpenContacts = { navController.navigate(Routes.CONTACTS) },
                onAddAccount = {
                    vm.startNewAccount()
                    navController.navigate(Routes.CREDENTIALS)
                },
            )
        }
    }
}
