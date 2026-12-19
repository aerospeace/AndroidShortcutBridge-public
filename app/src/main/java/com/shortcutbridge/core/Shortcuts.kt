package com.shortcutbridge.core

enum class ShortcutKind(val label: String) {
    MANIFEST("Static"),
    DYNAMIC("Dynamic"),
    PINNED("Pinned"),
    CACHED("Cached"),
}

data class ShortcutKey(val packageName: String, val shortcutId: String, val userSerial: Long)

data class DiscoveredShortcut(
    val key: ShortcutKey,
    val shortLabel: String,
    val longLabel: String?,
    val kinds: Set<ShortcutKind>,
    val enabled: Boolean,
    val disabledMessage: String?,
    val activityClass: String?,
    val rank: Int,
) {
    val displayLabel: String get() = shortLabel.ifBlank { longLabel.orEmpty() }.ifBlank { key.shortcutId }
}

data class AppShortcuts(
    val packageName: String,
    val appLabel: String,
    val userSerial: Long,
    val isWorkProfile: Boolean,
    val shortcuts: List<DiscoveredShortcut>,
)

object ShortcutGrouping {
    fun group(
        shortcuts: List<DiscoveredShortcut>,
        appLabel: (packageName: String, userSerial: Long) -> String,
        isWorkProfile: (userSerial: Long) -> Boolean,
    ): List<AppShortcuts> = shortcuts
        .groupBy { it.key.packageName to it.key.userSerial }
        .map { (k, list) ->
            AppShortcuts(
                packageName = k.first,
                appLabel = appLabel(k.first, k.second),
                userSerial = k.second,
                isWorkProfile = isWorkProfile(k.second),
                shortcuts = list.sortedWith(
                    compareByDescending<DiscoveredShortcut> { it.enabled }
                        .thenBy { it.rank }
                        .thenBy { it.displayLabel.lowercase() },
                ),
            )
        }
        .sortedWith(compareBy<AppShortcuts> { it.appLabel.lowercase() }.thenBy { it.userSerial })

    /** Case-insensitive match on app label, package, shortcut labels and shortcut ID. */
    fun filter(apps: List<AppShortcuts>, query: String): List<AppShortcuts> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return apps
        return apps.mapNotNull { app ->
            val appMatches = app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            if (appMatches) return@mapNotNull app
            val hits = app.shortcuts.filter { s ->
                s.shortLabel.lowercase().contains(q) ||
                    s.longLabel.orEmpty().lowercase().contains(q) ||
                    s.key.shortcutId.lowercase().contains(q)
            }
            if (hits.isEmpty()) null else app.copy(shortcuts = hits)
        }
    }
}

object PinSets {
    /**
     * LauncherApps.pinShortcuts() *replaces* the caller's pinned set for a package, so the new set must
     * include everything still referenced by saved mappings plus anything already pinned by us.
     */
    fun afterAdding(currentlyPinned: Collection<String>, referencedByMappings: Collection<String>, newId: String): List<String> =
        (currentlyPinned + referencedByMappings + newId).distinct().sorted()

    /** Keeps exactly the shortcuts still referenced by remaining mappings; stale pins are dropped. */
    fun afterRemoving(remainingReferences: Collection<String>): List<String> =
        remainingReferences.distinct().sorted()
}
