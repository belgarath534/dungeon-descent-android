package com.dungeon.descent

import com.dungeon.descent.HideSeekMultiplayer.Stage
import com.dungeon.descent.core.HideAndSeek.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Two players in one house, the way an Android and an iPhone player share it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HideSeekMultiplayerTest {
    private val tree = MemoryTree()
    private val a = HideSeekMultiplayer(tree, Random(3)).apply { myName = "Aria" }
    private val b = HideSeekMultiplayer(tree, Random(4)).apply { myName = "Bram" }

    private fun start() {
        a.create()
        b.join(a.code!!.lowercase())
        b.ready()
        a.start()
    }

    @Test fun aHouseIsMadeJoinedAndStarted() {
        a.create()
        assertEquals(Stage.room, a.stage)
        b.join(a.code!!)
        assertEquals("2 of 5 players — 0 ready.", a.status)
        b.ready()
        a.start()
        assertEquals(Stage.playing, a.stage)
        assertEquals(Stage.playing, b.stage)
        assertEquals(listOf("Aria", "Bram"), a.players.map { it.name }.sorted())
        assertTrue(a.players.all { it.x == 0 && it.y == 0 })
    }

    @Test fun startingAloneTakesASecondPress() {
        a.create()
        a.start()
        assertTrue(a.status.startsWith("Starting alone"))
        assertEquals(Stage.room, a.stage)
        a.start()
        assertEquals(Stage.playing, a.stage)
    }

    @Test fun badCodes() {
        b.join("AB")
        assertEquals("Enter a valid 4 character room code.", b.status)
        b.join("ZZZZ")
        assertEquals("Room not found.", b.status)
        start()
        val c = HideSeekMultiplayer(tree)
        c.join(a.code!!)
        assertEquals("That run already started.", c.status)
    }

    @Test fun movingIsSharedAndWallsStopYou() {
        start()
        a.move(Direction.north)
        assertEquals("there's a wall north of the start", 0, a.me!!.y)
        a.move(Direction.south)
        assertEquals(1, b.players.first { it.id == a.myId }.y)
    }

    @Test fun aCaughtPlayerIsRescuedByATeammate() {
        val state = mutableMapOf<String, Any?>(
            "players" to mapOf("a" to mapOf("name" to "A", "x" to 1, "y" to 0, "caught" to false, "escaped" to false),
                "b" to mapOf("name" to "B", "x" to 2, "y" to 0, "caught" to true, "escaped" to false)),
            "monster" to mapOf("x" to 6, "y" to 6), "items" to 0, "moveSeq" to 3, "status" to "active")
        val out = HideSeekMultiplayer.moved(state, "a", Direction.east, false)!!
        val ev = out["lastEvent"] as Map<*, *>
        assertEquals("b", ev["rescued"])
        assertEquals(false, ((out["players"] as Map<*, *>)["b"] as Map<*, *>)["caught"])
        assertEquals(4, out["moveSeq"])
    }

    @Test fun reachingTheCornerEscapesAndEndsTheRun() {
        val state = mutableMapOf<String, Any?>(
            "players" to mapOf("a" to mapOf("name" to "A", "x" to 5, "y" to 6, "caught" to false, "escaped" to false)),
            "monster" to mapOf("x" to 0, "y" to 0), "items" to 0, "moveSeq" to 0, "status" to "active")
        val out = HideSeekMultiplayer.moved(state, "a", Direction.east, false)!!
        assertEquals("over", out["status"])
        assertEquals(true, ((out["players"] as Map<*, *>)["a"] as Map<*, *>)["escaped"])
    }

    @Test fun hidingWellSkipsYouAndHidingAgainNeedsABreath() {
        val state = mutableMapOf<String, Any?>(
            "players" to mapOf("a" to mapOf("name" to "A", "x" to 3, "y" to 3, "caught" to false, "escaped" to false, "hiddenUntil" to 0, "hideCooldownUntil" to 0)),
            "monster" to mapOf("x" to 3, "y" to 5), "items" to 1, "moveSeq" to 2, "status" to "active")
        val hidden = HideSeekMultiplayer.hid(state, "a", 0.7)!!
        assertEquals("a hiding spot made it work", "hide-success", (hidden["lastEvent"] as Map<*, *>)["type"])
        assertEquals(0, hidden["items"])
        val again = HideSeekMultiplayer.hid(hidden, "a", 0.0)!!
        assertEquals("hide-cooldown", (again["lastEvent"] as Map<*, *>)["type"])
        val failed = HideSeekMultiplayer.hid(state, "a", 0.99)!!
        assertEquals("hide-fail", (failed["lastEvent"] as Map<*, *>)["type"])
        assertEquals("it moved closer", 4, ((failed["monster"] as Map<*, *>)["y"]))
    }

    @Test fun leavingTheLobbyRemovesTheRoom() {
        a.create()
        val code = a.code!!
        a.leave()
        assertEquals(null, tree.get("hs_rooms/$code"))
        assertFalse(a.stage == Stage.room)
    }
}
