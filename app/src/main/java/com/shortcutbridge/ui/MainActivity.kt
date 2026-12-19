package com.shortcutbridge.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.shortcutbridge.R
import com.shortcutbridge.container

enum class Tab(val title: String, val icon: Int) {
    DISCOVER("Discover", R.drawable.ic_search),
    MAPPINGS("Mappings", R.drawable.ic_list),
    DIAGNOSTICS("Diagnostics", R.drawable.ic_info),
}

class MainActivity : ComponentActivity() {
    private val vm: BridgeViewModel by viewModels {
        viewModelFactory { initializer { BridgeViewModel(container) } }
    }

    // Tracks the opt-in "temporary home app" flow so the HOME entry point is only removed after the
    // user has actually left for the role dialog/settings and come back.
    private var homeFlowActive = false
    private var stoppedDuringFlow = false

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!container.homeRole.isHomeRoleHeld) {
            vm.showMessage(
                "Android did not grant the home role. Use \"Home app settings\" and select Shortcut Bridge instead.",
            )
        }
        vm.refreshAccess()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            BridgeTheme {
                BridgeApp(
                    vm = vm,
                    onBecomeHome = ::becomeHome,
                    onOpenHomeSettings = ::openHomeSettings,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!homeFlowActive || stoppedDuringFlow) {
            homeFlowActive = false
            stoppedDuringFlow = false
            container.homeRole.cleanUpIfNotHome()
        }
        vm.refreshAccess()
    }

    override fun onStop() {
        super.onStop()
        if (homeFlowActive) stoppedDuringFlow = true
    }

    private fun becomeHome() {
        homeFlowActive = true
        stoppedDuringFlow = false
        val request = container.homeRole.prepareRoleRequest()
        if (request != null) {
            try {
                roleRequest.launch(request)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall through to the settings screen.
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        homeFlowActive = true
        stoppedDuringFlow = false
        if (!container.homeRole.isHomeRoleHeld) container.homeRole.setHomeAliasEnabled(true)
        try {
            startActivity(container.homeRole.homeSettingsIntent())
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BridgeApp(vm: BridgeViewModel, onBecomeHome: () -> Unit, onOpenHomeSettings: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.DISCOVER) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            vm.consumeMessage()
        }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Shortcut Bridge · ${tab.title}") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(painterResource(t.icon), contentDescription = null) },
                        label = { Text(t.title) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.DISCOVER -> DiscoverScreen(vm, onBecomeHome, onOpenHomeSettings)
                Tab.MAPPINGS -> MappingsScreen(vm, onGoToDiscover = { tab = Tab.DISCOVER })
                Tab.DIAGNOSTICS -> DiagnosticsScreen(vm)
            }
        }
    }
}
