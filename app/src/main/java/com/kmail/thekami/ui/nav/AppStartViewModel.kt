package com.kmail.thekami.ui.nav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmail.thekami.data.repo.AccountRepository
import com.kmail.thekami.sync.SyncPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Decides once at launch: Home if an account is already saved, otherwise the login screen. */
@HiltViewModel
class AppStartViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val syncPrefs: SyncPrefs,
) : ViewModel() {
    val startRoute: StateFlow<String?> = flow {
        emit(if (accounts.observeAccounts().first().isNotEmpty()) Routes.HOME else Routes.CREDENTIALS)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Live. True while at least one account is saved. Picks which login look the screen uses. */
    val hasAccounts: StateFlow<Boolean> = accounts.observeAccounts()
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** True when the notification permission has been granted or no longer needs prompting. */
    fun takeNotificationPrompt(): Boolean {
        return !syncPrefs.askedNotificationPermission
    }

    /** Records the prompt only after the system permission request has completed successfully. */
    fun onNotificationPermissionResult(granted: Boolean) {
        if (granted) syncPrefs.askedNotificationPermission = true
    }
}
