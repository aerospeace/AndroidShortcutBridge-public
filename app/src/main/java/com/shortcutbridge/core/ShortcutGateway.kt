package com.shortcutbridge.core

/**
 * Thin seam over LauncherApps / UserManager. Profiles are identified by serial number so that the
 * logic using this interface stays free of Android types and can be unit-tested.
 */
interface ShortcutGateway {
    fun hostAccess(): HostAccess
    fun profileSerials(): List<Long>
    fun isWorkProfile(serial: Long): Boolean
    fun profileState(serial: Long): ProfileState
    fun packageState(packageName: String, serial: Long): PackageState
    fun appLabel(packageName: String, serial: Long): String

    /** Requires shortcut host permission; throws SecurityException otherwise. */
    fun queryShortcuts(serial: Long, packageName: String? = null, ids: List<String>? = null, pinnedOnly: Boolean = false): List<DiscoveredShortcut>

    /** Requires shortcut host permission; throws SecurityException otherwise. */
    fun pinShortcuts(packageName: String, ids: List<String>, serial: Long)

    /** Works without host permission for shortcuts pinned by this app. */
    fun startShortcut(packageName: String, shortcutId: String, serial: Long): StartOutcome
}
