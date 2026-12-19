package com.shortcutbridge.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

object BridgeStateSerializer : Serializer<BridgeState> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    override val defaultValue: BridgeState = BridgeState()

    override suspend fun readFrom(input: InputStream): BridgeState {
        val text = input.readBytes().decodeToString()
        if (text.isBlank()) return defaultValue
        return try {
            json.decodeFromString(BridgeState.serializer(), text)
        } catch (e: SerializationException) {
            throw CorruptionException("Malformed mapping storage", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("Malformed mapping storage", e)
        }
    }

    override suspend fun writeTo(t: BridgeState, output: OutputStream) {
        output.write(json.encodeToString(BridgeState.serializer(), t).encodeToByteArray())
    }
}

fun createBridgeStore(file: File, scope: CoroutineScope, clock: () -> Long = System::currentTimeMillis): DataStore<BridgeState> =
    DataStoreFactory.create(
        serializer = BridgeStateSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler {
            BridgeState(
                lastError = LaunchRecord(
                    mappingId = "",
                    atMillis = clock(),
                    code = "storage_reset",
                    message = "Mapping storage was unreadable and has been reset",
                    hint = "Recreate your mappings from the Discover screen.",
                ),
            )
        },
        scope = scope,
        produceFile = { file },
    )
