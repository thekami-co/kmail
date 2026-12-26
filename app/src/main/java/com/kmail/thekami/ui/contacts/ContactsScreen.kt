package com.kmail.thekami.ui.contacts

import androidx.compose.foundation.rememberScrollState
import com.kmail.thekami.ui.components.readablePane
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.kmail.thekami.ui.components.decodeAvatar
import com.kmail.thekami.ui.components.readAvatar
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import com.kmail.thekami.ui.components.KmailSpinner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.kmail.thekami.R
import com.kmail.thekami.data.contacts.NativeContact
import com.kmail.thekami.data.contacts.NativeContactValue
import com.kmail.thekami.data.contacts.NativeContactsRepository
import com.kmail.thekami.data.contacts.contactUri
import com.kmail.thekami.data.contacts.matches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kmail.thekami.sync.SyncPrefs
import com.kmail.thekami.ui.components.AppIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ContactsUiState(
    val query: String = "",
    val contacts: List<NativeContact> = emptyList(),
    val loading: Boolean = true,
    val allowed: Boolean = false,
    val permissionAsked: Boolean = false,
)

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val repository: NativeContactsRepository,
    private val syncPrefs: SyncPrefs,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(
        ContactsUiState(allowed = granted(), permissionAsked = syncPrefs.askedContactsPermission),
    )
    val state: StateFlow<ContactsUiState> = _state.asStateFlow()
    private var reloadJob: Job? = null

    private var snapshot = emptyList<NativeContact>()
    private var filterJob: Job? = null

    fun onQuery(value: String) {
        _state.update { it.copy(query = value) }
        filterContacts()
    }

    private fun filterContacts() {
        filterJob?.cancel()
        val all = snapshot
        val query = _state.value.query
        filterJob = viewModelScope.launch {
            val rows = if (query.isBlank()) all else withContext(Dispatchers.Default) {
                all.filter { it.matches(query) }
            }
            _state.update { it.copy(contacts = rows, loading = false) }
        }
    }

    fun markPermissionAsked() {
        syncPrefs.askedContactsPermission = true
        _state.update { it.copy(permissionAsked = true) }
    }

    fun reload() {
        reloadJob?.cancel()
        filterJob?.cancel()
        if (!granted()) {
            snapshot = emptyList()
            _state.update { it.copy(contacts = emptyList(), loading = false, allowed = false) }
            return
        }
        reloadJob = viewModelScope.launch {
            _state.update { it.copy(loading = snapshot.isEmpty(), allowed = true) }
            val contacts = repository.getContacts()
            val allowed = granted()
            snapshot = if (allowed) contacts else emptyList()
            _state.update { it.copy(allowed = allowed) }
            filterContacts()
        }
    }

    private fun granted() = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CONTACTS,
    ) == PackageManager.PERMISSION_GRANTED
}

@HiltViewModel
class ContactProfileViewModel @Inject constructor(
    savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val repository: NativeContactsRepository,
) : ViewModel() {
    private val contactId: Long = savedStateHandle.get<Long>("contactId") ?: -1L
    private val _contact = MutableStateFlow<NativeContact?>(null)
    val contact: StateFlow<NativeContact?> = _contact.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _contact.value = repository.getContact(contactId)
            _loading.value = false
        }
    }
}

private fun firstLetter(contact: NativeContact): String = contact.displayName.trim().take(1).uppercase().ifBlank { "?" }

