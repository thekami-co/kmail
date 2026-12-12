package com.kmail.thekami.data.repo

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes server/local operations that address UIDs in the same folder. */
@Singleton
class FolderOperationCoordinator @Inject constructor() {
    private val locks = HashMap<Long, Mutex>()

    suspend fun <T> withFolderLock(folderId: Long, block: suspend () -> T): T {
        val lock = synchronized(locks) { locks.getOrPut(folderId) { Mutex() } }
        return lock.withLock { block() }
    }
}
