package com.shortcutbridge.core

/** Plain-Kotlin view of what Android reports, so launch logic is unit-testable without a device. */
enum class HostAccess { GRANTED, DENIED, USER_LOCKED }

enum class ProfileState { AVAILABLE, REMOVED, LOCKED, PAUSED }

enum class PackageState { INSTALLED, NOT_INSTALLED, DISABLED }

sealed interface StartOutcome {
    data object Started : StartOutcome
    data class PermissionDenied(val detail: String) : StartOutcome
    data class NotFound(val detail: String) : StartOutcome
    data class UserLocked(val detail: String) : StartOutcome
    data class Failed(val detail: String) : StartOutcome
}

/** Result of resolving and launching a saved mapping, with an actionable hint for users. */
sealed class LaunchResult(val code: String, val message: String, val hint: String?) {
    val isSuccess: Boolean get() = this is Success

    class Success(target: String) : LaunchResult("success", "Launched $target", null)

    class InvalidId(id: String?) : LaunchResult(
        "invalid_id",
        "Invalid mapping_id '${id.orEmpty().take(80)}'",
        "Use the lowercase ID shown on the Mappings screen (letters, digits, '-' or '_').",
    )

    class UnknownMapping(id: String) : LaunchResult(
        "unknown_mapping",
        "No mapping with ID '$id'",
        "The mapping was deleted or never created. Recreate it, then update the automation.",
    )

    class ProfileUnavailable(state: ProfileState) : LaunchResult(
        "profile_${state.name.lowercase()}",
        when (state) {
            ProfileState.REMOVED -> "The user profile of this shortcut no longer exists"
            ProfileState.LOCKED -> "The user profile is locked"
            ProfileState.PAUSED -> "The work profile is paused"
            ProfileState.AVAILABLE -> "Profile available"
        },
        when (state) {
            ProfileState.REMOVED -> "Recreate the mapping from the Discover screen."
            ProfileState.LOCKED -> "Unlock the device (or the work profile) at least once after reboot."
            ProfileState.PAUSED -> "Turn work apps back on."
            ProfileState.AVAILABLE -> null
        },
    )

    class AppNotInstalled(packageName: String) : LaunchResult(
        "app_not_installed",
        "$packageName is not installed",
        "Reinstall the app, then recreate the mapping: uninstalling an app removes its pinned shortcuts.",
    )

    class AppDisabled(packageName: String) : LaunchResult(
        "app_disabled",
        "$packageName is disabled",
        "Enable the app in system settings.",
    )

    class NotPinnedNoPermission(detail: String) : LaunchResult(
        "permission_denied",
        "Android denied access to the shortcut ($detail)",
        "The shortcut is no longer pinned by Shortcut Bridge. Temporarily make Shortcut Bridge the " +
            "default home app, press Refresh on the mapping, then switch back.",
    )

    class ShortcutUnavailable(detail: String) : LaunchResult(
        "shortcut_unavailable",
        "The shortcut could not be started ($detail)",
        "The app removed, disabled or renamed the shortcut (often after an update). Refresh or recreate the mapping.",
    )

    class Failed(detail: String) : LaunchResult("error", "Launch failed: $detail", null)
}
