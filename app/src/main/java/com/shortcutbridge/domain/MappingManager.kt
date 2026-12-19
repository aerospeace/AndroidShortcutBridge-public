package com.shortcutbridge.domain

import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.PinSets
import com.shortcutbridge.core.ShortcutGateway
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.core.ShortcutKind
import com.shortcutbridge.data.Mapping
import com.shortcutbridge.data.MappingRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Persists shortcut icons for mappings so they can be shown and exported without host permission. */
interface IconSink {
    fun saveShortcutIcon(key: ShortcutKey, mappingId: String): Boolean
    fun delete(mappingId: String)
}

sealed interface MappingOutcome {
    data class Ok(val mapping: Mapping, val warning: String? = null) : MappingOutcome
    data class Error(val message: String) : MappingOutcome
}

class MappingManager(
    private val repository: MappingRepository,
    private val gateway: ShortcutGateway,
    private val icons: IconSink,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun create(shortcut: DiscoveredShortcut, appLabel: String, name: String): MappingOutcome = withContext(io) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext MappingOutcome.Error("Enter a name for the mapping.")
        if (gateway.hostAccess() != HostAccess.GRANTED) return@withContext MappingOutcome.Error(NEEDS_HOME)
        if (!shortcut.enabled) {
            return@withContext MappingOutcome.Error(
                "This shortcut is disabled by its app" + (shortcut.disabledMessage?.let { ": $it" } ?: "."),
            )
        }
        val key = shortcut.key
        val draft = Mapping(
            id = "",
            name = trimmed,
            packageName = key.packageName,
            shortcutId = key.shortcutId,
            userSerial = key.userSerial,
            appLabel = appLabel,
            shortcutLabel = shortcut.displayLabel,
            shortcutKinds = shortcut.kinds.map { it.name },
        )
        val mapping = repository.add(draft)
        val pinError = runCatching { pinIncluding(key) }.exceptionOrNull()
        val pinned = isPinnedByUs(key)
        icons.saveShortcutIcon(key, mapping.id)
        repository.update(mapping.id) { it.copy(pinned = pinned) }
        val stored = repository.get(mapping.id) ?: mapping
        MappingOutcome.Ok(stored, if (pinned) null else pinWarning(pinError))
    }

    /** Re-reads label/icon/state from Android and re-pins. Requires the temporary home role. */
    suspend fun refresh(id: String): MappingOutcome = withContext(io) {
        val mapping = repository.get(id) ?: return@withContext MappingOutcome.Error("Mapping '$id' no longer exists.")
        if (gateway.hostAccess() != HostAccess.GRANTED) return@withContext MappingOutcome.Error(NEEDS_HOME)
        val current = runCatching {
            gateway.queryShortcuts(mapping.userSerial, mapping.packageName, listOf(mapping.shortcutId))
        }.getOrElse { return@withContext MappingOutcome.Error("Could not read shortcuts: ${it.message}") }
            .firstOrNull()
            ?: return@withContext MappingOutcome.Error(
                "${mapping.appLabel.ifBlank { mapping.packageName }} no longer publishes shortcut " +
                    "'${mapping.shortcutId}'. It may have been renamed in an app update; create a new mapping.",
            )
        val pinError = runCatching { pinIncluding(mapping.key) }.exceptionOrNull()
        val pinned = isPinnedByUs(mapping.key)
        icons.saveShortcutIcon(mapping.key, mapping.id)
        repository.update(id) {
            it.copy(
                appLabel = gateway.appLabel(it.packageName, it.userSerial),
                shortcutLabel = current.displayLabel,
                shortcutKinds = current.kinds.map { k -> k.name },
                pinned = pinned,
                refreshedAtMillis = clock(),
            )
        }
        val updated = repository.get(id) ?: mapping
        val warning = when {
            !current.enabled -> "The app has disabled this shortcut" + (current.disabledMessage?.let { ": $it" } ?: ".")
            !pinned -> pinWarning(pinError)
            else -> null
        }
        MappingOutcome.Ok(updated, warning)
    }

    /** Deletes the mapping; unpins the target when possible (only while holding the home role). */
    suspend fun delete(id: String): Mapping? = withContext(io) {
        val removed = repository.delete(id) ?: return@withContext null
        icons.delete(id)
        if (gateway.hostAccess() == HostAccess.GRANTED) {
            val remaining = repository.snapshot().mappings
                .filter { it.packageName == removed.packageName && it.userSerial == removed.userSerial }
                .map { it.shortcutId }
            runCatching { gateway.pinShortcuts(removed.packageName, PinSets.afterRemoving(remaining), removed.userSerial) }
        }
        removed
    }

    private suspend fun pinIncluding(key: ShortcutKey) {
        val currentlyPinned = runCatching {
            gateway.queryShortcuts(key.userSerial, key.packageName, pinnedOnly = true).map { it.key.shortcutId }
        }.getOrDefault(emptyList())
        val referenced = repository.snapshot().mappings
            .filter { it.packageName == key.packageName && it.userSerial == key.userSerial }
            .map { it.shortcutId }
        gateway.pinShortcuts(key.packageName, PinSets.afterAdding(currentlyPinned, referenced, key.shortcutId), key.userSerial)
    }

    private fun isPinnedByUs(key: ShortcutKey): Boolean = runCatching {
        gateway.queryShortcuts(key.userSerial, key.packageName, listOf(key.shortcutId), pinnedOnly = true)
            .any { ShortcutKind.PINNED in it.kinds }
    }.getOrDefault(false)

    private fun pinWarning(error: Throwable?): String =
        "Android did not confirm the pin" + (error?.message?.let { " ($it)" } ?: "") +
            ". The mapping only works while Shortcut Bridge is the default home app."

    companion object {
        const val NEEDS_HOME =
            "Android only lets the default home app read and pin other apps' shortcuts. " +
                "Temporarily make Shortcut Bridge the default home app first."
    }
}
