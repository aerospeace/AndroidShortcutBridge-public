package com.shortcutbridge

import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.PackageState
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.core.ShortcutGateway
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.core.ShortcutKind
import com.shortcutbridge.core.StartOutcome
import com.shortcutbridge.data.MappingRepository
import com.shortcutbridge.data.createBridgeStore
import com.shortcutbridge.domain.IconSink
import kotlinx.coroutines.CoroutineScope
import java.io.File

/** In-memory model of LauncherApps/ShortcutService semantics relevant to Shortcut Bridge. */
class FakeGateway : ShortcutGateway {
    var access = HostAccess.GRANTED
    val profiles = mutableMapOf(0L to ProfileState.AVAILABLE)
    val packages = mutableMapOf<Pair<String, Long>, PackageState>()
    val published = mutableListOf<DiscoveredShortcut>()
    val pinnedByUs = mutableMapOf<Pair<String, Long>, List<String>>()
    val started = mutableListOf<ShortcutKey>()
    var startOverride: StartOutcome? = null
    var pinThrows: RuntimeException? = null

    fun publish(pkg: String, id: String, serial: Long = 0, enabled: Boolean = true, label: String = id) {
        packages[pkg to serial] = PackageState.INSTALLED
        published += DiscoveredShortcut(ShortcutKey(pkg, id, serial), label, null, setOf(ShortcutKind.DYNAMIC), enabled, null, null, 0)
    }

    private fun requireHost() {
        if (access != HostAccess.GRANTED) throw SecurityException("Caller can't access shortcut information")
    }

    private fun isPinned(key: ShortcutKey) = key.shortcutId in pinnedByUs[key.packageName to key.userSerial].orEmpty()

    override fun hostAccess() = access
    override fun profileSerials() = profiles.keys.toList()
    override fun isWorkProfile(serial: Long) = serial != 0L
    override fun profileState(serial: Long) = profiles[serial] ?: ProfileState.REMOVED
    override fun packageState(packageName: String, serial: Long) = packages[packageName to serial] ?: PackageState.NOT_INSTALLED
    override fun appLabel(packageName: String, serial: Long) = "Label($packageName)"

    override fun queryShortcuts(serial: Long, packageName: String?, ids: List<String>?, pinnedOnly: Boolean): List<DiscoveredShortcut> {
        requireHost()
        return published
            .filter { it.key.userSerial == serial }
            .filter { packageName == null || it.key.packageName == packageName }
            .filter { ids == null || it.key.shortcutId in ids }
            .map { if (isPinned(it.key)) it.copy(kinds = it.kinds + ShortcutKind.PINNED) else it }
            .filter { !pinnedOnly || ShortcutKind.PINNED in it.kinds }
    }

    override fun pinShortcuts(packageName: String, ids: List<String>, serial: Long) {
        requireHost()
        pinThrows?.let { throw it }
        pinnedByUs[packageName to serial] = ids
    }

    override fun startShortcut(packageName: String, shortcutId: String, serial: Long): StartOutcome {
        startOverride?.let { return it }
        val key = ShortcutKey(packageName, shortcutId, serial)
        if (access != HostAccess.GRANTED && !isPinned(key)) {
            return StartOutcome.PermissionDenied("SecurityException: Caller can't access shortcut information")
        }
        val s = published.firstOrNull { it.key == key }
        if (s == null || !s.enabled) return StartOutcome.NotFound("ActivityNotFoundException: Shortcut could not be started")
        started += key
        return StartOutcome.Started
    }
}

class FakeIcons : IconSink {
    val saved = mutableSetOf<String>()
    override fun saveShortcutIcon(key: ShortcutKey, mappingId: String): Boolean = saved.add(mappingId)
    override fun delete(mappingId: String) {
        saved.remove(mappingId)
    }
}

fun repositoryAt(file: File, scope: CoroutineScope, clock: () -> Long = { 1_000L }) =
    MappingRepository(createBridgeStore(file, scope, clock), clock)
