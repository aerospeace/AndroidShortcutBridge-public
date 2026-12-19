package com.shortcutbridge.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortcutbridge.R
import com.shortcutbridge.core.AppShortcuts
import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess

@Composable
fun DiscoverScreen(vm: BridgeViewModel, onBecomeHome: () -> Unit, onOpenHomeSettings: () -> Unit) {
    val access by vm.access.collectAsStateWithLifecycle()
    val state by vm.discover.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf<Pair<AppShortcuts, DiscoveredShortcut>?>(null) }
    val iconPx = with(LocalDensity.current) { 40.dp.roundToPx() }

    LazyColumn(Modifier.fillMaxSize()) {
        item { AccessCard(access, onBecomeHome, onOpenHomeSettings) }
        if (access.hostAccess == HostAccess.GRANTED) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = vm::setQuery,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Search apps or shortcuts") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                    )
                    IconButton(onClick = vm::scan) { Icon(painterResource(R.drawable.ic_refresh), "Refresh") }
                }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(12.dp))
            }
            state.error?.let { err ->
                item { InfoCard("Discovery failed", MaterialTheme.colorScheme.errorContainer) { Text(err) } }
            }
            state.warnings.forEach { w -> item { Text(w, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) } }
            if (state.scanned && state.visible.isEmpty()) {
                item {
                    Text(
                        if (state.query.isBlank()) "No app publishes shortcuts that Shortcut Bridge can see." else "No matches.",
                        Modifier.padding(16.dp),
                    )
                }
            }
            state.visible.forEach { app ->
                item(key = "app:${app.packageName}:${app.userSerial}") { AppHeader(vm, app, iconPx) }
                items(app.shortcuts, key = { "s:${it.key}" }) { s ->
                    ShortcutRow(vm, s, iconPx) { creating = app to s }
                }
            }
        }
    }

    creating?.let { (app, shortcut) ->
        CreateMappingDialog(
            app = app,
            shortcut = shortcut,
            onDismiss = { creating = null },
            onCreate = { name ->
                vm.createMapping(shortcut, app.appLabel, name)
                creating = null
            },
        )
    }
}

@Composable
private fun AccessCard(access: AccessState, onBecomeHome: () -> Unit, onOpenHomeSettings: () -> Unit) {
    when {
        access.hostAccess == HostAccess.USER_LOCKED -> InfoCard("Device locked", MaterialTheme.colorScheme.errorContainer) {
            Text("Unlock the device to read shortcuts.")
        }
        access.hostAccess == HostAccess.GRANTED && access.isHome -> InfoCard("Shortcut Bridge is your home app (temporary)") {
            Text(
                "Tap a shortcut to create a mapping. Shortcut Bridge pins it so it keeps working after you switch back. " +
                    "When done, switch back to your usual launcher.",
            )
            Spacer(Modifier.padding(4.dp))
            Button(onClick = onOpenHomeSettings) { Text("Switch back to my launcher") }
        }
        access.hostAccess == HostAccess.GRANTED -> InfoCard("Shortcut access granted") {
            Text("Tap a shortcut to create a mapping.")
        }
        else -> InfoCard("One-time setup needed to find shortcuts") {
            Text(
                "Android only lets the default home app (launcher) read other apps' shortcuts.\n\n" +
                    "1. Make Shortcut Bridge the home app temporarily.\n" +
                    "2. Create mappings here (each target shortcut is pinned for Shortcut Bridge).\n" +
                    "3. Switch back to your launcher (e.g. Nova).\n\n" +
                    "Pinned mappings keep working from MacroDroid, Edge Gestures and other tools afterwards. " +
                    "Nothing else changes on your home screen.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.padding(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (access.roleAvailable) Button(onClick = onBecomeHome) { Text("Make temporary home app") }
                OutlinedButton(onClick = onOpenHomeSettings) { Text("Home app settings") }
            }
            access.defaultHome?.let {
                Text("Current home app: $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun AppHeader(vm: BridgeViewModel, app: AppShortcuts, iconPx: Int) {
    Column {
        HorizontalDivider(Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncBitmap("app:${app.packageName}:${app.userSerial}", 32.dp) { vm.appIcon(app.packageName, app.userSerial, iconPx) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(app.appLabel + if (app.isWorkProfile) " (work profile)" else "", style = MaterialTheme.typography.titleMedium)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ShortcutRow(vm: BridgeViewModel, s: DiscoveredShortcut, iconPx: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = s.enabled, onClick = onClick).padding(start = 28.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncBitmap("sc:${s.key}", 40.dp) { vm.shortcutIcon(s.key, iconPx) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.displayLabel, style = MaterialTheme.typography.bodyLarge)
            s.longLabel?.takeIf { it != s.shortLabel && it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Text("id: ${s.key.shortcutId}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                s.kinds.sortedBy { it.ordinal }.forEach { k -> AssistChip(onClick = {}, label = { Text(k.label) }) }
                if (!s.enabled) AssistChip(onClick = {}, label = { Text("Disabled") })
            }
            if (!s.enabled) s.disabledMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun CreateMappingDialog(
    app: AppShortcuts,
    shortcut: DiscoveredShortcut,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("${app.appLabel} ${shortcut.displayLabel}".trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create mapping") },
        text = {
            Column {
                Text("${app.appLabel} → ${shortcut.displayLabel}")
                Spacer(Modifier.padding(4.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
