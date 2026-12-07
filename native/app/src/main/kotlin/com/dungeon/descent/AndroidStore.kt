package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import com.dungeon.descent.core.CloudSync
import com.dungeon.descent.core.GameStore
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

/**
 * The save: every key in memory, written to one JSON file shortly after a
 * change (FileStore.swift). The keys are the web version's, so a web or
 * iPhone save can be imported as is.
 */
class AndroidStore(private val file: File, private val delayMs: Long = 400) : GameStore {
    private val values: MutableMap<String, String> = load()
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private val flush = Runnable { writeNow() }

    private fun load(): MutableMap<String, String> = runCatching {
        Json.decodeFromString(serializer, file.readText()).toMutableMap()
    }.getOrElse { mutableMapOf() }

    @Synchronized override fun getItem(key: String) = values[key]
    @Synchronized override fun setItem(key: String, value: String) {
        if (values[key] == value) return
        values[key] = value
        markDirty(listOf(key))
        schedule()
    }
    @Synchronized override fun removeItem(key: String) {
        if (values.remove(key) == null) return
        markDirty(listOf(key))
        schedule()
    }
    @Synchronized override fun setItems(items: Map<String, String>) {
        val changed = items.filter { values[it.key] != it.value }.keys
        values.putAll(items)
        markDirty(changed)
        schedule()
    }

    /** Notes when the save last changed, for cloud sync (CloudSync). Loading a
     *  save from the cloud sets the time back afterwards, so that isn't progress. */
    private fun markDirty(keys: Collection<String>) {
        if (keys.any(CloudSync::progress)) values[CloudSync.dirtyKey] = System.currentTimeMillis().toString()
    }

    @Synchronized fun snapshot(): Map<String, String> = values.toMap()

    private fun schedule() {
        main.removeCallbacks(flush)
        main.postDelayed(flush, delayMs)
    }

    /** Writes the save right away (the app is leaving the screen). */
    fun writeNow() {
        main.removeCallbacks(flush)
        val text = Json.encodeToString(serializer, snapshot())
        writer.execute {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
        }
    }

    private companion object {
        val serializer = MapSerializer(String.serializer(), String.serializer())
    }
}
