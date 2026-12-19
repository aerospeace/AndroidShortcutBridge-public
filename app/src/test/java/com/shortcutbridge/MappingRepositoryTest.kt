package com.shortcutbridge

import com.shortcutbridge.data.LaunchRecord
import com.shortcutbridge.data.Mapping
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MappingRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    @After
    fun tearDown() = scopes.forEach { it.cancel() }

    private fun draft(name: String, pkg: String = "com.openai.chatgpt", id: String = "voice") =
        Mapping(id = "", name = name, packageName = pkg, shortcutId = id, userSerial = 0)

    @Test
    fun addAssignsUniqueIdsAndPersists() = runBlocking {
        val file = tmp.newFile("state.json").also { it.delete() }
        val repo = repositoryAt(file, newScope())
        val a = repo.add(draft("ChatGPT Voice"))
        val b = repo.add(draft("ChatGPT Voice"))
        assertEquals("chatgpt-voice", a.id)
        assertEquals("chatgpt-voice-2", b.id)
        assertEquals(1_000L, a.createdAtMillis)
        assertTrue(file.readText().contains("chatgpt-voice-2"))
    }

    @Test
    fun survivesProcessRestartAndReboot() = runBlocking {
        val file = tmp.newFile("state.json").also { it.delete() }
        val first = repositoryAt(file, newScope())
        val m = first.add(draft("Maps Home", "com.google.android.apps.maps", "home"))
        first.recordLaunch(LaunchRecord(m.id, 5, "success", "ok"))
        // DataStore releases the file only once its scope has fully completed.
        scopes.forEach { it.coroutineContext.job.cancelAndJoin() }

        // A new DataStore instance on the same file models a cold start after reboot.
        val second = repositoryAt(file, newScope())
        val restored = second.get(m.id)!!
        assertEquals("Maps Home", restored.name)
        assertEquals("com.google.android.apps.maps", restored.packageName)
        assertEquals("success", restored.lastResult?.code)
    }

    @Test
    fun renameKeepsIdAndDeleteRemoves() = runBlocking {
        val repo = repositoryAt(tmp.newFile().also { it.delete() }, newScope())
        val m = repo.add(draft("WhatsApp Camera", "com.whatsapp", "camera"))
        assertTrue(repo.rename(m.id, "  Camera  "))
        assertEquals("Camera", repo.get(m.id)!!.name)
        assertEquals("whatsapp-camera", repo.get(m.id)!!.id)
        assertEquals(m.id, repo.delete(m.id)!!.id)
        assertNull(repo.get(m.id))
        assertNull(repo.delete(m.id))
    }

    @Test
    fun failuresUpdateLastErrorButSuccessDoesNotClearIt() = runBlocking {
        val repo = repositoryAt(tmp.newFile().also { it.delete() }, newScope())
        repo.recordLaunch(LaunchRecord("x", 1, "unknown_mapping", "No mapping"))
        repo.recordLaunch(LaunchRecord("y", 2, "success", "ok"))
        val s = repo.snapshot()
        assertEquals("success", s.lastLaunch?.code)
        assertEquals("unknown_mapping", s.lastError?.code)
    }

    @Test
    fun corruptedStorageIsResetWithDiagnostic() = runBlocking {
        val file = tmp.newFile("state.json")
        file.writeText("{not json")
        val repo = repositoryAt(file, newScope())
        val s = repo.snapshot()
        assertTrue(s.mappings.isEmpty())
        assertEquals("storage_reset", s.lastError?.code)
    }

    @Test
    fun unknownFieldsAndMissingOptionalFieldsAreTolerated() = runBlocking {
        val file = tmp.newFile("state.json")
        file.writeText(
            """{"schemaVersion":1,"futureField":true,"mappings":[{"id":"a","name":"A","packageName":"p","shortcutId":"s","userSerial":0,"extra":1}]}""",
        )
        val repo = repositoryAt(file, newScope())
        val m = repo.get("a")!!
        assertEquals("p", m.packageName)
        assertEquals(false, m.pinned)
    }
}
