package com.kmail.thekami.ui.nav

import androidx.lifecycle.ViewModel
import com.kmail.thekami.data.share.IncomingShare
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Lets the navigation open the composer when something was shared to Kmail or a contact was picked. */
@HiltViewModel
class ShareViewModel @Inject constructor(
    private val share: IncomingShare,
) : ViewModel() {
    val pending: StateFlow<IncomingShare.Request?> = share.pending

    fun composeTo(address: String) = share.offer(IncomingShare.Request(to = listOf(address)))

    fun fromShare(): Boolean = share.finishOnClose

    fun clearFromShare() {
        share.finishOnClose = false
    }
}
