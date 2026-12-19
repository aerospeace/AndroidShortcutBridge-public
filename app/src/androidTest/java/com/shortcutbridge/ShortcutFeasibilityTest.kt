package com.shortcutbridge

import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Process
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.shortcutbridge.TestEnv.app
import com.shortcutbridge.TestEnv.container
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.core.ShortcutKind
import com.shortcutbridge.core.StartOutcome
import com.shortcutbridge.domain.DiscoveryResult
import com.shortcutbridge.domain.MappingOutcome
import com.shortcutbridge.probe.ProbePublisherActivity
import com.shortcutbridge.probe.ProbeTargetActivity
import com.shortcutbridge.system.BridgeIntents
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Step 1 feasibility proof, executed on a real Android build:
 *  - a normal app cannot read or start another app's shortcuts,
 *  - the default home app can discover and pin them,
 *  - after handing the home role back, the pinned shortcut still launches (non-exported target),
 *  - unpinned shortcuts and direct activity starts stay blocked.
 */
@RunWith(AndroidJUnit4::class)
class ShortcutFeasibilityTest {
    private lateinit var originalHome: String
    private val createdIds = mutableListOf<String>()

    @Before
    fun setUp() {
        originalHome = TestEnv.currentHomePackage().takeUnless { it == app.packageName }
            ?: error("Test requires a launcher other than Shortcut Bridge to be the default home app")
        TestEnv.setHome(originalHome)
        TestEnv.publishProbeShortcuts()
    }

    @After
    fun tearDown() {
        TestEnv.closeProbeTarget()
        TestEnv.setHome(originalHome)
        runBlocking { createdIds.forEach { container.manager.delete(it) } }
    }

