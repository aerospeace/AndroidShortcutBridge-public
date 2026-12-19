package com.shortcutbridge

import android.app.Application
import android.content.Context
import androidx.datastore.dataStoreFile
import com.shortcutbridge.data.MappingRepository
import com.shortcutbridge.data.createBridgeStore
import com.shortcutbridge.domain.MappingLauncher
import com.shortcutbridge.domain.MappingManager
import com.shortcutbridge.domain.ShortcutCatalog
import com.shortcutbridge.system.DiagnosticsCollector
import com.shortcutbridge.system.HomeRoleHelper
import com.shortcutbridge.system.HomeScreenShortcuts
import com.shortcutbridge.system.IconStore
import com.shortcutbridge.system.LauncherAppsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container; everything is lazy so cold starts of the dispatcher stay cheap. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val gateway by lazy { LauncherAppsGateway(app) }
    val repository by lazy { MappingRepository(createBridgeStore(app.dataStoreFile("bridge_state.json"), scope)) }
    val icons by lazy { IconStore(app, gateway) }
    val launcher by lazy { MappingLauncher(repository, gateway) }
    val manager by lazy { MappingManager(repository, gateway, icons) }
    val catalog by lazy { ShortcutCatalog(gateway) }
    val homeRole by lazy { HomeRoleHelper(app) }
    val homeShortcuts by lazy { HomeScreenShortcuts(app) }
    val diagnostics by lazy { DiagnosticsCollector(app, gateway, homeRole, homeShortcuts) }
}

class ShortcutBridgeApp : Application() {
    val container by lazy { AppContainer(this) }
}

val Context.container: AppContainer get() = (applicationContext as ShortcutBridgeApp).container
