package com.shortcutbridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortcutbridge.system.DiagLevel

@Composable
fun DiagnosticsScreen(vm: BridgeViewModel) {
    val items by vm.diagnostics.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val mappings by vm.mappings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(access, mappings) { vm.refreshDiagnostics() }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.refreshAccess(); vm.refreshDiagnostics() }) { Text("Refresh") }
                OutlinedButton(onClick = {
                    copyToClipboard(context, "diagnostics", vm.diagnosticsText())
                    vm.showMessage("Diagnostics copied")
                }) { Text("Copy diagnostics") }
            }
        }
        items(items) { d ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(d.label, style = MaterialTheme.typography.labelLarge)
                Text(
                    d.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (d.level) {
                        DiagLevel.ERROR -> MaterialTheme.colorScheme.error
                        DiagLevel.WARN -> MaterialTheme.colorScheme.tertiary
                        DiagLevel.OK -> MaterialTheme.colorScheme.primary
                        DiagLevel.INFO -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            HorizontalDivider()
        }
    }
}
