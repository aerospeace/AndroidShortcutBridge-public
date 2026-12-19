package com.shortcutbridge.system

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import com.shortcutbridge.R
import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.data.Mapping

/** Builds the intents handed to automation apps and launchers. All of them target the dispatcher only. */
object BridgeIntents {
    fun launch(context: Context, mappingId: String, source: String): Intent =
        Intent(IntentContract.ACTION_LAUNCH)
            .setClassName(context.packageName, IntentContract.DISPATCHER_CLASS)
            .putExtra(IntentContract.EXTRA_MAPPING_ID, mappingId)
            .putExtra(IntentContract.EXTRA_SOURCE, source)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Shell form, handy for testing: `adb shell <this>`. */
    fun amCommand(mappingId: String): String =
        "am start -a ${IntentContract.ACTION_LAUNCH} -n ${IntentContract.PACKAGE}/${IntentContract.DISPATCHER_CLASS} " +
            "--es ${IntentContract.EXTRA_MAPPING_ID} $mappingId"

    fun shortcutInfo(context: Context, mapping: Mapping, icon: Bitmap?, source: String): ShortcutInfo =
        ShortcutInfo.Builder(context, shortcutIdFor(mapping.id))
            .setShortLabel(mapping.name.take(25).ifEmpty { mapping.id })
            .setLongLabel(mapping.name)
            .setIcon(icon?.let { Icon.createWithBitmap(it) } ?: Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launch(context, mapping.id, source))
            .build()

    /**
     * Result for the legacy ACTION_CREATE_SHORTCUT contract. Contains the classic extras read by
     * automation apps and, where possible, the modern pin request used by launchers on Android 8+.
     */
    @Suppress("DEPRECATION")
    fun legacyShortcutResult(context: Context, mapping: Mapping, icon: Bitmap?): Intent {
        val sm = context.getSystemService(ShortcutManager::class.java)
        val result = runCatching {
            sm.createShortcutResultIntent(shortcutInfo(context, mapping, icon, IntentContract.SOURCE_LEGACY_SHORTCUT))
        }.getOrNull() ?: Intent()
        result.putExtra(Intent.EXTRA_SHORTCUT_INTENT, launch(context, mapping.id, IntentContract.SOURCE_LEGACY_SHORTCUT))
        result.putExtra(Intent.EXTRA_SHORTCUT_NAME, mapping.name)
        if (icon != null) {
            result.putExtra(Intent.EXTRA_SHORTCUT_ICON, icon)
        } else {
            result.putExtra(
                Intent.EXTRA_SHORTCUT_ICON_RESOURCE,
                Intent.ShortcutIconResource.fromContext(context, R.mipmap.ic_launcher),
            )
        }
        return result
    }

    fun shortcutIdFor(mappingId: String) = "mapping_$mappingId"
}

/** Optional home-screen shortcuts for saved mappings, via the official pin request API. */
class HomeScreenShortcuts(private val context: Context) {
    private val sm = context.getSystemService(ShortcutManager::class.java)

    val isSupported: Boolean get() = sm.isRequestPinShortcutSupported

    fun requestPin(mapping: Mapping, icon: Bitmap?): Boolean {
        if (!isSupported) return false
        val id = BridgeIntents.shortcutIdFor(mapping.id)
        runCatching { sm.enableShortcuts(listOf(id)) }
        return sm.requestPinShortcut(BridgeIntents.shortcutInfo(context, mapping, icon, IntentContract.SOURCE_HOME_SHORTCUT), null)
    }

    fun onMappingUpdated(mapping: Mapping, icon: Bitmap?) {
        val id = BridgeIntents.shortcutIdFor(mapping.id)
        if (sm.pinnedShortcuts.any { it.id == id }) {
            runCatching { sm.updateShortcuts(listOf(BridgeIntents.shortcutInfo(context, mapping, icon, IntentContract.SOURCE_HOME_SHORTCUT))) }
        }
    }

    fun onMappingDeleted(mappingId: String) {
        val id = BridgeIntents.shortcutIdFor(mappingId)
        if (sm.pinnedShortcuts.any { it.id == id }) {
            runCatching { sm.disableShortcuts(listOf(id), "This Shortcut Bridge mapping was deleted") }
        }
    }
}