    @Test
    fun normalAppHasNoShortcutHostPermission() {
        assertEquals(HostAccess.DENIED, container.gateway.hostAccess())
        val result = runBlocking { container.catalog.discover() }
        assertEquals(DiscoveryResult.Unavailable(HostAccess.DENIED), result)

        val la = app.getSystemService(LauncherApps::class.java)
        try {
            la.getShortcuts(LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC), Process.myUserHandle())
            fail("getShortcuts() must throw SecurityException for a non-launcher")
        } catch (e: SecurityException) {
            Log.i(TAG, "getShortcuts as non-launcher: ${e.message}")
        }
    }

    @Test
    fun unpinnedShortcutCannotBeStartedWithoutHomeRole() {
        val outcome = container.gateway.startShortcut(TestEnv.testPackage, ProbePublisherActivity.ID_UNPINNED, TestEnv.mySerial)
        Log.i(TAG, "startShortcut(unpinned) as non-launcher: $outcome")
        assertTrue("Expected PermissionDenied, got $outcome", outcome is StartOutcome.PermissionDenied)
    }

    @Test
    fun nonExportedTargetCannotBeStartedDirectly() {
        val intent = Intent().setClassName(TestEnv.testPackage, ProbeTargetActivity::class.java.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(intent)
            fail("Starting a non-exported activity of another app must fail")
        } catch (e: SecurityException) {
            Log.i(TAG, "Direct start of non-exported activity: ${e.message}")
        }
    }

    @Test
    fun pinnedShortcutLaunchesAfterHomeRoleIsReturned() = runBlocking {
        // 1. Temporarily become the default home app: discovery works.
        TestEnv.setHome(app.packageName)
        val shortcut = findProbe(ProbePublisherActivity.ID_PINNED)
        assertTrue(ShortcutKind.DYNAMIC in shortcut.kinds)

        // 2. Create the mapping: Shortcut Bridge pins the shortcut for itself.
        val created = container.manager.create(shortcut, "SB Probe", "Probe pinned ${System.nanoTime()}")
        assertTrue("create failed: $created", created is MappingOutcome.Ok)
        val mapping = (created as MappingOutcome.Ok).mapping
        createdIds += mapping.id
        assertTrue("Android should confirm the pin", mapping.pinned)

        // 3. Hand the home role back to the original launcher.
        TestEnv.setHome(originalHome)
        assertEquals(HostAccess.DENIED, container.gateway.hostAccess())

        // 4. Launch through the domain API.
        val direct = container.launcher.launch(mapping.id, IntentContract.SOURCE_IN_APP_TEST)
        assertTrue("launch failed: ${direct.code} ${direct.message}", direct.isSuccess)
        assertTrue("probe target did not appear", TestEnv.waitForProbeTarget(ProbePublisherActivity.ID_PINNED))
        TestEnv.closeProbeTarget()

        // 5. Launch exactly as an automation app would: explicit intent to the exported dispatcher.
        app.startActivity(BridgeIntents.launch(app, mapping.id, IntentContract.SOURCE_INTENT))
        assertTrue("dispatcher launch did not reach target", TestEnv.waitForProbeTarget(ProbePublisherActivity.ID_PINNED))
        val record = container.repository.snapshot().lastLaunch!!
        assertEquals(mapping.id, record.mappingId)
        assertEquals("success", record.code)
        TestEnv.closeProbeTarget()

        // 6. The publisher removes its dynamic shortcuts: the pinned copy survives.
        TestEnv.publishProbeShortcuts(ProbePublisherActivity.OP_REMOVE_DYNAMIC)
        TestEnv.setHome(app.packageName)
        TestEnv.waitFor("dynamic shortcut removal") {
            val s = container.gateway.queryShortcuts(TestEnv.mySerial, TestEnv.testPackage, listOf(ProbePublisherActivity.ID_PINNED)).singleOrNull()
            s != null && ShortcutKind.DYNAMIC !in s.kinds && ShortcutKind.PINNED in s.kinds
        }
        TestEnv.setHome(originalHome)
        val afterRemoval = container.launcher.launch(mapping.id, IntentContract.SOURCE_IN_APP_TEST)
        assertTrue("pinned shortcut should survive dynamic removal: ${afterRemoval.message}", afterRemoval.isSuccess)
        assertTrue(TestEnv.waitForProbeTarget(ProbePublisherActivity.ID_PINNED))
        TestEnv.closeProbeTarget()

        // 7. The publisher disables the shortcut: actionable failure, no crash.
        TestEnv.publishProbeShortcuts(ProbePublisherActivity.OP_DISABLE)
        TestEnv.setHome(app.packageName)
        TestEnv.waitFor("probe shortcut to be disabled") {
            container.gateway.queryShortcuts(TestEnv.mySerial, TestEnv.testPackage, listOf(ProbePublisherActivity.ID_PINNED))
                .singleOrNull()?.enabled == false
        }
        TestEnv.setHome(originalHome)
        val disabled = container.launcher.launch(mapping.id, IntentContract.SOURCE_IN_APP_TEST)
        Log.i(TAG, "launch of disabled shortcut: ${disabled.code} ${disabled.message}")
        assertFalse(disabled.isSuccess)
        assertEquals("shortcut_unavailable", disabled.code)
    }

    @Test
    fun deletingMappingUnpinsWhileHome() = runBlocking {
        TestEnv.setHome(app.packageName)
        val shortcut = findProbe(ProbePublisherActivity.ID_PINNED)
        val mapping = (container.manager.create(shortcut, "SB Probe", "Probe delete") as MappingOutcome.Ok).mapping
        assertTrue(mapping.pinned)
        container.manager.delete(mapping.id)
        val stillPinned = container.gateway.queryShortcuts(TestEnv.mySerial, TestEnv.testPackage, listOf(shortcut.key.shortcutId), pinnedOnly = true)
        assertTrue("shortcut should be unpinned after delete", stillPinned.none { ShortcutKind.PINNED in it.kinds })
    }

    private fun findProbe(id: String) = run {
        var found: com.shortcutbridge.core.DiscoveredShortcut? = null
        TestEnv.waitFor("probe shortcut $id to be discoverable") {
            val r = runBlocking { container.catalog.discover() }
            found = (r as? DiscoveryResult.Success)?.apps
                ?.firstOrNull { it.packageName == TestEnv.testPackage }
                ?.shortcuts?.firstOrNull { it.key.shortcutId == id }
            found != null
        }
        found!!
    }

    companion object {
        private const val TAG = "SBFeasibility"
    }
}
