package com.shortcutbridge.data

import com.shortcutbridge.core.ShortcutKey
import kotlinx.serialization.Serializable

@Serializable
data class Mapping(
    val id: String,
    val name: String,
    val packageName: String,
    val shortcutId: String,
    /** UserManager serial number; stable across reboots, unlike transient user handles. */
    val userSerial: Long,
    val appLabel: String = "",
    val shortcutLabel: String = "",
    val shortcutKinds: List<String> = emptyList(),
    /** True when Android confirmed the shortcut is pinned by Shortcut Bridge (launchable without launcher role). */
    val pinned: Boolean = false,
    val createdAtMillis: Long = 0,
    val refreshedAtMillis: Long = 0,
    val lastResult: LaunchRecord? = null,
) {
    val key: ShortcutKey get() = ShortcutKey(packageName, shortcutId, userSerial)
}

@Serializable
data class LaunchRecord(
    val mappingId: String,
    val atMillis: Long,
    val code: String,
    val message: String,
    val hint: String? = null,
    val source: String = "",
) {
    val isSuccess: Boolean get() = code == "success"
}

@Serializable
data class BridgeState(
    val schemaVersion: Int = 1,
    val mappings: List<Mapping> = emptyList(),
    val lastLaunch: LaunchRecord? = null,
    val lastError: LaunchRecord? = null,
)
