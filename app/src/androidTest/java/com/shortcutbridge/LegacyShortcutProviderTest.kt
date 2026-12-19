package com.shortcutbridge

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.shortcutbridge.TestEnv.app
import com.shortcutbridge.TestEnv.container
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.data.Mapping
import com.shortcutbridge.dispatch.CreateShortcutActivity
import com.shortcutbridge.system.BridgeIntents
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies the legacy ACTION_CREATE_SHORTCUT contract consumed by MacroDroid, Edge Gestures, launchers. */
@RunWith(AndroidJUnit4::class)
class LegacyShortcutProviderTest {
    private lateinit var mapping: Mapping

    @Before
    fun setUp() = runBlocking {
        mapping = container.repository.add(
            Mapping(id = "", name = "Legacy ${System.nanoTime() % 100000}", packageName = "com.shortcutbridge.not.installed.app", shortcutId = "x", userSerial = TestEnv.mySerial),
        )
    }

    @After
    fun tearDown() = runBlocking { container.repository.delete(mapping.id); Unit }

    @Test
    fun providerIsListedInLegacyShortcutPickers() {
        val list = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0)
        val ours = list.firstOrNull { it.activityInfo.packageName == app.packageName }
        assertNotNull("Shortcut Bridge must appear in ACTION_CREATE_SHORTCUT pickers", ours)
        assertEquals(CreateShortcutActivity::class.java.name, ours!!.activityInfo.name)
        assertTrue(ours.activityInfo.exported)
    }

    @Suppress("DEPRECATION")
    @Test
    fun resultContainsClassicExtrasAndSurvivesUriRoundTrip() {
        val icon = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val result = BridgeIntents.legacyShortcutResult(app, mapping, icon)
        assertEquals(mapping.name, result.getStringExtra(Intent.EXTRA_SHORTCUT_NAME))
        assertNotNull(result.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON))
        val shortcut = result.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT)!!
        assertShortcutIntent(shortcut)

        // Automation apps persist shortcuts as URIs; the mapping must survive serialization.
        val restored = Intent.parseUri(shortcut.toUri(Intent.URI_INTENT_SCHEME), Intent.URI_INTENT_SCHEME)
        assertShortcutIntent(restored)
    }

    @Suppress("DEPRECATION")
    @Test
    fun pickerReturnsShortcutForChosenMapping() {
        val request = Intent(Intent.ACTION_CREATE_SHORTCUT).setClass(app, CreateShortcutActivity::class.java)
        ActivityScenario.launchActivityForResult<CreateShortcutActivity>(request).use { scenario ->
            val row = TestEnv.device.wait(Until.findObject(By.text(mapping.name)), 8000)
            assertNotNull("mapping not shown in picker", row)
            row.click()
            val result = scenario.result
            assertEquals(Activity.RESULT_OK, result.resultCode)
            val data = result.resultData!!
            assertEquals(mapping.name, data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME))
            assertShortcutIntent(data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT)!!)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun returnedShortcutIntentReachesDispatcher() {
        val shortcut = BridgeIntents.legacyShortcutResult(app, mapping, null)
            .getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT)!!
        val before = System.currentTimeMillis()
        app.startActivity(shortcut)
        TestEnv.waitFor("legacy shortcut dispatch") {
            val r = runBlocking { container.repository.snapshot().lastLaunch }
            r != null && r.atMillis >= before && r.mappingId == mapping.id
        }
        val r = runBlocking { container.repository.snapshot().lastLaunch }!!
        assertEquals(IntentContract.SOURCE_LEGACY_SHORTCUT, r.source)
        assertEquals("app_not_installed", r.code)
    }

    private fun assertShortcutIntent(intent: Intent) {
        assertEquals(ComponentName(app.packageName, IntentContract.DISPATCHER_CLASS), intent.component)
        assertEquals(IntentContract.ACTION_LAUNCH, intent.action)
        assertEquals(mapping.id, intent.getStringExtra(IntentContract.EXTRA_MAPPING_ID))
    }
}
