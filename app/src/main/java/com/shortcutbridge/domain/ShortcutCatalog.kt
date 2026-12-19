package com.shortcutbridge.domain

import com.shortcutbridge.core.AppShortcuts
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.core.ShortcutGateway
import com.shortcutbridge.core.ShortcutGrouping
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DiscoveryResult {
    data class Success(val apps: List<AppShortcuts>, val warnings: List<String>) : DiscoveryResult
    data class Unavailable(val access: HostAccess) : DiscoveryResult
    data class Failure(val message: String) : DiscoveryResult
}

class ShortcutCatalog(
    private val gateway: ShortcutGateway,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun discover(): DiscoveryResult = withContext(io) {
        val access = gateway.hostAccess()
        if (access != HostAccess.GRANTED) return@withContext DiscoveryResult.Unavailable(access)
        val warnings = mutableListOf<String>()
        val all = try {
            gateway.profileSerials().flatMap { serial ->
                val state = gateway.profileState(serial)
                if (state != ProfileState.AVAILABLE) {
                    warnings += "Profile #$serial is ${state.name.lowercase()}; its shortcuts are hidden."
                    emptyList()
                } else {
                    gateway.queryShortcuts(serial)
                }
            }
        } catch (e: SecurityException) {
            return@withContext DiscoveryResult.Failure("Android denied shortcut access: ${e.message}")
        } catch (e: IllegalStateException) {
            return@withContext DiscoveryResult.Failure("The device or profile is locked: ${e.message}")
        }
        val labels = HashMap<Pair<String, Long>, String>()
        val apps = ShortcutGrouping.group(
            all,
            appLabel = { p, s -> labels.getOrPut(p to s) { gateway.appLabel(p, s) } },
            isWorkProfile = gateway::isWorkProfile,
        )
        DiscoveryResult.Success(apps, warnings)
    }
}