@Composable
private fun ContactAvatar(contact: NativeContact, size: Dp) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, contact.photoUri) {
        value = contact.photoUri?.let { uri ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readAvatar(2 * 1024 * 1024) }
                        ?.let { decodeAvatar(it, if (size > 48.dp) 512 else 256) }?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    val tint = MaterialTheme.colorScheme.primaryContainer
    Box(Modifier.size(size).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        if (photo != null) {
            Image(photo!!, contentDescription = contact.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Text(firstLetter(contact), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private data class ContactHeader(val title: String, val firstId: Long)

private fun withHeaders(list: List<NativeContact>): List<Any> = buildList {
    var last = ""
    list.forEach { contact ->
        val first = contact.displayName.trim().take(1).uppercase().let { if (it.firstOrNull()?.isLetter() == true) it else "#" }
        if (first != last) { add(ContactHeader(first, contact.id)); last = first }
        add(contact)
    }
}

private fun isInstalled(context: Context, packageName: String): Boolean = runCatching {
    context.packageManager.getPackageInfo(packageName, 0)
    true
}.getOrDefault(false)

private fun openDialer(context: Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))) }
}

private fun openWhatsApp(context: Context, number: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${number.filter(Char::isDigit)}"))
                .setPackage("com.whatsapp"),
        )
    }
}

private fun openTelegram(context: Context, number: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=${number.filter(Char::isDigit)}"))
                .setPackage("org.telegram.messenger"),
        )
    }
}

