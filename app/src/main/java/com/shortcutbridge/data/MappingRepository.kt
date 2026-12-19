package com.shortcutbridge.data

import androidx.datastore.core.DataStore
import com.shortcutbridge.core.MappingIds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class MappingRepository(
    private val store: DataStore<BridgeState>,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val state: Flow<BridgeState> = store.data
    val mappings: Flow<List<Mapping>> = store.data.map { it.mappings }

    suspend fun snapshot(): BridgeState = store.data.first()

    suspend fun get(id: String): Mapping? = snapshot().mappings.firstOrNull { it.id == id }

    /** Adds a mapping, assigning a unique ID derived from its name. Returns the stored mapping. */
    suspend fun add(draft: Mapping): Mapping {
        var created: Mapping? = null
        store.updateData { s ->
            val id = MappingIds.uniqueId(draft.name, s.mappings.map { it.id })
            val now = clock()
            val m = draft.copy(id = id, createdAtMillis = now, refreshedAtMillis = now)
            created = m
            s.copy(mappings = s.mappings + m)
        }
        return created!!
    }

    suspend fun rename(id: String, newName: String): Boolean = update(id) { it.copy(name = newName.trim()) }

    suspend fun update(id: String, transform: (Mapping) -> Mapping): Boolean {
        var found = false
        store.updateData { s ->
            s.copy(mappings = s.mappings.map { if (it.id == id) transform(it).also { found = true } else it })
        }
        return found
    }

    suspend fun delete(id: String): Mapping? {
        var removed: Mapping? = null
        store.updateData { s ->
            removed = s.mappings.firstOrNull { it.id == id }
            s.copy(mappings = s.mappings.filterNot { it.id == id })
        }
        return removed
    }

    suspend fun recordLaunch(record: LaunchRecord) {
        store.updateData { s ->
            s.copy(
                mappings = s.mappings.map { if (it.id == record.mappingId) it.copy(lastResult = record) else it },
                lastLaunch = record,
                lastError = if (record.isSuccess) s.lastError else record,
            )
        }
    }

    suspend fun recordError(code: String, message: String, hint: String? = null) {
        store.updateData { it.copy(lastError = LaunchRecord("", clock(), code, message, hint)) }
    }
}
