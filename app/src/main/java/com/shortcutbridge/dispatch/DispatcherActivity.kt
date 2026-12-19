package com.shortcutbridge.dispatch

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.shortcutbridge.container
import com.shortcutbridge.core.IntentContract
import kotlinx.coroutines.launch

/**
 * Invisible trampoline. Accepts only `mapping_id` (a saved mapping), resolves it and asks Android to
 * start the target app shortcut via LauncherApps. Any other caller-supplied data is ignored.
 */
class DispatcherActivity : ComponentActivity() {
    private var inFlight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        dispatch(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dispatch(intent)
    }

    private fun dispatch(intent: Intent?) {
        // Malformed extras from a hostile or buggy caller must not crash us.
        val (id, source) = runCatching {
            intent?.getStringExtra(IntentContract.EXTRA_MAPPING_ID) to intent?.getStringExtra(IntentContract.EXTRA_SOURCE)
        }.getOrDefault(null to null)

        inFlight++
        lifecycleScope.launch {
            val result = container.launcher.launch(id, source ?: IntentContract.SOURCE_INTENT)
            if (result.isSuccess) {
                setResult(Activity.RESULT_OK)
            } else {
                setResult(Activity.RESULT_CANCELED)
                Toast.makeText(applicationContext, "Shortcut Bridge: ${result.message}", Toast.LENGTH_LONG).show()
            }
            if (--inFlight == 0) {
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }
}