@Composable
private fun PermissionState(
    state: ContactsUiState,
    onRequest: () -> Unit,
    onSettings: () -> Unit,
) {
    val activity = LocalContext.current as? Activity
    val permanentlyDenied = state.permissionAsked && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CONTACTS)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(if (permanentlyDenied) R.string.contacts_permission_denied_title else R.string.contacts_allow_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(if (permanentlyDenied) R.string.contacts_permission_denied_desc else R.string.contacts_allow_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (permanentlyDenied) {
            TextButton(onClick = onSettings) { Text(stringResource(R.string.contacts_open_settings)) }
        } else {
            Button(onClick = onRequest) { Text(stringResource(R.string.contacts_allow)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    modifier: Modifier = Modifier,
    vm: ContactsViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.reload()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) vm.reload() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val request = {
        vm.markPermissionAsked()
        permission.launch(Manifest.permission.READ_CONTACTS)
    }
    val rows = remember(state.contacts) { withHeaders(state.contacts) }
    Scaffold(
        modifier = modifier.readablePane(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.contacts_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_navigate_up)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            if (state.allowed) TextField(
                value = state.query,
                onValueChange = vm::onQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.contacts_search)) },
                leadingIcon = { Icon(AppIcons.Search, null) },
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            when {
                !state.allowed -> PermissionState(
                    state = state,
                    onRequest = request,
                    onSettings = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    },
                )
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { KmailSpinner() }
                rows.isEmpty() -> Text(stringResource(R.string.contacts_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp))
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(
                        rows,
                        key = { if (it is NativeContact) "contact-${it.id}" else "header-${(it as ContactHeader).firstId}" },
                        contentType = { it is NativeContact },
                    ) { row ->
                        if (row is NativeContact) {
                            ContactRow(row) { onOpenContact(row.id) }
                        } else {
                            Text((row as ContactHeader).title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactRow(contact: NativeContact, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ContactAvatar(contact, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(contact.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(contact.emails.first().value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AppIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactProfileScreen(
    onBack: () -> Unit,
    onCompose: (String) -> Unit,
    modifier: Modifier = Modifier,
    vm: ContactProfileViewModel = hiltViewModel(),
) {
    val contact by vm.contact.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var chooseEmail by remember { mutableStateOf(false) }
    var choosePhone by remember { mutableStateOf(false) }
    val editor = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refresh() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) vm.refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val editContact: (NativeContact) -> Unit = { value ->
        runCatching {
            editor.launch(
                Intent(Intent.ACTION_EDIT)
                    .setDataAndType(Uri.parse(value.contactUri), ContactsContract.Contacts.CONTENT_ITEM_TYPE),
            )
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.contacts_editor_unavailable), Toast.LENGTH_LONG).show()
        }
    }
    Scaffold(
        modifier = modifier.readablePane(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.contacts_profile_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_navigate_up)) } },
                actions = {
                    if (contact != null) TextButton(onClick = { editContact(contact!!) }) { Text(stringResource(R.string.contacts_edit)) }
                },
            )
        },
    ) { padding ->
        val value = contact
        if (loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { KmailSpinner() }
        } else if (value == null) {
            Column(Modifier.padding(padding).fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.contacts_unavailable), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onBack) { Text(stringResource(R.string.reader_back)) }
            }
        } else {
            val hasWhatsApp = remember(context) { isInstalled(context, "com.whatsapp") }
            val hasTelegram = remember(context) { isInstalled(context, "org.telegram.messenger") }
            val emailAction = {
                if (value.emails.size == 1) onCompose(value.emails.first().value) else chooseEmail = true
            }
            val phoneAction = {
                if (value.phones.size == 1) openDialer(context, value.phones.first().value) else choosePhone = true
            }
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(28.dp))
                ContactAvatar(value, 96.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    value.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = phoneAction, enabled = value.phones.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.contacts_call))
                    }
                    FilledTonalButton(onClick = emailAction, enabled = value.emails.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.contacts_email_action))
                    }
                }
                Spacer(Modifier.height(24.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (value.emails.isNotEmpty()) {
                    ProfileSection(stringResource(R.string.contacts_email)) {
                        value.emails.forEach { item ->
                            DetailRow(item, item.label ?: stringResource(R.string.contacts_email), R.string.contacts_email_action) { onCompose(item.value) }
                        }
                    }
                }
                if (value.phones.isNotEmpty()) {
                    ProfileSection(stringResource(R.string.contacts_phone)) {
                        value.phones.forEach { item ->
                            DetailRow(item, item.label ?: stringResource(R.string.contacts_phone), R.string.contacts_call) { openDialer(context, item.value) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (hasWhatsApp) TextButton(onClick = { openWhatsApp(context, item.value) }) { Text(stringResource(R.string.contacts_whatsapp)) }
                                if (hasTelegram) TextButton(onClick = { openTelegram(context, item.value) }) { Text(stringResource(R.string.contacts_telegram)) }
                            }
                        }
                    }
                }
                if (value.organizations.isNotEmpty()) ProfileSection(stringResource(R.string.contacts_organization)) { value.organizations.forEach { DetailRow(it, it.label, null) } }
                if (value.addresses.isNotEmpty()) ProfileSection(stringResource(R.string.contacts_addresses)) { value.addresses.forEach { DetailRow(it, it.label, null) } }
                if (value.websites.isNotEmpty()) ProfileSection(stringResource(R.string.contacts_websites)) { value.websites.forEach { DetailRow(it, it.label, null) } }
                if (value.events.isNotEmpty()) ProfileSection(stringResource(R.string.contacts_events)) { value.events.forEach { DetailRow(it, it.label, null) } }
                if (value.notes.isNotEmpty()) ProfileSection(stringResource(R.string.contacts_notes)) { value.notes.forEach { Text(it, Modifier.fillMaxWidth().padding(vertical = 6.dp), style = MaterialTheme.typography.bodyLarge) } }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (chooseEmail && contact != null) {
        ContactChoiceDialog(stringResource(R.string.contacts_choose_email), contact!!.emails, onDismiss = { chooseEmail = false }) { onCompose(it); chooseEmail = false }
    }
    if (choosePhone && contact != null) {
        ContactChoiceDialog(stringResource(R.string.contacts_choose_phone), contact!!.phones, onDismiss = { choosePhone = false }) { openDialer(context, it); choosePhone = false }
    }
}

@Composable
private fun ProfileSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun DetailRow(item: NativeContactValue, label: String?, actionRes: Int?, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            if (!label.isNullOrBlank()) Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.value, style = MaterialTheme.typography.bodyLarge, softWrap = true)
        }
        if (actionRes != null && onAction != null) {
            TextButton(onClick = onAction) { Text(stringResource(actionRes)) }
        }
    }
}

@Composable
private fun ContactChoiceDialog(
    title: String,
    values: List<NativeContactValue>,
    onDismiss: () -> Unit,
    onChoose: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                values.forEach { item ->
                    TextButton(onClick = { onChoose(item.value) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                            if (!item.label.isNullOrBlank()) Text(item.label, style = MaterialTheme.typography.labelMedium)
                            Text(item.value, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.reader_back)) } },
    )
}
