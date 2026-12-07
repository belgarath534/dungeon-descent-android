package com.dungeon.descent

import com.dungeon.descent.core.Guilds
import com.dungeon.descent.core.SeededDice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Two players and a guild, the way two devices share the database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuildStoreTest {
    private val db = MemoryGuilds()
    private lateinit var game: GameModel
    private var problem: String? = "not called"

    private fun me(uid: String?, name: String = "Aria") {
        GuildStore.uid = { uid }
        game.store.setItem("dd_chat_username", name)
    }
    private val done: (String?) -> Unit = { problem = it }

    @Before fun setUp() {
        GameModel.forgetShared()
        game = GameModel.get(RuntimeEnvironment.getApplication())
        game.guilds = db
        GuildStore.reset()
        me("a")
    }

    @After fun tearDown() = GuildStore.reset()

    @Test fun signedOutPlayersAreAskedToSignIn() {
        me(null)
        GuildStore.create(game, "Iron Wolves", "", done)
        assertTrue(problem!!.startsWith("Sign in first"))
        assertTrue(db.guilds.isEmpty())
    }

    @Test fun creatingAGuildMakesYouItsLeaderAndReservesTheName() {
        GuildStore.create(game, "  Iron Wolves ", "We hunt together.", done)
        assertNull(problem)
        val g = GuildStore.mine!!
        assertEquals("Iron Wolves", g.name)
        assertEquals("a", g.leader)
        assertEquals(mapOf("a" to "Aria"), g.members)
        assertTrue(GuildStore.isLeader)
        assertEquals(g.id, db.names["iron wolves"])

        me("b", "Bram")
        GuildStore.loadMine(game)
        GuildStore.create(game, "IRON WOLVES", "", done)
        assertEquals("A guild called IRON WOLVES already exists. Choose another name.", problem)
        GuildStore.create(game, "x", "", done)
        assertEquals(Guilds.nameProblem("x"), problem)
    }

    @Test fun joiningLeavingAndTheLeaderRules() {
        GuildStore.create(game, "Iron Wolves", "", done)
        val g = GuildStore.mine!!
        me("b", "Bram")
        GuildStore.loadMine(game)
        assertNull(GuildStore.mine)
        GuildStore.join(game, g, done)
        assertNull(problem)
        assertEquals(2, GuildStore.mine!!.members.size)
        GuildStore.create(game, "Second", "", done)
        assertEquals("You're already in a guild. Leave it first.", problem)

        // The leader can't walk out on a member.
        me("a")
        GuildStore.loadMine(game)
        GuildStore.leave(game, done)
        assertTrue(problem!!.startsWith("You lead Iron Wolves."))
        // Hands it over, then leaves.
        GuildStore.makeLeader(game, "b", done)
        assertNull(problem)
        assertFalse(GuildStore.isLeader)
        GuildStore.leave(game, done)
        assertNull(problem)
        assertNull(GuildStore.mine)
        assertEquals(mapOf("b" to "Bram"), (db.guilds[g.id]!!["members"] as Map<*, *>))
        assertEquals("b", db.guilds[g.id]!!["leader"])
    }

    @Test fun aFullGuildCantBeJoined() {
        GuildStore.create(game, "Big Band", "", done)
        @Suppress("UNCHECKED_CAST") val m = db.guilds.values.first()["members"] as MutableMap<String, String>
        for (i in 1 until Guilds.maxMembers) m["p$i"] = "P$i"
        GuildStore.loadAll(game) {}
        me("z", "Zed")
        GuildStore.loadMine(game)
        GuildStore.join(game, GuildStore.all.first(), done)
        assertEquals("Big Band is full: ${Guilds.maxMembers} members.", problem)
    }

    @Test fun aLeaderAloneDisbandsByLeaving() {
        GuildStore.create(game, "Lone Star", "", done)
        GuildStore.leave(game, done)
        assertNull(problem)
        assertNull(GuildStore.mine)
        assertTrue(db.guilds.isEmpty())
        assertTrue(db.names.isEmpty())
    }

    @Test fun theLeaderRemovesMembersAndEditsTheDescription() {
        GuildStore.create(game, "Iron Wolves", "", done)
        val g = GuildStore.mine!!
        me("b", "Bram"); GuildStore.join(game, g, done)
        me("a"); GuildStore.loadMine(game)
        GuildStore.setDesc(game, "x".repeat(200), done)
        assertEquals(Guilds.descProblem("x".repeat(200)), problem)
        GuildStore.setDesc(game, " Hunters. ", done)
        assertEquals("Hunters.", GuildStore.mine!!.desc)
        GuildStore.remove(game, "b", done)
        assertNull(problem)
        assertEquals(setOf("a"), GuildStore.mine!!.members.keys)
    }

    @Test fun guildChatReachesMembersAndCanBeDeleted() {
        GuildStore.create(game, "Iron Wolves", "", done)
        GuildStore.openChat(game)
        assertEquals("Please type a message first.", GuildStore.send(game, "  "))
        assertEquals("Message too long. Maximum 200 characters.", GuildStore.send(game, "a".repeat(201)))
        assertNull(GuildStore.send(game, "Hello, wolves"))
        assertEquals(listOf("Hello, wolves"), GuildStore.chat.map { it.message })
        val m = GuildStore.chat.first()
        assertTrue(GuildStore.canDelete(m))
        GuildStore.delete(game, m)
        assertTrue(GuildStore.chat.isEmpty())
        GuildStore.closeChat()
        assertNull(GuildStore.send(game, "Back"))
        assertTrue(GuildStore.chat.isEmpty()) // closed: no longer listening
    }

    @Test fun bossStrikesAddUpForTheGuildAndTheRankings() {
        GuildStore.create(game, "Iron Wolves", "", done)
        val week = Guilds.week()
        val s = Guilds.strike(week, 5, game.store, dice = SeededDice(3u))!!
        GuildStore.record(game, s.damage, week)
        GuildStore.loadBoss(game, week)
        assertEquals(s.damage, GuildStore.bossTotal)
        assertEquals(listOf("Aria"), GuildStore.hits.map { it.name })
        GuildStore.loadAll(game) {}
        assertEquals(s.damage, GuildStore.all.first().thisWeek)

        db.offline = true
        GuildStore.loadBoss(game, week)
        assertNull(GuildStore.bossTotal)
        var ok = true
        GuildStore.loadAll(game) { ok = it }
        assertFalse(ok)
    }

    @Test fun aFallenBossPaysEveryStrikerOnce() {
        GuildStore.create(game, "Iron Wolves", "", done)
        val week = Guilds.week()
        assertNotNull(Guilds.strike(week, 5, game.store, dice = SeededDice(1u)))
        GuildStore.record(game, Guilds.hp(1), week)
        var total: Int? = null
        GuildStore.total(game, week) { total = it }
        val gold = game.wallet.gold
        assertNotNull(Guilds.claim(week, total!!, 1, game.store, game.wallet))
        assertEquals(gold + Guilds.goldReward, game.wallet.gold)
        assertNull(Guilds.claim(week, total!!, 1, game.store, game.wallet))
    }
}
