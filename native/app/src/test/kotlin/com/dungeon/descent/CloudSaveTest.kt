package com.dungeon.descent

import com.dungeon.descent.core.CloudSync
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The cloud save must never silently replace progress, here or on iPhone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudSaveTest {
    /** "saves/{uid}" in memory. */
    private class MemorySaves : CloudSave.Backend {
        var doc: MutableMap<String, Any?>? = null
        var reachable = true
        var writes = 0
        override fun get(uid: String, done: (Boolean, Map<String, Any?>?) -> Unit) = if (reachable) done(true, doc?.toMap()) else done(false, null)
        override fun set(uid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
            if (!reachable) return done(false)
            writes++
            doc = (doc ?: mutableMapOf()).apply { putAll(fields) }
            done(true)
        }
    }

    private class MapStore : com.dungeon.descent.core.GameStore {
        val values = mutableMapOf<String, String>()
        override fun getItem(key: String) = values[key]
        override fun setItem(key: String, value: String) { values[key] = value }
        override fun removeItem(key: String) { values.remove(key) }
    }

    private lateinit var game: GameModel
    private val saves = MemorySaves()
    /** Real time (the save marks changes with it), moved on as a test needs. */
    private var offset = 0L
    private val clock get() = System.currentTimeMillis() + offset
    private fun tick() = Thread.sleep(5)

    @Before fun setUp() {
        GameModel.forgetShared()
        game = GameModel.get(RuntimeEnvironment.getApplication())
        game.saveBackend = saves
        CloudSave.reset()
        CloudSave.uid = { "player" }
        CloudSave.now = { clock }
    }

    @After fun tearDown() = CloudSave.reset()

    private fun hero(name: String) = PlayerCharacter.create(name, "Warrior", "Human", "Blacksmith", GameData.dungeons[0], Difficulty.WANDERER)

    /** A save another device (an iPhone) wrote at [at]. */
    private fun otherDeviceSave(at: Long, vararg names: String): MutableMap<String, Any?> {
        val other = MapStore()
        val roster = com.dungeon.descent.core.CharacterRoster(other)
        names.forEach { roster.add(hero(it)) }
        com.dungeon.descent.core.Wallet(other).addGold(777)
        return mutableMapOf("full" to CloudSync.encode(CloudSync.full(other.values)), "chars" to other.getItem("dd_chars"),
            "savedAt" to at, "savedBy" to "ios", "savedDevice" to "an-iphone")
    }

    @Test fun onlyProgressMarksTheSaveChanged() {
        val store = game.store
        store.removeItem(CloudSync.dirtyKey)
        store.setItem("dd_lang", "pt-BR")
        store.setItem("dd_total_playtime", "99")
        assertNull("settings and playtime aren't progress", store.getItem(CloudSync.dirtyKey))
        store.setItem("dd_global_gold", "10")
        assertTrue(CloudSync.number(store.getItem(CloudSync.dirtyKey)) > 0)
    }

    @Test fun aFirstSyncUploadsTheWholeSave() {
        game.create(hero("Aria"))
        tick()
        CloudSave.check(game, launch = true)
        val doc = saves.doc!!
        assertEquals("android", doc["savedBy"])
        assertEquals((doc["savedAt"] as Long).toString(), game.store.getItem(CloudSync.lastKey))
        val full = CloudSync.decode(doc["full"] as String)!!
        assertTrue("Aria went up", full["dd_chars"]!!.contains("Aria"))
        assertFalse("device-only keys stay", full.keys.any { it == "dd_presence_id" || it.startsWith("dd_sync_") })
        assertFalse("nothing changed since, nothing to send", CloudSync.number(game.store.getItem(CloudSync.dirtyKey)) > CloudSync.number(game.store.getItem(CloudSync.lastKey)))
    }

    @Test fun aNewerSaveFromAnotherDeviceComesDown() {
        saves.doc = otherDeviceSave(5_000_000, "Bram", "Cora")
        CloudSave.check(game, launch = true)
        assertEquals(listOf("Bram", "Cora"), game.characters.map { it.name })
        assertFalse(CloudSave.choosing)
        assertEquals("5000000", game.store.getItem(CloudSync.lastKey))
        assertEquals("loading isn't progress", "5000000", game.store.getItem(CloudSync.dirtyKey))
        val writes = saves.writes
        CloudSave.autoSync(game)
        CloudSave.syncOnLeave(game)
        assertEquals("so it isn't sent straight back", writes, saves.writes)
    }

    @Test fun bothChangedAsksAndReplacesNothing() {
        // In step once, then both played.
        game.create(hero("Aria"))
        tick()
        CloudSave.sync(game, silent = true)
        tick()
        saves.doc = otherDeviceSave(clock, "Bram")
        tick()
        game.store.setItem("dd_global_gold", "12345")
        CloudSave.check(game, launch = true)
        assertTrue("the player chooses", CloudSave.choosing)
        assertEquals(listOf("Aria"), game.characters.map { it.name })
        assertEquals("an-iphone", saves.doc!!["savedDevice"])

        // Keeping this device's save sends it over the cloud one.
        CloudSave.keepDevice(game)
        assertFalse(CloudSave.choosing)
        assertTrue(CloudSync.decode(saves.doc!!["full"] as String)!!["dd_chars"]!!.contains("Aria"))
        assertEquals("android", saves.doc!!["savedBy"])
    }

    @Test fun choosingTheCloudSaveLoadsIt() {
        game.create(hero("Aria"))
        tick()
        CloudSave.sync(game, silent = true)
        tick()
        saves.doc = otherDeviceSave(clock, "Bram")
        tick()
        game.store.setItem("dd_global_gold", "12345")
        CloudSave.check(game, launch = true)
        assertTrue(CloudSave.choosing)
        CloudSave.keepCloud(game)
        assertEquals(listOf("Bram"), game.characters.map { it.name })
    }

    @Test fun comingBackNeverAsksMidGame() {
        game.create(hero("Aria"))
        tick()
        CloudSave.sync(game, silent = true)
        tick()
        saves.doc = otherDeviceSave(clock, "Bram")
        tick()
        game.store.setItem("dd_global_gold", "12345")
        offset += 400_000
        CloudSave.check(game, launch = false)
        assertFalse(CloudSave.choosing)
        assertEquals(listOf("Aria"), game.characters.map { it.name })
    }

    @Test fun thisDevicesOwnSaveIsNeverAskedAbout() {
        game.create(hero("Aria"))
        tick()
        CloudSave.sync(game, silent = true)
        tick()
        // Its note of sending was lost, and it played on.
        game.store.removeItem(CloudSync.lastKey)
        game.store.setItem("dd_global_gold", "999")
        CloudSave.check(game, launch = true)
        assertFalse(CloudSave.choosing)
        assertEquals(listOf("Aria"), game.characters.map { it.name })
    }

    @Test fun offlineChangesNothing() {
        game.create(hero("Aria"))
        saves.reachable = false
        CloudSave.check(game, launch = true)
        CloudSave.sync(game, silent = false)
        assertNull(saves.doc)
        assertNull(game.store.getItem(CloudSync.lastKey))
        assertEquals(listOf("Aria"), game.characters.map { it.name })
    }

    @Test fun signedOutDoesNothing() {
        CloudSave.uid = { null }
        game.create(hero("Aria"))
        CloudSave.check(game, launch = true)
        CloudSave.syncOnLeave(game)
        assertNull(saves.doc)
    }
}
