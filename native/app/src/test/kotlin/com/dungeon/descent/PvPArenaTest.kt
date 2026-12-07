package com.dungeon.descent

import com.dungeon.descent.PvPArena.Action
import com.dungeon.descent.PvPArena.Stage
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Two players in one room, the way an Android and an iPhone player would share it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PvPArenaTest {
    private val tree = MemoryTree()
    private val a = PvPArena(tree, Random(1)).apply { select(hero("Aria", "Warrior")) }
    private val b = PvPArena(tree, Random(2)).apply { select(hero("Bram", "Mage")) }

    private fun hero(name: String, cls: String) = PlayerCharacter.create(name, cls, "Human", "Blacksmith", GameData.dungeons[0], Difficulty.WANDERER)

    private fun start(): String {
        a.create()
        val code = a.code!!
        b.join(code.lowercase())
        a.ready(); b.ready()
        return code
    }

    @Test fun aRoomIsMadeJoinedAndStarted() {
        a.create()
        val code = a.code!!
        assertEquals(Stage.room, a.stage)
        assertEquals("waiting", (tree.get("pvp_rooms/$code") as Map<*, *>)["status"])
        b.join(code)
        assertEquals(Stage.room, b.stage)
        assertTrue(a.status, a.status.startsWith("Bram the Mage joined"))
        a.ready(); b.ready()
        assertEquals(Stage.battle, a.stage)
        assertEquals(Stage.battle, b.stage)
        assertTrue("exactly one has the turn", a.myTurn != b.myTurn)
        assertEquals(listOf("⚔️ The battle begins!"), a.log)
        assertEquals(GameData.classInfo("Mage").maxHp, a.fighters.first { !it.isMe }.hp)
    }

    @Test fun badCodesAndFullRooms() {
        b.join("AB")
        assertEquals("Enter a valid 4 character room code.", b.status)
        b.join("ZZZZ")
        assertEquals("Room not found. Check the code and try again.", b.status)
        a.create()
        b.join(a.code!!)
        val c = PvPArena(tree).apply { select(hero("Cora", "Rogue")) }
        c.join(a.code!!)
        assertEquals("Room is already full or in progress.", c.status)
    }

    @Test fun turnsAlternateUntilSomeoneFalls() {
        start()
        var moves = 0
        while (a.stage == Stage.battle && moves < 200) {
            val p = if (a.myTurn) a else b
            p.act(if (moves % 3 == 2) Action.heavy else Action.attack)
            moves++
        }
        assertEquals(Stage.over, a.stage)
        assertEquals(Stage.over, b.stage)
        val loser = listOf(a, b).first { me -> me.fighters.first { it.isMe }.hp == 0 }
        val winner = if (loser === a) b else a
        assertTrue(winner.status, winner.status.startsWith("🏆 YOU WIN!"))
        assertTrue(loser.status, loser.status.startsWith("💀 You have been defeated by"))
        assertTrue(a.log.last().endsWith("has been defeated!"))
    }

    @Test fun outOfTurnAndDefending() {
        start()
        val (mover, waiter) = if (a.myTurn) a to b else b to a
        waiter.act(Action.attack)
        assertEquals("Not your turn!", waiter.status)
        mover.act(Action.defend)
        assertTrue(waiter.myTurn)
        assertTrue(mover.fighters.first { it.isMe }.defending)
        waiter.act(Action.attack)
        assertTrue(mover.log.last(), mover.log.last().endsWith("(blocked!)"))
    }

    @Test fun rematchAndLeaving() {
        val code = start()
        val (mover, waiter) = if (a.myTurn) a to b else b to a
        mover.act(Action.taunt)
        // Leaving mid-battle: the other player wins.
        waiter.leave()
        assertEquals(Stage.over, mover.stage)
        assertEquals("Your opponent left the arena. You win!", mover.status)
        mover.leave()
        assertNull("a finished room is removed", tree.get("pvp_rooms/$code"))
    }

    @Test fun aRematchStartsAFreshFight() {
        start()
        while (a.stage == Stage.battle) (if (a.myTurn) a else b).act(Action.skill.takeIf { (if (a.myTurn) a else b).mySp >= 5 } ?: Action.attack)
        a.rematch()
        assertEquals(Stage.room, a.stage)
        assertEquals(Stage.room, b.stage)
        assertTrue(b.status.startsWith("Your opponent wants a rematch"))
        assertTrue(a.fighters.all { it.hp == it.maxHp && it.alive })
        a.ready(); b.ready()
        assertEquals(Stage.battle, b.stage)
        assertNotNull(a.log.firstOrNull())
    }

    @Test fun theLogOnlyAnnouncesNewLines() {
        assertEquals(listOf("c"), PvPArena.added(listOf("a", "b"), listOf("a", "b", "c")))
        assertEquals(listOf("d"), PvPArena.added(listOf("a", "b", "c"), listOf("b", "c", "d")))
        assertEquals(listOf("x"), PvPArena.added(emptyList(), listOf("x")))
    }
}
