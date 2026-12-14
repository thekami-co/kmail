package com.kmail.thekami

import android.app.Application
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import com.kmail.thekami.data.db.KmailDatabase
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.data.drafts.DraftStore
import com.kmail.thekami.data.repo.BodyStore
import com.kmail.thekami.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KmailApp : Application() {
    @Inject lateinit var syncScheduler: SyncScheduler
    @Inject lateinit var database: KmailDatabase
    @Inject lateinit var bodyStore: BodyStore
    @Inject lateinit var draftStore: DraftStore

    override fun onCreate() {
        AppDiagnostics.start(this)
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = getSystemService(LocaleManager::class.java)
            if (localeManager.applicationLocales.toLanguageTags().split(',').any { it.substringBefore('-') == "ar" }) {
                localeManager.applicationLocales = LocaleList.getEmptyLocaleList()
            }
        }
        syncScheduler.apply()
        CoroutineScope(Dispatchers.IO).launch {
            val db = database.openHelper.writableDatabase
            val removed = runCatching {
                db.query("SELECT id FROM removed_legacy_accounts").use { cursor ->
                    buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
            }.getOrDefault(emptySet())
            if (removed.isNotEmpty()) {
                bodyStore.clear()
                draftStore.clearAccountDrafts(removed)
                db.execSQL("DELETE FROM removed_legacy_accounts")
            }
        }
    }
}
