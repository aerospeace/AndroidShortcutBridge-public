package com.shortcutbridge

import com.shortcutbridge.core.DiscoveredShortcut
import com.shortcutbridge.core.PinSets
import com.shortcutbridge.core.ShortcutGrouping
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.core.ShortcutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutGroupingTest {
    private fun s(pkg: String, id: String, label: String, serial: Long = 0, enabled: Boolean = true, rank: Int = 0, long: String? = null) =
        DiscoveredShortcut(ShortcutKey(pkg, id, serial), label, long, setOf(ShortcutKind.MANIFEST), enabled, null, null, rank)

    private val shortcuts = listOf(
        s("com.openai.chatgpt", "voice", "Voice", rank = 1),
        s("com.openai.chatgpt", "new_chat", "New chat", rank = 0),
        s("com.whatsapp", "camera", "Camera"),
        s("com.whatsapp", "camera", "Camera", serial = 10),
        s("com.google.android.apps.maps", "home", "Home", enabled = false, long = "Navigate home"),
    )
    private val labels = mapOf("com.openai.chatgpt" to "ChatGPT", "com.whatsapp" to "WhatsApp", "com.google.android.apps.maps" to "Maps")
    private val grouped = ShortcutGrouping.group(shortcuts, { p, _ -> labels.getValue(p) }, { it != 0L })

    @Test
    fun groupsByAppAndProfileSortedByLabel() {
        assertEquals(listOf("ChatGPT", "Maps", "WhatsApp", "WhatsApp"), grouped.map { it.appLabel })
        assertEquals(listOf(false, true), grouped.filter { it.packageName == "com.whatsapp" }.map { it.isWorkProfile })
    }

    @Test
    fun shortcutsSortedByEnabledThenRank() {
        assertEquals(listOf("new_chat", "voice"), grouped.first().shortcuts.map { it.key.shortcutId })
    }

    @Test
    fun filterMatchesAppNameShortcutLabelAndId() {
        assertEquals(listOf("ChatGPT"), ShortcutGrouping.filter(grouped, "chatgpt").map { it.appLabel })
        val voice = ShortcutGrouping.filter(grouped, "VOICE")
        assertEquals(1, voice.size)
        assertEquals(listOf("voice"), voice[0].shortcuts.map { it.key.shortcutId })
        assertEquals(listOf("home"), ShortcutGrouping.filter(grouped, "navigate").flatMap { it.shortcuts }.map { it.key.shortcutId })
        assertEquals(listOf("new_chat"), ShortcutGrouping.filter(grouped, "new_c").flatMap { it.shortcuts }.map { it.key.shortcutId })
        assertTrue(ShortcutGrouping.filter(grouped, "zzz").isEmpty())
        assertEquals(grouped, ShortcutGrouping.filter(grouped, "  "))
    }

    @Test
    fun displayLabelFallsBackToIdForMalformedMetadata() {
        assertEquals("weird_id", s("p", "weird_id", "").displayLabel)
        assertEquals("Long", s("p", "x", " ", long = "Long").displayLabel)
    }

    @Test
    fun pinSetKeepsExistingPins() {
        assertEquals(listOf("a", "b", "c"), PinSets.afterAdding(listOf("b"), listOf("a", "b"), "c"))
        assertEquals(listOf("a"), PinSets.afterAdding(emptyList(), emptyList(), "a"))
    }

    @Test
    fun pinSetAfterRemovingKeepsOnlyReferenced() {
        assertEquals(listOf("a"), PinSets.afterRemoving(listOf("a", "a")))
        assertTrue(PinSets.afterRemoving(emptyList()).isEmpty())
    }
}
