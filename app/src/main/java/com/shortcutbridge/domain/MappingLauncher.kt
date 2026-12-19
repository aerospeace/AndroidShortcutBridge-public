package com.shortcutbridge.domain

import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.core.LaunchResult
import com.shortcutbridge.core.PackageState
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.core.ShortcutGateway
import com.shortcutbridge.core.StartOutcome
import com.shortcutbridge.data.LaunchRecord
import com.shortcutbridge.data.MappingRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Resolves a saved mapping and launches it through LauncherApps.startShortcut(). */
class MappingLauncher(
    private val repository: MappingRepository,
    private val gateway: ShortcutGateway,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun launch(rawId: String?, source: String): LaunchResult = withContext(io) {
        val result = resolveAndStart(rawId)
        val id = if (IntentContract.isValidMappingId(rawId)) rawId!! else ""
        repository.recordLaunch(
            LaunchRecord(
                mappingId = id,
                atMillis = clock(),
                code = result.code,
                message = result.message,
                hint = result.hint,
                source = IntentContract.normalizeSource(source),
            ),
        )
        result
    }

    private suspend fun resolveAndStart(rawId: String?): LaunchResult {
        if (!IntentContract.isValidMappingId(rawId)) return LaunchResult.InvalidId(rawId)
        val mapping = repository.get(rawId!!) ?: return LaunchResult.UnknownMapping(rawId)

        val profile = gateway.profileState(mapping.userSerial)
        if (profile != ProfileState.AVAILABLE) return LaunchResult.ProfileUnavailable(profile)

        when (gateway.packageState(mapping.packageName, mapping.userSerial)) {
            PackageState.NOT_INSTALLED -> return LaunchResult.AppNotInstalled(mapping.packageName)
            PackageState.DISABLED -> return LaunchResult.AppDisabled(mapping.packageName)
            PackageState.INSTALLED -> Unit
        }

        return when (val outcome = gateway.startShortcut(mapping.packageName, mapping.shortcutId, mapping.userSerial)) {
            StartOutcome.Started -> LaunchResult.Success(mapping.name)
            is StartOutcome.PermissionDenied -> LaunchResult.NotPinnedNoPermission(outcome.detail)
            is StartOutcome.NotFound -> LaunchResult.ShortcutUnavailable(outcome.detail)
            is StartOutcome.UserLocked -> LaunchResult.ProfileUnavailable(ProfileState.LOCKED)
            is StartOutcome.Failed -> LaunchResult.Failed(outcome.detail)
        }
    }
}
