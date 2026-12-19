package com.shortcutbridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.data.Mapping
import com.shortcutbridge.system.BridgeIntents

@Composable
fun MappingsScreen(vm: BridgeViewModel, onGoToDiscover: () -> Unit) {
    val mappings by vm.mappings.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val iconVersion by vm.iconVersion.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Mapping?>(null) }
    var deleting by remember { mutableStateOf<Mapping?>(null) }

    LazyColumn(Modifier.fillMaxSize()) {
        if (mappings.isEmpty()) {
            item {
                InfoCard("No mappings yet") {
                    Text("Find an app shortcut on the Discover screen and create a mapping for it.")
                    Button(onClick = onGoToDiscover, modifier = Modifier.padding(top = 8.dp)) { Text("Go to Discover") }
                }
            }
        }
        items(mappings, key = { it.id }) { m ->
            MappingCard(
                vm = vm,
                mapping = m,
                iconVersion = iconVersion,
                canRefresh = access.hostAccess == HostAccess.GRANTED,
                canPin = access.pinToHomeSupported,
                onRename = { renaming = m },
                onDelete = { deleting = m },
            )
        }
        item { UsageHelp() }
    }

    renaming?.let { m ->
        var name by remember(m.id) { mutableStateOf(m.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename mapping") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
                    Text("The mapping_id '${m.id}' stays the same, so automations keep working.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.rename(m, name); renaming = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete '${m.name}'?") },
            text = { Text("Automations and home-screen shortcuts using mapping_id '${m.id}' will stop working.") },
            confirmButton = { TextButton(onClick = { vm.delete(m); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MappingCard(
    vm: BridgeViewModel,
    mapping: Mapping,
    iconVersion: Int,
    canRefresh: Boolean,
    canPin: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncBitmap("m:${mapping.id}:$iconVersion", 40.dp) { vm.mappingIcon(mapping.id) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(mapping.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${mapping.appLabel.ifBlank { mapping.packageName }} → ${mapping.shortcutLabel.ifBlank { mapping.shortcutId }}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text("mapping_id: ${mapping.id}", fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 8.dp))
            Text(
                if (mapping.pinned) {
                    "Pinned: launchable without the home role"
                } else {
                    "Not pinned: only works while Shortcut Bridge is the home app. Refresh it as home app."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (mapping.pinned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            mapping.lastResult?.let { r ->
                Text(
                    "Last run: ${r.code} - ${r.message}" + (r.hint?.let { "\n$it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (r.isSuccess) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.test(mapping) }) { Text("Test") }
                OutlinedButton(onClick = onRename) { Text("Rename") }
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text("More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (canPin) {
                            DropdownMenuItem(text = { Text("Add to home screen") }, onClick = { menu = false; vm.pinToHome(mapping) })
                        }
                        DropdownMenuItem(
                            text = { Text(if (canRefresh) "Refresh from app" else "Refresh (needs temporary home role)") },
                            enabled = canRefresh,
                            onClick = { menu = false; vm.refreshMapping(mapping) },
                        )
                        DropdownMenuItem(text = { Text("Copy mapping_id") }, onClick = {
                            menu = false
                            copyToClipboard(context, "mapping_id", mapping.id)
                            vm.showMessage("Copied '${mapping.id}'")
                        })
                        DropdownMenuItem(text = { Text("Copy adb test command") }, onClick = {
                            menu = false
                            copyToClipboard(context, "adb", "adb shell " + BridgeIntents.amCommand(mapping.id))
                            vm.showMessage("Copied adb command")
                        })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageHelp() {
    InfoCard("Use a mapping from automation apps") {
        Text(
            "MacroDroid › Launch Shortcut (or Edge Gestures › Shortcut): pick \"Shortcut Bridge\", then the mapping.\n\n" +
                "MacroDroid › Send Intent:\n" +
                "  Target: Activity\n" +
                "  Action: ${IntentContract.ACTION_LAUNCH}\n" +
                "  Package: ${IntentContract.PACKAGE}\n" +
                "  Class: ${IntentContract.DISPATCHER_CLASS}\n" +
                "  Extra: ${IntentContract.EXTRA_MAPPING_ID} = <mapping_id> (String)",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}
