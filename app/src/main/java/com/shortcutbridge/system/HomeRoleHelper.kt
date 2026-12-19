package com.shortcutbridge.system

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Manages the user-consented, temporary default-home-app role. Android grants shortcut host
 * permission only to the default launcher, so discovery and pinning require it; launching pinned
 * shortcuts afterwards does not.
 */
class HomeRoleHelper(private val context: Context) {
    private val roleManager = context.getSystemService(RoleManager::class.java)
    private val pm = context.packageManager
    private val alias = ComponentName(context, "com.shortcutbridge.ui.HomeAlias")

    val isRoleAvailable: Boolean get() = roleManager.isRoleAvailable(RoleManager.ROLE_HOME)

    val isHomeRoleHeld: Boolean get() = roleManager.isRoleHeld(RoleManager.ROLE_HOME)

    fun defaultHomePackage(): String? = pm.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.packageName?.takeUnless { it == "android" } // "android" = system chooser (no default)

    val isHomeAliasEnabled: Boolean
        get() = pm.getComponentEnabledSetting(alias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun setHomeAliasEnabled(enabled: Boolean) {
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        if (pm.getComponentEnabledSetting(alias) != state) {
            pm.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP)
        }
    }

    /** Enables the HOME entry point and returns the system role request dialog intent, if available. */
    fun prepareRoleRequest(): Intent? {
        setHomeAliasEnabled(true)
        return if (isRoleAvailable) roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME) else null
    }

    fun homeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Removes Shortcut Bridge from the home-app chooser once it no longer holds the role. */
    fun cleanUpIfNotHome() {
        if (!isHomeRoleHeld && isHomeAliasEnabled) setHomeAliasEnabled(false)
    }
}
