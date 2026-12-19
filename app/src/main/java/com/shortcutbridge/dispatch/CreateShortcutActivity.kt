package com.shortcutbridge.dispatch

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.shortcutbridge.container
import com.shortcutbridge.data.Mapping
import com.shortcutbridge.system.BridgeIntents
import com.shortcutbridge.ui.AsyncBitmap
import com.shortcutbridge.ui.BridgeTheme
import com.shortcutbridge.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Implements the legacy ACTION_CREATE_SHORTCUT contract used by MacroDroid's "Launch Shortcut",
 * Edge Gestures and launchers. Returns a shortcut that opens the dispatcher for the chosen mapping.
 */
class CreateShortcutActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val mappingsFlow = container.repository.mappings
        setContent {
            BridgeTheme {
                val mappings by mappingsFlow.collectAsStateWithLifecycle(initialValue = null)
                Scaffold(topBar = { TopAppBar(title = { Text("Choose a Shortcut Bridge mapping") }) }) { padding ->
                    val list = mappings
                    when {
                        list == null -> Unit
                        list.isEmpty() -> Column(Modifier.padding(padding).padding(16.dp)) {
                            Text("No mappings yet. Open Shortcut Bridge, find the app shortcut on the Discover screen and create a mapping first.")
                            Button(onClick = {
                                startActivity(Intent(this@CreateShortcutActivity, MainActivity::class.java))
                                finish()
                            }, modifier = Modifier.padding(top = 12.dp)) { Text("Open Shortcut Bridge") }
                        }
                        else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                            items(list, key = { it.id }) { m -> MappingRow(m) { choose(m) } }
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun MappingRow(m: Mapping, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncBitmap("pick:${m.id}", 40.dp) { withContext(Dispatchers.IO) { container.icons.load(m.id) } }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                Text("${m.appLabel.ifBlank { m.packageName }} → ${m.shortcutLabel}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    private fun choose(m: Mapping) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                BridgeIntents.legacyShortcutResult(this@CreateShortcutActivity, m, container.icons.load(m.id))
            }
            setResult(Activity.RESULT_OK, result)
            finish()
        }
    }
}
