package com.shortcutbridge

import com.shortcutbridge.core.IntentContract
import com.shortcutbridge.core.MappingIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentContractTest {
    @Test
    fun publicContractIsStable() {
        assertEquals("com.shortcutbridge.action.LAUNCH", IntentContract.ACTION_LAUNCH)
        assertEquals("com.shortcutbridge", IntentContract.PACKAGE)
        assertEquals("mapping_id", IntentContract.EXTRA_MAPPING_ID)
        assertEquals("com.shortcutbridge.dispatch.DispatcherActivity", IntentContract.DISPATCHER_CLASS)
    }

    @Test
    fun validIds() {
        listOf("chatgpt-voice", "a", "maps_home", "x1-2_3", "a".repeat(64)).forEach {
            assertTrue(it, IntentContract.isValidMappingId(it))
        }
    }

    @Test
    fun invalidIds() {
        listOf(null, "", "-lead", "_lead", "UPPER", "with space", "../etc", "a/b", "ü", "a".repeat(65), "id\n").forEach {
            assertFalse(it.toString(), IntentContract.isValidMappingId(it))
        }
    }

    @Test
    fun sourceIsNormalized() {
        assertEquals(IntentContract.SOURCE_LEGACY_SHORTCUT, IntentContract.normalizeSource(IntentContract.SOURCE_LEGACY_SHORTCUT))
        assertEquals(IntentContract.SOURCE_INTENT, IntentContract.normalizeSource(null))
        assertEquals(IntentContract.SOURCE_INTENT, IntentContract.normalizeSource("anything"))
    }

    @Test
    fun slugify() {
        assertEquals("chatgpt-voice", MappingIds.slugify("ChatGPT Voice"))
        assertEquals("whatsapp-camera", MappingIds.slugify("  WhatsApp — Camera!! "))
        assertEquals("mapping", MappingIds.slugify("🎙️"))
        assertEquals(40, MappingIds.slugify("x".repeat(100)).length)
    }

    @Test
    fun slugsAreAlwaysValidIds() {
        listOf("ChatGPT Voice", "---", "Google Maps: Home", "x".repeat(200), "1", "Ä Ö Ü").forEach {
            assertTrue(it, IntentContract.isValidMappingId(MappingIds.slugify(it)))
        }
    }

    @Test
    fun uniqueIdAppendsSuffix() {
        assertEquals("chatgpt-voice", MappingIds.uniqueId("ChatGPT Voice", emptyList()))
        assertEquals("chatgpt-voice-2", MappingIds.uniqueId("ChatGPT Voice", listOf("chatgpt-voice")))
        assertEquals("chatgpt-voice-3", MappingIds.uniqueId("ChatGPT Voice", listOf("chatgpt-voice", "chatgpt-voice-2")))
    }
}
