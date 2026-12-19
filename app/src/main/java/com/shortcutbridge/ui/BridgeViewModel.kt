package com.shortcutbridge.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shortcutbridge.AppContainer
import com.shortcutbridge.core.AppShortcuts
import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.core.ShortcutGrouping
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.data.Mapping
import com.shortcutbridge.domain.DiscoveryResult
import com.shortcutbridge.domain.MappingOutcome
import com.shortcutbridge.system.DiagItem
import com.shortcutbridge.system.DiagnosticsCollector
import com.shortcutbridge.system.Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AccessState(
    val hostAccess: HostAccess = HostAccess.DENIED,
    val isHome: Boolean = false,
    val roleAvailable: Boolean = true,
    val defaultHome: String? = null,
    val pinToHomeSupported: Boolean = false,
)

data class DiscoverUiState(
    val loading: Boolean = false,
    val all: List<AppShortcuts> = emptyList(),
    val query: String = "",
    val warnings: List<String> = emptyList(),
    val error: String? = null,
    val scanned: Boolean = false,
) {
    val visible: List<AppShortcuts> get() = ShortcutGrouping.filter(all, query)
}

/** Shared by all screens: one ViewModel per screen would duplicate access/role bookkeeping. */
class BridgeViewModel(private val c: AppContainer) : ViewModel() {
    private val _access = MutableStateFlow(AccessState())
    val access: StateFlow<AccessState> = _access.asStateFlow()

    private val _discover = MutableStateFlow(DiscoverUiState())
    val discover: StateFlow<DiscoverUiState> = _discover.asStateFlow()

    val mappings: StateFlow<List<Mapping>> = c.repository.mappings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _diagnostics = MutableStateFlow<List<DiagItem>>(emptyList())
    val diagnostics: StateFlow<List<DiagItem>> = _diagnostics.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Bumped whenever mapping icons change so cached images reload. */
    private val _iconVersion = MutableStateFlow(0)
    val iconVersion: StateFlow<Int> = _iconVersion.asStateFlow()

    fun consumeMessage() = _message.update { null }

    fun refreshAccess() {
        viewModelScope.launch {
            val previous = _access.value.hostAccess
            val next = withContext(Dispatchers.IO) {
                AccessState(
                    hostAccess = c.gateway.hostAccess(),
                    isHome = c.homeRole.isHomeRoleHeld,
                    roleAvailable = c.homeRole.isRoleAvailable,
                    defaultHome = c.homeRole.defaultHomePackage(),
                    pinToHomeSupported = c.homeShortcuts.isSupported,
                )
            }
            _access.value = next
            if (next.hostAccess == HostAccess.GRANTED && (previous != HostAccess.GRANTED || !_discover.value.scanned)) {
                scan()
            }
        }
    }

    fun scan() {
        viewModelScope.launch {
            _discover.update { it.copy(loading = true, error = null) }
            when (val r = c.catalog.discover()) {
                is DiscoveryResult.Success -> _discover.update {
                    it.copy(loading = false, all = r.apps, warnings = r.warnings, scanned = true)
                }
                is DiscoveryResult.Unavailable -> _discover.update {
                    it.copy(loading = false, all = emptyList(), scanned = false)
                }
                is DiscoveryResult.Failure -> _discover.update { it.copy(loading = false, error = r.message) }
            }
        }
    }

    fun setQuery(q: String) = _discover.update { it.copy(query = q) }

    fun createMapping(shortcut: DiscoveredShortcut, appLabel: String, name: String) {
        viewModelScope.launch {
            when (val r = c.manager.create(shortcut, appLabel, name)) {
                is MappingOutcome.Ok -> {
                    _iconVersion.update { it + 1 }
                    _message.value = "Created '${r.mapping.name}' (mapping_id: ${r.mapping.id})" +
                        (r.warning?.let { "\n$it" } ?: "")
                    scan()
                }
                is MappingOutcome.Error -> _message.value = r.message
            }
        }
    }

    fun test(mapping: Mapping) {
        viewModelScope.launch {
            val r = c.launcher.launch(mapping.id, IntentContract.SOURCE_IN_APP_TEST)
            if (!r.isSuccess) _message.value = r.message + (r.hint?.let { "\n$it" } ?: "")
        }
    }

    fun rename(mapping: Mapping, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            c.repository.rename(mapping.id, name)
            c.repository.get(mapping.id)?.let { updated ->
                withContext(Dispatchers.IO) { c.homeShortcuts.onMappingUpdated(updated, c.icons.load(updated.id)) }
            }
        }
    }

    fun delete(mapping: Mapping) {
        viewModelScope.launch {
            c.manager.delete(mapping.id)
            withContext(Dispatchers.IO) { c.homeShortcuts.onMappingDeleted(mapping.id) }
            _message.value = "Deleted '${mapping.name}'"
        }
    }

    fun refreshMapping(mapping: Mapping) {
        viewModelScope.launch {
            _message.value = when (val r = c.manager.refresh(mapping.id)) {
                is MappingOutcome.Ok -> {
                    _iconVersion.update { it + 1 }
                    withContext(Dispatchers.IO) { c.homeShortcuts.onMappingUpdated(r.mapping, c.icons.load(r.mapping.id)) }
                    r.warning ?: "Refreshed '${r.mapping.name}'"
                }
                is MappingOutcome.Error -> r.message
            }
        }
    }

    fun pinToHome(mapping: Mapping) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { c.homeShortcuts.requestPin(mapping, c.icons.load(mapping.id)) }
            if (!ok) _message.value = "The current launcher does not support pinning shortcuts."
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            _diagnostics.value = withContext(Dispatchers.IO) { c.diagnostics.collect(c.repository.snapshot()) }
        }
    }

    fun diagnosticsText(): String = DiagnosticsCollector.asText(_diagnostics.value)

    fun showMessage(text: String) {
        _message.value = text
    }

    suspend fun shortcutIcon(key: ShortcutKey, sizePx: Int): Bitmap? =
        withContext(Dispatchers.IO) { c.gateway.shortcutIcon(key, sizePx) }

    suspend fun appIcon(packageName: String, serial: Long, sizePx: Int): Bitmap? =
        withContext(Dispatchers.IO) { c.gateway.appIcon(packageName, serial)?.let { Icons.render(it, sizePx) } }

    suspend fun mappingIcon(id: String): Bitmap? = withContext(Dispatchers.IO) { c.icons.load(id) }
}
