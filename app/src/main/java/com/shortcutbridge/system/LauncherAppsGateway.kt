package com.shortcutbridge.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.PackageState
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.core.ShortcutGateway
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.core.ShortcutKind
import com.shortcutbridge.core.StartOutcome
import java.util.concurrent.ConcurrentHashMap

class LauncherAppsGateway(private val context: Context) : ShortcutGateway {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val infoCache = ConcurrentHashMap<ShortcutKey, ShortcutInfo>()

    override fun hostAccess(): HostAccess = try {
        if (launcherApps.hasShortcutHostPermission()) HostAccess.GRANTED else HostAccess.DENIED
    } catch (_: IllegalStateException) {
        HostAccess.USER_LOCKED
    } catch (_: SecurityException) {
        HostAccess.DENIED
    }

    override fun profileSerials(): List<Long> = launcherApps.profiles.map { userManager.getSerialNumberForUser(it) }

    fun userFor(serial: Long): UserHandle? = userManager.getUserForSerialNumber(serial)

    fun serialOf(user: UserHandle): Long = userManager.getSerialNumberForUser(user)

    override fun isWorkProfile(serial: Long): Boolean {
        val user = userFor(serial) ?: return false
        return user != Process.myUserHandle()
    }

    override fun profileState(serial: Long): ProfileState {
        val user = userFor(serial) ?: return ProfileState.REMOVED
        if (user !in launcherApps.profiles) return ProfileState.REMOVED
        if (user != Process.myUserHandle() && userManager.isQuietModeEnabled(user)) return ProfileState.PAUSED
        if (!userManager.isUserUnlocked(user)) return ProfileState.LOCKED
        return ProfileState.AVAILABLE
    }

    override fun packageState(packageName: String, serial: Long): PackageState {
        val user = userFor(serial) ?: return PackageState.NOT_INSTALLED
        return try {
            val info = launcherApps.getApplicationInfo(packageName, 0, user)
            if (info.enabled) PackageState.INSTALLED else PackageState.DISABLED
        } catch (_: PackageManager.NameNotFoundException) {
            PackageState.NOT_INSTALLED
        }
    }

    override fun appLabel(packageName: String, serial: Long): String {
        val user = userFor(serial) ?: return packageName
        return launcherApps.getActivityList(packageName, user).firstOrNull()?.label?.toString()
            ?: runCatching {
                context.packageManager.getApplicationLabel(launcherApps.getApplicationInfo(packageName, 0, user)).toString()
            }.getOrDefault(packageName)
    }

    fun appIcon(packageName: String, serial: Long): Drawable? {
        val user = userFor(serial) ?: return null
        return launcherApps.getActivityList(packageName, user).firstOrNull()?.getBadgedIcon(0)
    }

    /** Number of launchable apps visible to this app in a profile (package-visibility sanity check). */
    fun visibleLauncherApps(serial: Long): Int {
        val user = userFor(serial) ?: return 0
        return launcherApps.getActivityList(null, user).map { it.componentName.packageName }.distinct().size
    }

    override fun queryShortcuts(serial: Long, packageName: String?, ids: List<String>?, pinnedOnly: Boolean): List<DiscoveredShortcut> {
        val user = userFor(serial) ?: return emptyList()
        var flags = if (pinnedOnly) {
            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
        } else {
            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
        }
        if (!pinnedOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            flags = flags or LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
        }
        val query = LauncherApps.ShortcutQuery().setQueryFlags(flags)
        if (packageName != null) query.setPackage(packageName)
        if (ids != null) query.setShortcutIds(ids)
        val infos = launcherApps.getShortcuts(query, user).orEmpty()
        return infos.map { info ->
            val key = ShortcutKey(info.`package`, info.id, serial)
            infoCache[key] = info
            info.toDiscovered(key)
        }
    }

    override fun pinShortcuts(packageName: String, ids: List<String>, serial: Long) {
        val user = userFor(serial) ?: throw IllegalStateException("User profile $serial no longer exists")
        launcherApps.pinShortcuts(packageName, ids, user)
    }

    override fun startShortcut(packageName: String, shortcutId: String, serial: Long): StartOutcome {
        val user = userFor(serial) ?: return StartOutcome.Failed("user profile $serial no longer exists")
        return try {
            launcherApps.startShortcut(packageName, shortcutId, null, null, user)
            StartOutcome.Started
        } catch (e: Exception) {
            classifyStartFailure(e)
        }
    }

    /** Requires host permission (or a cached ShortcutInfo from a query made while holding it). */
    fun shortcutIcon(key: ShortcutKey, sizePx: Int): Bitmap? {
        val info = infoCache[key] ?: runCatching {
            queryShortcuts(key.userSerial, key.packageName, listOf(key.shortcutId)).firstOrNull()
            infoCache[key]
        }.getOrNull() ?: return null
        val drawable = runCatching {
            launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
        }.getOrNull() ?: return null
        return Icons.render(drawable, sizePx)
    }

    companion object {
        fun classifyStartFailure(e: Throwable): StartOutcome {
            val detail = "${e.javaClass.simpleName}: ${e.message ?: "no details"}"
            return when (e) {
                is SecurityException -> StartOutcome.PermissionDenied(detail)
                is ActivityNotFoundException -> StartOutcome.NotFound(detail)
                is IllegalStateException -> StartOutcome.UserLocked(detail)
                else -> StartOutcome.Failed(detail)
            }
        }

        private fun ShortcutInfo.toDiscovered(key: ShortcutKey): DiscoveredShortcut {
            val kinds = buildSet {
                if (isDeclaredInManifest) add(ShortcutKind.MANIFEST)
                if (isDynamic) add(ShortcutKind.DYNAMIC)
                if (isPinned) add(ShortcutKind.PINNED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isCached) add(ShortcutKind.CACHED)
            }
            return DiscoveredShortcut(
                key = key,
                shortLabel = shortLabel?.toString().orEmpty(),
                longLabel = longLabel?.toString(),
                kinds = kinds,
                enabled = isEnabled,
                disabledMessage = disabledMessage?.toString(),
                activityClass = activity?.className,
                rank = rank,
            )
        }
    }
}
