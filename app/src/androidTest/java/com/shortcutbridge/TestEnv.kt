package com.shortcutbridge

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.UserManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.shortcutbridge.core.HostAccess
import com.shortcutbridge.probe.ProbePublisherActivity
import com.shortcutbridge.probe.ProbeTargetActivity

/** Test-only helpers. The shell is used here solely to arrange device state, never by the app. */
object TestEnv {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val app: Context get() = instrumentation.targetContext
    val testPackage: String get() = instrumentation.context.packageName
    val device: UiDevice get() = UiDevice.getInstance(instrumentation)
    val container get() = app.container
    val mySerial: Long get() = app.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())

    fun shell(cmd: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() }.trim()
    }

    fun currentHomePackage(): String? =
        shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
            .lines().lastOrNull()?.substringBefore('/')?.takeIf { '.' in it && it != "android" }

    /** Equivalent to the user choosing a default home app (role grant). */
    fun setHome(pkg: String) {
        if (pkg == app.packageName) container.homeRole.setHomeAliasEnabled(true)
        shell("cmd role add-role-holder android.app.role.HOME $pkg 0")
        val wanted = if (pkg == app.packageName) HostAccess.GRANTED else HostAccess.DENIED
        waitFor("host access $wanted after setting home to $pkg") { container.gateway.hostAccess() == wanted }
        if (pkg != app.packageName) container.homeRole.cleanUpIfNotHome()
    }

    fun publishProbeShortcuts(op: String = ProbePublisherActivity.OP_PUBLISH) {
        app.startActivity(
            Intent().setComponent(ComponentName(testPackage, ProbePublisherActivity::class.java.name))
                .putExtra(ProbePublisherActivity.EXTRA_OP, op)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
        )
        Thread.sleep(1500)
    }

    fun waitForProbeTarget(shortcutId: String, timeoutMs: Long = 8000): Boolean =
        device.wait(Until.hasObject(By.text("${ProbeTargetActivity.TEXT} $shortcutId")), timeoutMs) == true

    fun closeProbeTarget() {
        device.pressHome()
    }

    fun waitFor(what: String, timeoutMs: Long = 8000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (condition()) return
            Thread.sleep(200)
        }
        throw AssertionError("Timed out waiting for $what")
    }
}
