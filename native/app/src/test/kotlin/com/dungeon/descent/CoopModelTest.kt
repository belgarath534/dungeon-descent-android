package com.dungeon.descent

import com.dungeon.descent.CoopModel.Stage
import com.dungeon.descent.core.Coop
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.SeededDice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import java.time.Duration

/** A host and a friend in one co-op room, the way two devices share it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoopModelTest {
    private val tree = MemoryTree()
    private lateinit var game: GameModel
    private lateinit var host: CoopModel
    private lateinit var friend: CoopModel
    private var clock = 1_000_000L

    private fun hero(name: String, cls: String) = PlayerCharacter.create(name, cls, "Human", "Blacksmith", GameData.dungeons[0], Difficulty.WANDERER)

    @Before fun setUp() {
        GameModel.forgetShared()
        game = GameModel.get(RuntimeEnvironment.getApplication())
        game.tree = tree
        game.create(hero("Aria", "Warrior"))
        game.create(hero("Bram", "Cleric"))
        host = CoopModel(game, SeededDice(7u)) { clock }
        friend = CoopModel(game, SeededDice(8u)) { clock }
    }

    @After fun tearDown() { host.stop(); friend.stop() }

    private fun room() = tree.get("pvp_rooms/coop_${host.code}") as Map<*, *>

    private fun startTogether() {
        host.host(game.characters[0], GameData.dungeons[0])
        friend.join(host.code!!.lowercase(), game.characters[1])
        friend.ready()
        host.start()
    }

    @Test fun aRoomIsHostedJoinedAndStarted() {
        host.host(game.characters[0], GameData.dungeons[0])
        assertEquals(Stage.lobby, host.stage)
        assertEquals(Coop.kind, room()["kind"])
        friend.join(host.code!!, game.characters[1])
        assertEquals(Stage.lobby, friend.stage)
        assertEquals(listOf("Aria", "Bram"), host.party.map { it.name })
        host.start()
        assertTrue(host.status, host.status.startsWith("Waiting for Bram"))
        friend.ready()
        host.start()
        assertEquals(Stage.playing, host.stage)
        assertEquals(Stage.playing, friend.stage)
        assertNotNull(friend.foe)
        assertTrue(friend.log.first().text, friend.log.first().text.startsWith("⚔ The party descends"))
    }

    @Test fun joiningProblems() {
        friend.join("AB", game.characters[1])
        assertEquals("Enter the 4 character room code.", friend.status)
        friend.join("ZZZZ", game.characters[1])
        assertEquals("No co-op room with that code. Check it and try again.", friend.status)
        tree.set("pvp_rooms/coop_OLD1", mapOf("kind" to "coop", "status" to "lobby"))
        friend.join("OLD1", game.characters[1])
        assertTrue(friend.status.startsWith("That room is from an older version"))
        startTogether()
        val late = CoopModel(game, SeededDice(9u)) { clock }
        late.join(host.code!!, game.characters[0])
        assertEquals("That run has already started.", late.status)
    }

    @Test fun aRoundResolvesWhenEveryoneHasChosen() {
        startTogether()
        val hp = host.foe!!.hp
        host.act(Coop.Action.Attack)
        assertEquals(Coop.Action.Attack, host.myAction)
        assertEquals(listOf("Bram"), host.waitingOn)
        val lines = friend.log.size
        friend.act(Coop.Action.Defend)
        assertTrue("the host's device worked out the round", friend.log.size > lines)
        assertTrue("the enemy was hit", (host.foe?.hp ?: 0) < hp || host.fight == 2 || host.roomStatus != "playing")
        assertNull("a new round, a new choice", friend.myAction)
    }

    @Test fun aSilentPlayerAttacksWhenTimeRunsOut() {
        startTogether()
        host.act(Coop.Action.Attack)
        clock += (Coop.roundSeconds * 1000).toLong() + 1
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(host.log.any { it.text.startsWith("⏱ Time's up") })
    }

    @Test fun aRaidIsFoughtToTheEndAndPaid() {
        host.host(game.characters[0], Coop.raidBosses[0].home, Coop.raidBosses[0])
        host.start()
        assertEquals(Stage.playing, host.stage)
        val gold = game.wallet.gold
        var rounds = 0
        while (host.stage == Stage.playing && rounds < 400) {
            val m = host.me!!
            if (!m.alive) break
            host.act(if (m.hp < m.maxHp / 3 && m.potions > 0) Coop.Action.Potion else Coop.Action.Attack)
            rounds++
        }
        assertEquals(Stage.over, host.stage)
        assertTrue(host.status, host.status.startsWith("Victory!") || host.status.startsWith("The raid failed."))
        assertTrue("paid gold", game.wallet.gold > gold)
    }

    @Test fun theHostLeavingEndsItForEveryone() {
        startTogether()
        host.leave()
        assertEquals(Stage.over, friend.stage)
        assertTrue(friend.status, friend.status.startsWith("The host ended the run."))
    }

    @Test fun potionsBoughtInTheLobbyCostGold() {
        game.wallet.addGold(100)
        val gold = game.wallet.gold
        host.host(game.characters[0], GameData.dungeons[0])
        val before = host.me!!.potions
        host.buyPotion()
        assertEquals(gold - Coop.potionPrice, game.wallet.gold)
        assertEquals(before + 1, host.me!!.potions)
    }
}
