package com.shortcutbridge

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.shortcutbridge.TestEnv.app
import com.shortcutbridge.TestEnv.container
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.data.LaunchRecord
import com.shortcutbridge.data.Mapping
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the exported dispatcher exactly as an automation app would (explicit/implicit intents). */
@RunWith(AndroidJUnit4::class)
class DispatcherContractTest {
    private val created = mutableListOf<String>()

    @After
    fun cleanUp() = runBlocking { created.forEach { container.repository.delete(it) } }

    @Test
    fun launchActionResolvesToExportedDispatcherOnly() {
        val matches = app.packageManager.queryIntentActivities(
            Intent(IntentContract.ACTION_LAUNCH).setPackage(IntentContract.PACKAGE),
            0,
        )
        assertEquals(1, matches.size)
        assertEquals(IntentContract.DISPATCHER_CLASS, matches[0].activityInfo.name)
        assertTrue(matches[0].activityInfo.exported)
    }

    @Test
    fun unknownMappingIdIsReported() {
        val implicit = dispatch(Intent(IntentContract.ACTION_LAUNCH).putExtra(IntentContract.EXTRA_MAPPING_ID, "does-not-exist-42"), explicit = false)
        assertEquals("unknown_mapping", implicit.code)
        val explicit = dispatch(Intent(IntentContract.ACTION_LAUNCH).putExtra(IntentContract.EXTRA_MAPPING_ID, "does-not-exist-42"))
        assertEquals("unknown_mapping", explicit.code)
    }

    @Test
    fun invalidAndMissingIdsAreRejected() {
        assertEquals("invalid_id", dispatch(Intent(IntentContract.ACTION_LAUNCH).putExtra(IntentContract.EXTRA_MAPPING_ID, "../../etc/passwd")).code)
        assertEquals("invalid_id", dispatch(Intent(IntentContract.ACTION_LAUNCH)).code)
        assertEquals("invalid_id", dispatch(Intent(IntentContract.ACTION_LAUNCH).putExtra(IntentContract.EXTRA_MAPPING_ID, 42)).code)
    }

    @Test
    fun callerSuppliedIntentsAndComponentsAreIgnored() {
        val hostile = Intent(IntentContract.ACTION_LAUNCH)
            .setData(Uri.parse("content://evil/data"))
            .putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_DELETE, Uri.parse("package:com.android.settings")))
            .putExtra("component", "com.android.settings/.Settings")
            .putExtra(IntentContract.EXTRA_MAPPING_ID, "no-such-mapping")
        assertEquals("unknown_mapping", dispatch(hostile).code)
    }

    @Test
    fun uninstalledAppIsReportedWithHint() {
        val m = addMapping("com.shortcutbridge.not.installed.app", TestEnv.mySerial)
        val r = dispatch(launchIntent(m.id))
        assertEquals("app_not_installed", r.code)
        assertTrue(r.hint!!.isNotBlank())
        val stored = runBlocking { container.repository.get(m.id) }!!
        assertEquals("app_not_installed", stored.lastResult?.code)
    }

    @Test
    fun removedProfileIsReported() {
        val m = addMapping("com.android.settings", 987_654L)
        assertEquals("profile_removed", dispatch(launchIntent(m.id)).code)
    }

    @Test
    fun sourceIsRecordedForDiagnostics() {
        val m = addMapping("com.shortcutbridge.not.installed.app", TestEnv.mySerial)
        val r = dispatch(launchIntent(m.id).putExtra(IntentContract.EXTRA_SOURCE, IntentContract.SOURCE_LEGACY_SHORTCUT))
        assertEquals(IntentContract.SOURCE_LEGACY_SHORTCUT, r.source)
        val spoofed = dispatch(launchIntent(m.id).putExtra(IntentContract.EXTRA_SOURCE, "<script>"))
        assertEquals(IntentContract.SOURCE_INTENT, spoofed.source)
    }

    private fun launchIntent(id: String) = Intent(IntentContract.ACTION_LAUNCH).putExtra(IntentContract.EXTRA_MAPPING_ID, id)

    private fun addMapping(pkg: String, serial: Long): Mapping = runBlocking {
        container.repository.add(Mapping(id = "", name = "Test ${System.nanoTime()}", packageName = pkg, shortcutId = "x", userSerial = serial))
    }.also { created += it.id }

    /** Starts the dispatcher like MacroDroid's "Send Intent" (target: Activity) and waits for its record. */
    private fun dispatch(intent: Intent, explicit: Boolean = true): LaunchRecord {
        val before = runBlocking { container.repository.snapshot().lastLaunch?.atMillis ?: 0L }
        Thread.sleep(5)
        if (explicit) intent.setClassName(IntentContract.PACKAGE, IntentContract.DISPATCHER_CLASS) else intent.setPackage(IntentContract.PACKAGE)
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var record: LaunchRecord? = null
        TestEnv.waitFor("dispatcher result") {
            record = runBlocking { container.repository.snapshot().lastLaunch }?.takeIf { it.atMillis > before }
            record != null
        }
        return record!!
    }
}
