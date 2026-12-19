package com.shortcutbridge.system

import android.content.Context
import android.os.Build
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.data.BridgeState
import com.shortcutbridge.data.LaunchRecord
import java.text.DateFormat
import java.util.Date

enum class DiagLevel { OK, WARN, ERROR, INFO }

data class DiagItem(val label: String, val value: String, val level: DiagLevel = DiagLevel.INFO)

class DiagnosticsCollector(
    private val context: Context,
    private val gateway: LauncherAppsGateway,
    private val homeRole: HomeRoleHelper,
    private val homeShortcuts: HomeScreenShortcuts,
) {
    fun collect(state: BridgeState): List<DiagItem> = buildList {
        val pkg = context.packageName
        val version = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0).versionName
        }.getOrNull()
        add(DiagItem("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}, patch ${Build.VERSION.SECURITY_PATCH})"))
        add(DiagItem("Device", "${Build.MANUFACTURER} ${Build.MODEL}"))
        add(DiagItem("Shortcut Bridge", "$pkg ${version.orEmpty()}"))

        val home = homeRole.defaultHomePackage()
        add(
            DiagItem(
                "Default home app",
                when (home) {
                    null -> "none selected (system chooser)"
                    pkg -> "$home (Shortcut Bridge, temporary)"
                    else -> home
                },
            ),
        )
        add(
            DiagItem(
                "Home role",
                when {
                    !homeRole.isRoleAvailable -> "role unavailable on this device"
                    homeRole.isHomeRoleHeld -> "held by Shortcut Bridge"
                    else -> "not held (normal)"
                },
                if (homeRole.isRoleAvailable) DiagLevel.INFO else DiagLevel.WARN,
            ),
        )

        val access = gateway.hostAccess()
        add(
            DiagItem(
                "Shortcut host permission",
                when (access) {
                    HostAccess.GRANTED -> "granted: discovery and pinning available"
                    HostAccess.DENIED -> "denied: only pinned mappings can launch (expected when not the home app)"
                    HostAccess.USER_LOCKED -> "user locked: unlock the device"
                },
                when (access) {
                    HostAccess.GRANTED -> DiagLevel.OK
                    HostAccess.DENIED -> DiagLevel.INFO
                    HostAccess.USER_LOCKED -> DiagLevel.ERROR
                },
            ),
        )

        val serials = runCatching { gateway.profileSerials() }.getOrDefault(emptyList())
        serials.forEach { serial ->
            val st = gateway.profileState(serial)
            val kind = if (gateway.isWorkProfile(serial)) "work/other profile" else "personal profile"
            add(
                DiagItem(
                    "Profile #$serial",
                    "$kind, ${st.name.lowercase()}, ${gateway.visibleLauncherApps(serial)} launchable apps visible",
                    if (st == ProfileState.AVAILABLE) DiagLevel.OK else DiagLevel.WARN,
                ),
            )
        }

        if (access == HostAccess.GRANTED) {
            val discovery = runCatching { serials.sumOf { gateway.queryShortcuts(it).size } }
            add(
                discovery.fold(
                    { DiagItem("Discovery", "OK: $it shortcuts readable", DiagLevel.OK) },
                    { DiagItem("Discovery", "failed: ${it.javaClass.simpleName}: ${it.message}", DiagLevel.ERROR) },
                ),
            )
        } else {
            add(DiagItem("Discovery", "not available without the temporary home role", DiagLevel.INFO))
        }

        val pinned = state.mappings.count { it.pinned }
        add(
            DiagItem(
                "Launch capability",
                "${state.mappings.size} mappings, $pinned pinned (pinned mappings launch without the home role)",
                if (pinned == state.mappings.size) DiagLevel.OK else DiagLevel.WARN,
            ),
        )
        add(DiagItem("Home-screen pinning", if (homeShortcuts.isSupported) "supported by current launcher" else "not supported by current launcher"))
        add(describe("Last launch", state.lastLaunch))
        add(describe("Last error", state.lastError))
        state.mappings.forEach { m ->
            add(
                DiagItem(
                    "Mapping ${m.id}",
                    "${m.packageName}/${m.shortcutId} user#${m.userSerial} pinned=${m.pinned}" +
                        (m.lastResult?.let { " last=${it.code}" } ?: ""),
                    when {
                        !m.pinned -> DiagLevel.WARN
                        m.lastResult != null && !m.lastResult.isSuccess -> DiagLevel.ERROR
                        else -> DiagLevel.OK
                    },
                ),
            )
        }
    }

    private fun describe(label: String, r: LaunchRecord?): DiagItem {
        if (r == null) return DiagItem(label, "none")
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(r.atMillis))
        val who = if (r.mappingId.isNotEmpty()) "${r.mappingId}: " else ""
        val via = if (r.source.isNotEmpty()) " via ${r.source}" else ""
        return DiagItem(
            label,
            "$time $who${r.code} - ${r.message}$via" + (r.hint?.let { "\nHint: $it" } ?: ""),
            if (r.isSuccess) DiagLevel.OK else DiagLevel.ERROR,
        )
    }

    companion object {
        fun asText(items: List<DiagItem>): String =
            "Shortcut Bridge diagnostics\n" + items.joinToString("\n") { "[${it.level}] ${it.label}: ${it.value}" }
    }
}
