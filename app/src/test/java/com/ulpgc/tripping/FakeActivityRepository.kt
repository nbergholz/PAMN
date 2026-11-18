package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.NotificationPrefs
import com.ulpgc.tripping.data.remote.ActivityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

/**
 * In-memory [ActivityRepository]: [entries] and [prefs] play the live
 * queries, the writes are recorded.
 *
 * @param failWrites when true, the writes throw like Firestore does offline.
 */
class FakeActivityRepository(var failWrites: Boolean = false) : ActivityRepository {
    val entries = MutableStateFlow<List<ActivityEntry>>(emptyList())
    val prefs = MutableStateFlow(NotificationPrefs())
    val markedRead = mutableListOf<String>()

    override fun observeEntries(userId: String): Flow<List<ActivityEntry>> = entries

    override fun observePrefs(userId: String): Flow<NotificationPrefs> = prefs

    override suspend fun markRead(userId: String, entryIds: List<String>) {
        if (failWrites) throw IOException("network unreachable")
        markedRead += entryIds
    }

    override suspend fun savePrefs(userId: String, prefs: NotificationPrefs) {
        if (failWrites) throw IOException("network unreachable")
        this.prefs.value = prefs
    }
}
