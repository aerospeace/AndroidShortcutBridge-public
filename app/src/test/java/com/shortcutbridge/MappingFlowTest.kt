package com.shortcutbridge

import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.core.PackageState
import com.shortcutbridge.core.ProfileState
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.core.StartOutcome
import com.shortcutbridge.data.MappingRepository
import com.shortcutbridge.domain.DiscoveryResult
import com.shortcutbridge.domain.MappingLauncher
import com.shortcutbridge.domain.MappingManager
import com.shortcutbridge.domain.MappingOutcome
import com.shortcutbridge.domain.ShortcutCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** End-to-end domain behaviour against a fake that mirrors Android's pinned-shortcut rules. */
class MappingFlowTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gateway = FakeGateway()
    private val icons = FakeIcons()
    private lateinit var repo: MappingRepository
    private lateinit var manager: MappingManager
    private lateinit var launcher: MappingLauncher
    private lateinit var catalog: ShortcutCatalog

    @Before
    fun setUp() {
        repo = repositoryAt(tmp.newFile().also { it.delete() }, scope)
        manager = MappingManager(repo, gateway, icons, Dispatchers.Unconfined) { 2_000L }
        launcher = MappingLauncher(repo, gateway, Dispatchers.Unconfined) { 3_000L }
        catalog = ShortcutCatalog(gateway, Dispatchers.Unconfined)
        gateway.publish("com.openai.chatgpt", "voice", label = "Voice")
        gateway.publish("com.openai.chatgpt", "new_chat")
        gateway.publish("com.whatsapp", "camera")
    }

    @After
    fun tearDown() = scope.cancel()

    private fun voice(): DiscoveredShortcut = gateway.published.first { it.key.shortcutId == "voice" }

    private fun create(shortcut: DiscoveredShortcut = voice(), name: String = "ChatGPT Voice") =
        runBlocking { manager.create(shortcut, "ChatGPT", name) }

    @Test
    fun discoveryRequiresHostPermission() = runBlocking {
        gateway.access = HostAccess.DENIED
        assertEquals(DiscoveryResult.Unavailable(HostAccess.DENIED), catalog.discover())
        gateway.access = HostAccess.GRANTED
        val ok = catalog.discover() as DiscoveryResult.Success
        assertEquals(listOf("com.openai.chatgpt", "com.whatsapp"), ok.apps.map { it.packageName })
    }

    @Test
    fun discoverySkipsPausedProfilesWithWarning() = runBlocking {
        gateway.profiles[10L] = ProfileState.PAUSED
        val ok = catalog.discover() as DiscoveryResult.Success
        assertEquals(1, ok.warnings.size)
    }

    @Test
    fun createPinsShortcutAndLaunchWorksAfterLosingHomeRole() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        assertEquals("chatgpt-voice", m.id)
        assertTrue(m.pinned)
        assertTrue(m.id in icons.saved)

        gateway.access = HostAccess.DENIED // user switched back to Nova
        val r = launcher.launch("chatgpt-voice", IntentContract.SOURCE_LEGACY_SHORTCUT)
        assertTrue(r.message, r.isSuccess)
        assertEquals(ShortcutKey("com.openai.chatgpt", "voice", 0), gateway.started.single())
        assertEquals(IntentContract.SOURCE_LEGACY_SHORTCUT, repo.snapshot().lastLaunch?.source)
    }

    @Test
    fun createWithoutHostPermissionFails() {
        gateway.access = HostAccess.DENIED
        val r = create()
        assertTrue(r is MappingOutcome.Error)
        assertTrue(runBlocking { repo.snapshot().mappings.isEmpty() })
    }

    @Test
    fun createRejectsDisabledShortcutAndBlankName() {
        gateway.publish("com.x", "off", enabled = false)
        assertTrue(create(gateway.published.last()) is MappingOutcome.Error)
        assertTrue(create(name = "   ") is MappingOutcome.Error)
    }

    @Test
    fun secondMappingForSamePackageKeepsFirstPinned() = runBlocking {
        create()
        create(gateway.published.first { it.key.shortcutId == "new_chat" }, "New chat")
        assertEquals(listOf("new_chat", "voice"), gateway.pinnedByUs["com.openai.chatgpt" to 0L])
    }

    @Test
    fun pinFailureKeepsMappingWithWarning() = runBlocking {
        gateway.pinThrows = IllegalStateException("profile restricted")
        val r = create() as MappingOutcome.Ok
        assertFalse(r.mapping.pinned)
        assertNotNull(r.warning)
        assertTrue(r.warning!!.contains("profile restricted"))
    }

    @Test
    fun unpinnedShortcutIsDeniedWithoutHomeRole() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        gateway.pinnedByUs.clear() // e.g. app data cleared
        gateway.access = HostAccess.DENIED
        val r = launcher.launch(m.id, IntentContract.SOURCE_INTENT)
        assertEquals("permission_denied", r.code)
        assertNotNull(r.hint)
    }

    @Test
    fun nonexistentAndInvalidIds() = runBlocking {
        assertEquals("unknown_mapping", launcher.launch("nope", IntentContract.SOURCE_INTENT).code)
        assertEquals("invalid_id", launcher.launch("Not Valid", IntentContract.SOURCE_INTENT).code)
        assertEquals("invalid_id", launcher.launch(null, IntentContract.SOURCE_INTENT).code)
        assertEquals("invalid_id", repo.snapshot().lastError?.code)
    }

    @Test
    fun uninstalledDisabledAppAndProfileStates() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        gateway.packages["com.openai.chatgpt" to 0L] = PackageState.NOT_INSTALLED
        assertEquals("app_not_installed", launcher.launch(m.id, "").code)
        gateway.packages["com.openai.chatgpt" to 0L] = PackageState.DISABLED
        assertEquals("app_disabled", launcher.launch(m.id, "").code)
        gateway.packages["com.openai.chatgpt" to 0L] = PackageState.INSTALLED
        gateway.profiles[0L] = ProfileState.LOCKED
        assertEquals("profile_locked", launcher.launch(m.id, "").code)
        gateway.profiles.remove(0L)
        assertEquals("profile_removed", launcher.launch(m.id, "").code)
        assertEquals("profile_removed", repo.get(m.id)?.lastResult?.code)
    }

    @Test
    fun removedOrDisabledShortcutIsActionable() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        gateway.published.removeAll { it.key.shortcutId == "voice" }
        gateway.access = HostAccess.DENIED
        val r = launcher.launch(m.id, "")
        assertEquals("shortcut_unavailable", r.code)
        assertNotNull(r.hint)
    }

    @Test
    fun startFailureClassesMapToResults() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        gateway.startOverride = StartOutcome.UserLocked("IllegalStateException: user locked")
        assertEquals("profile_locked", launcher.launch(m.id, "").code)
        gateway.startOverride = StartOutcome.Failed("boom")
        assertEquals("error", launcher.launch(m.id, "").code)
    }

    @Test
    fun refreshUpdatesLabelAndDetectsRenamedShortcut() = runBlocking {
        val m = (create() as MappingOutcome.Ok).mapping
        val idx = gateway.published.indexOfFirst { it.key.shortcutId == "voice" }
        gateway.published[idx] = gateway.published[idx].copy(shortLabel = "Voice mode")
        val refreshed = manager.refresh(m.id) as MappingOutcome.Ok
        assertEquals("Voice mode", refreshed.mapping.shortcutLabel)
        assertEquals(2_000L, refreshed.mapping.refreshedAtMillis)

        gateway.published.removeAt(idx) // app update renamed the shortcut ID
        assertTrue(manager.refresh(m.id) is MappingOutcome.Error)

        gateway.access = HostAccess.DENIED
        assertTrue(manager.refresh(m.id) is MappingOutcome.Error)
    }

    @Test
    fun deleteUnpinsOnlyWhenUnreferenced() = runBlocking {
        val a = (create() as MappingOutcome.Ok).mapping
        val b = (create(name = "Voice again") as MappingOutcome.Ok).mapping
        manager.delete(a.id)
        assertEquals(listOf("voice"), gateway.pinnedByUs["com.openai.chatgpt" to 0L])
        manager.delete(b.id)
        assertEquals(emptyList<String>(), gateway.pinnedByUs["com.openai.chatgpt" to 0L])
        assertTrue(icons.saved.isEmpty())
    }

    @Test
    fun deleteWithoutHomeRoleStillRemovesMapping() = runBlocking {
        val a = (create() as MappingOutcome.Ok).mapping
        gateway.access = HostAccess.DENIED
        assertNotNull(manager.delete(a.id))
        assertTrue(repo.snapshot().mappings.isEmpty())
        assertEquals("unknown_mapping", launcher.launch(a.id, "").code)
    }
}
